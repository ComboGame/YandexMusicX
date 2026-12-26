package ru.combogame.yamusicx.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.media3.common.MediaItem
import ru.combogame.yamusicx.data.yandex.MusicApi
import java.util.UUID

// A Yandex track ID identifies a particular recording. An optional album ID
// narrows the match further. Never infer a version from a title or an E badge.
private val filename = Regex("""([1-9]\d{0,19}(?:-[1-9]\d{0,19})?)(?:\.(?:mp3|m4a|aac|flac|wav|ogg|opus))?""", RegexOption.IGNORE_CASE)

internal fun indexOriginals(files: Sequence<Pair<String,String>>): Map<String,String> {
    val result = mutableMapOf<String,String>()
    val duplicates = mutableSetOf<String>()
    for ((name, uri) in files) {
        val key = filename.matchEntire(name)?.groupValues?.get(1) ?: continue
        if (result.put(key, uri) != null) duplicates.add(key)
    }
    return result - duplicates
}

internal data class Recording(val uri: String, val manual: Boolean) {
    val label get() = if (manual) "Без цензуры · ручная замена" else "Без цензуры · оригинал"
}

internal fun selectRecording(id: String, album: String?, manual: String?, index: Map<String,String>,
                             enabled: Boolean, inRoom: Boolean, failed: Set<String> = emptySet()): Recording? {
    if (!enabled || inRoom) return null
    if (manual != null && manual !in failed) return Recording(manual,true)
    val original = album?.let { index["$id-$it"] } ?: index[id]
    return original?.takeUnless { it in failed }?.let { Recording(it,false) }
}

internal class Originals(context: Context, profile: String? = MusicApi.profile) {
    private val resolver = context.contentResolver
    val prefs = context.getSharedPreferences("originals", Context.MODE_PRIVATE)
    private val owner = profile ?: "guest"
    private val indexKey = "index:$owner"
    private val treeKey = "tree:$owner"
    val enabled get() = prefs.getBoolean("enabled",true)
    val tree get() = prefs.getString(treeKey,null)?.let(Uri::parse)
    val count get() = prefs.getStringSet(indexKey,null)?.size ?: 0
    fun manual(id: String) = prefs.getString("manual:$owner:$id",null)
    fun exclusiveGrant(uri: Uri) = prefs.getBoolean("exclusive:$uri",false)
    fun addToLibrary(uri: Uri) {
        if (exclusiveGrant(uri)) prefs.edit().remove("exclusive:$uri").apply()
    }

    fun setManual(id: String, uri: Uri?) {
        val old = manual(id)?.let(Uri::parse)
        val edit = prefs.edit()
        if (uri != null) {
            require(uri.scheme == "content")
            val known = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!known) edit.putBoolean("exclusive:$uri",true)
        }
        edit.putString("manual:$owner:$id",uri?.toString()).apply()
        if (old != null && old != uri && exclusiveGrant(old) &&
            prefs.all.none { (k,v) -> k.startsWith("manual:") && v == old.toString() }) {
            runCatching { resolver.releasePersistableUriPermission(old,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            prefs.edit().remove("exclusive:$old").apply()
        }
    }

    // Called on IO. Replace the complete index only after a successful scan.
    fun scan(folder: Uri?) {
        val previous = tree
        val entries = if (folder == null) emptyMap() else {
            require(folder.scheme == "content")
            val root = DocumentsContract.getTreeDocumentId(folder)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder,root)
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
            requireNotNull(resolver.query(children,columns,null,null,null)).use { rows ->
                indexOriginals(sequence {
                    while (rows.moveToNext()) {
                        if (rows.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val name = rows.getString(1) ?: continue
                        yield(name to DocumentsContract.buildDocumentUriUsingTree(folder,rows.getString(0)).toString())
                    }
                })
            }.also { resolver.takePersistableUriPermission(folder,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs.edit().putString(treeKey,folder?.toString())
            .putStringSet(indexKey,entries.mapTo(mutableSetOf()) { (key,uri) -> "$key|$uri" }).apply()
        if (previous != null && previous != folder && prefs.all.none { (k,v) ->
            k.startsWith("tree:") && v == previous.toString()
        }) runCatching { resolver.releasePersistableUriPermission(previous,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private val index by lazy {
        prefs.getStringSet(indexKey,null).orEmpty().associate { it.substringBefore('|') to it.substringAfter('|') }
    }

    // The logical request and entry ID stay intact for queue persistence, likes and Wave feedback.
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun route(item: MediaItem, failed: Set<String> = emptySet()): MediaItem {
        val id = item.trackId ?: return item
        val extras = item.mediaMetadata.extras
        val source = selectRecording(id,extras?.getString("album"),manual(id),index,enabled,
            extras?.getBoolean("inRoom") == true,failed)
        val uri = source?.let { Uri.parse(it.uri) } ?: item.requestMetadata.mediaUri
        if (item.localConfiguration?.uri == uri && item.recording == source) return item
        return item.buildUpon().setUri(uri).setTag(source).setCustomCacheKey(UUID.randomUUID().toString()).build()
    }
}

internal val MediaItem.recording get() = localConfiguration?.tag as? Recording
