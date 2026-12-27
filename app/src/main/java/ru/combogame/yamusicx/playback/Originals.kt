package ru.combogame.yamusicx.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.media3.common.MediaItem
import org.json.JSONArray
import ru.combogame.yamusicx.data.yandex.MusicApi
import ru.combogame.yamusicx.data.yandex.Song
import java.text.Normalizer
import java.util.UUID
import kotlin.math.abs

private val filename = Regex("""([1-9]\d{0,19}(?:-[1-9]\d{0,19})?)(?:\.(?:mp3|m4a|aac|flac|wav|ogg|opus))?""", RegexOption.IGNORE_CASE)
private val audioName = Regex(""".+\.(?:mp3|m4a|aac|flac|wav|ogg|opus)""", RegexOption.IGNORE_CASE)
private val separator = Regex("""\s+[-–—]\s+""")
private val spaces = Regex("""\s+""")
private fun normalized(value: String?) = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFKC)
    .trim().lowercase().replace(spaces, " ")

internal data class OriginalFile(val key: String, val uri: String, val title: String, val artist: String, val duration: Long) {
    fun encode(): String = JSONArray().put(key).put(uri).put(title).put(artist).put(duration).toString()

    companion object {
        fun decode(row: String): OriginalFile? {
            // Version 0.6 stored ID|URI. A folder refresh adds the recording's tags.
            if (!row.startsWith("[")) {
                val key = row.substringBefore('|')
                return if ('|' in row && filename.matches(key)) OriginalFile(key,row.substringAfter('|'),"","",0) else null
            }
            return runCatching {
                val data = JSONArray(row)
                OriginalFile(data.getString(0),data.getString(1),data.getString(2),data.getString(3),data.getLong(4))
            }.getOrNull()
        }
    }
}

// Tags take precedence. An untagged file needs an explicit ID or an unambiguous
// "Artist - Title" name and a measured duration. Keep version suffixes intact.
internal fun originalFile(name: String, uri: String, title: String?, artist: String?, duration: Long): OriginalFile? {
    val key = filename.matchEntire(name)?.groupValues?.get(1).orEmpty()
    if (key.isEmpty() && !audioName.matches(name)) return null
    val parts = name.substringBeforeLast('.').split(separator,limit=3).takeIf { it.size == 2 }
    val song = normalized(title).ifEmpty { normalized(parts?.last()) }
    val by = normalized(artist).ifEmpty { normalized(parts?.first()) }
    if (key.isEmpty() && (song.isEmpty() || by.isEmpty() || duration <= 0)) return null
    return OriginalFile(key,uri,song,by,duration)
}

internal data class Recording(val uri: String, val manual: Boolean, val fckCensor: Boolean = false) {
    val sourceName get() = when {
        fckCensor -> "FckCensorData"
        manual -> "Ручная замена"
        else -> "Оригинал из папки"
    }
    val label get() = when {
        fckCensor -> "Играет из $sourceName"
        manual -> "Без цензуры · ручная замена"
        else -> "Без цензуры · оригинал"
    }
}

internal fun MediaItem.playbackKey(archive: Boolean): String {
    val entry = UUID.randomUUID().toString()
    if (!archive) return entry
    // The logical URL keeps the Yandex ID. Only the loader needs the optional alias.
    val realId = mediaMetadata.extras?.getString("realId").orEmpty()
    return "fck:$realId:$entry"
}

@get:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal val MediaItem.checkArchive get() = localConfiguration?.customCacheKey?.startsWith("fck:") == true

internal class OriginalIndex(files: Collection<OriginalFile>) {
    private val byId = files.filter { it.key.isNotEmpty() }.groupBy { it.key }
    private val byTags = files.filter { it.key.isEmpty() }.groupBy { it.title to it.artist }

