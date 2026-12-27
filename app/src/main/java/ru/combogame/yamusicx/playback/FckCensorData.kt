package ru.combogame.yamusicx.playback

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import ru.combogame.yamusicx.data.yandex.nativeTrackId
import java.io.File
import java.util.concurrent.TimeUnit

private const val PRIMARY = "Hazzz895/FckCensorData"
private const val SECONDARY = "fcensor-data/FkCensorData"
private const val REFRESH_MS = 12 * 60 * 60 * 1000L
private const val RETRY_MS = 60_000L
private const val MAX_BYTES = 4 * 1024 * 1024L
private val trackNumber = Regex("[1-9][0-9]{0,19}")
private val primaryPath = Regex("""https://raw\.githubusercontent\.com/$PRIMARY/refs/heads/main/tracks/[1-9][0-9]{0,19}""")
private val secondaryPath = Regex("""https://raw\.githubusercontent\.com/${SECONDARY}_[0-9]{2}/(?:refs/heads/)?main/tracks/[1-9][0-9]{0,19}""")

internal fun Map<String, String>.fckTrack(id: String, realId: String?): String? =
    realId?.nativeTrackId()?.let(::get) ?: id.nativeTrackId()?.let(::get)

// Keep the same typed IDs, remappings and repository boundaries as the desktop client.
internal fun parseFckCatalog(json: String, secondary: Boolean = false): Map<String, String> {
    val sources = JSONObject(json).getJSONArray("sources")
    val result = mutableMapOf<String, String>()
    val allowed = if (secondary) secondaryPath else primaryPath
    for (i in 0 until sources.length()) {
        val stores = sources.optJSONObject(i)?.optJSONArray("tracksStorages") ?: continue
        for (j in 0 until stores.length()) {
            val store = stores.optJSONObject(j) ?: continue
            val template = store.optString("urlTemplate")
            fun add(key: Any?, audio: Any?) {
                val id = key?.toString()?.trim()?.takeIf(trackNumber::matches) ?: return
                val address = if (audio is JSONObject) audio.opt("url") else audio
                val ref = address?.toString()?.trim() ?: return
                val path = if (trackNumber.matches(ref)) {
                    if (!template.endsWith("/%%")) return
                    template.replace("%%",ref)
                } else ref
                val url = if (path.startsWith("https://")) path else "https://$path"
                if (!allowed.matches(url)) return
                // This archived ID predates discovery of the original Yandex track ID.
                val canonical = if (secondary && id == "600000001000231") "25427167" else id
                result.putIfAbsent(canonical,url)
            }
            val tracks = store.optJSONObject("tracks")
            if (tracks != null) for (key in tracks.keys()) add(key, tracks.opt(key))
            val ids = store.optJSONArray("trackIds") ?: continue
            for (k in 0 until ids.length()) {
                val item = ids.opt(k)
                val id = if (item is JSONObject) item.opt("id") else item
                add(id, (item as? JSONObject)?.opt("url") ?: id)
            }
        }
    }
    return result
}

// Called only on service IO / Media3 loader threads. Never forward a token, cookies or song queries.
internal object FckCensorData {
    private val http = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()
    private val primary = Catalog(PRIMARY)
    private val secondary = Catalog(SECONDARY)

    fun warmUp(context: Context) {
        runBlocking {
            val other = async(Dispatchers.IO) { secondary.load(context) }
            primary.load(context)
            other.await()
        }
    }

    fun lookup(context: Context, id: String, realId: String?): String? {
        val url = primary.load(context).fckTrack(id,realId)
            ?: secondary.load(context).fckTrack(id,realId) ?: return null
        // Match the desktop probe. Reject unavailable files and HTML error pages before
        // switching sources so the native stream can start without a Media3 retry cycle.
        val call = http.newCall(Request.Builder().url(url).head().build())
        call.timeout().timeout(2,TimeUnit.SECONDS)
        return call.execute().use { response ->
            val type = response.body.contentType()
            url.takeIf { response.isSuccessful && (type?.type == "audio" ||
                (type?.type == "application" && type.subtype == "octet-stream")) }
        }
    }

    private class Catalog(private val repository: String) {
        @Volatile private var refreshAt = 0L
        @Volatile private var entries: Map<String, String> = emptyMap()

        fun load(context: Context): Map<String, String> {
            if (System.currentTimeMillis() < refreshAt) return entries
            synchronized(this) {
                val now = System.currentTimeMillis()
                if (now < refreshAt) return entries
                val file = runCatching { File(context.cacheDir, repository.substringAfter('/') + "-v2.json") }.getOrNull()
                if (file != null && entries.isEmpty()) {
                    runCatching {
                        if (file.length() in 1..MAX_BYTES) {
                            entries = parseFckCatalog(file.readText(),repository == SECONDARY)
                            val age = now - file.lastModified()
                            if (entries.isNotEmpty() && age in 0 until REFRESH_MS) {
                                refreshAt = now + REFRESH_MS - age
                                return entries
                            }
                        }
                    }
                }
                // An unavailable or malformed list must not replace the last usable copy.
                // A concurrent first lookup must wait for warm-up. Once cached, stale data
                // stays usable by other loader threads during a refresh.
                if (entries.isNotEmpty()) refreshAt = now + RETRY_MS
                try {
                    val url = "https://raw.githubusercontent.com/$repository/refs/heads/main/list_v2.json"
                    val json = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (!response.isSuccessful || response.body.contentLength() > MAX_BYTES) return entries
                        val source = response.body.source()
                        if (source.request(MAX_BYTES + 1)) return entries
                        source.readUtf8()
                    }
                    val parsed = parseFckCatalog(json,repository == SECONDARY)
                    if (parsed.isEmpty()) return entries
                    entries = parsed
                    refreshAt = now + REFRESH_MS
                    if (file != null) {
                        val temp = File(file.parentFile, file.name + ".tmp")
                        temp.writeText(json)
                        temp.renameTo(file)
                    }
                } catch (_: Exception) {
                    // Playback still has the other catalogue and the original stream.
                } finally {
                    if (entries.isEmpty()) refreshAt = now + RETRY_MS
                }
                return entries
            }
        }
    }
}