    fun select(song: Song, manual: String?, enabled: Boolean, inRoom: Boolean,
               failed: Set<String> = emptySet()): Recording? {
        if (!enabled || inRoom) return null
        if (manual != null && manual !in failed) return Recording(manual,true)
        if (byId.isEmpty() && byTags.isEmpty()) return null
        val title = normalized(song.title)
        val artist = normalized(song.artist)
        val tolerance = (song.duration / 50).coerceIn(250L,2000L)
        fun matchesDuration(file: OriginalFile) = abs(file.duration - song.duration) <= tolerance
        val exact = song.album?.let { byId["${song.id}-$it"] } ?: byId[song.id]
        val file = if (exact != null) {
            // A conflicting tag overrides an ID filename. Never let an ID file
            // become a candidate for another track through a loose name match.
            exact.singleOrNull()?.takeIf {
                (it.title.isEmpty() || it.title == title) && (it.artist.isEmpty() || it.artist == artist) &&
                    (it.duration <= 0 || song.duration <= 0 || matchesDuration(it))
            }
        } else {
            if (song.duration <= 0 || artist == "неизвестный исполнитель") return null
            byTags[title to artist]?.singleOrNull(::matchesDuration)
        }
        return file?.uri?.takeUnless { it in failed }?.let { Recording(it,false) }
    }
}

internal class Originals(private val context: Context, profile: String? = MusicApi.profile) {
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
        val entries: Set<String> = if (folder == null) emptySet() else {
            require(folder.scheme == "content")
            val root = DocumentsContract.getTreeDocumentId(folder)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder,root)
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
            requireNotNull(resolver.query(children,columns,null,null,null)).use { rows ->
                buildSet {
                    while (rows.moveToNext()) {
                        if (rows.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val name = rows.getString(1) ?: continue
                        if (!filename.matches(name) && !audioName.matches(name)) continue
                        val uri = DocumentsContract.buildDocumentUriUsingTree(folder,rows.getString(0))
                        val info = readInfo(context,uri,includeCover=false) ?: continue
                        val file = originalFile(name,uri.toString(),info.title,info.artist,info.durationMs ?: 0) ?: continue
                        add(file.encode())
                    }
                }
            }.also { resolver.takePersistableUriPermission(folder,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs.edit().putString(treeKey,folder?.toString())
            .putStringSet(indexKey,entries).apply()
        if (previous != null && previous != folder && prefs.all.none { (k,v) ->
            k.startsWith("tree:") && v == previous.toString()
        }) runCatching { resolver.releasePersistableUriPermission(previous,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun index(): OriginalIndex {
        val rows = prefs.getStringSet(indexKey,null).orEmpty()
        return cached?.takeIf { it.first === rows }?.second
            ?: OriginalIndex(rows.mapNotNull { OriginalFile.decode(it) }).also { cached = rows to it }
    }

    private companion object {
        // SharedPreferences replaces the entire set on a rescan. Reuse its
        // immutable snapshot across queue loads, refills and error recovery.
        @Volatile var cached: Pair<Set<String>,OriginalIndex>? = null
    }

    // The logical request and entry ID stay intact for queue persistence, likes and Wave feedback.
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun route(item: MediaItem, failed: Set<String> = emptySet()): MediaItem {
        val id = item.trackId ?: return item
        val manualUri = manual(id)
        val inRoom = item.mediaMetadata.extras?.getBoolean("inRoom") == true
        val source = if (manualUri == null && count == 0) null
            else index().select(item.asSong() ?: return item,manualUri,enabled,inRoom,failed)
        val uri = source?.let { Uri.parse(it.uri) } ?: item.requestMetadata.mediaUri
        // The resolver performs network I/O on the loader thread. Keep the public MediaItem
        // and persisted queue tied to the Yandex track even if the recording is substituted.
        val archive = source == null && owner != "guest" && enabled && !inRoom && "fck:$id" !in failed
        if (item.localConfiguration?.uri == uri && item.recording == source && item.checkArchive == archive) return item
        return item.buildUpon().setUri(uri).setTag(source).setCustomCacheKey(item.playbackKey(archive)).build()
    }
}

internal val MediaItem.recording get() = localConfiguration?.tag as? Recording
