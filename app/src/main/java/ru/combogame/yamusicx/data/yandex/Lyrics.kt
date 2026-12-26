package ru.combogame.yamusicx.data.yandex

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class Line(val time: Long?, val text: String)

internal fun readLyrics(input: java.io.InputStream): String {
    val chunk = ByteArray(8192)
    val bytes = java.io.ByteArrayOutputStream()
    while (true) {
        val count = input.read(chunk)
        if (count < 0) break
        require(count > 0 && bytes.size() + count <= 256 * 1024)
        bytes.write(chunk, 0, count)
    }
    val text = bytes.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    require(text.isNotBlank() && '\u0000' !in text && text.lineSequence().count() <= 4096)
    // A row may repeat for several timestamps. Bound the expanded list as well.
    require(text.count { it == '[' } <= 4096)
    return text
}

fun parseLyrics(raw: String): List<Line> {
    val timestamp=Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    val offset=Regex("""(?i)\[offset:\s*([+-]?\d{1,8})]""").find(raw)?.groupValues?.get(1)?.toLong() ?: 0L
    val rows=raw.lines().map(String::trim).filter(String::isNotEmpty)
    val synced=rows.flatMap { row ->
        val text=timestamp.replace(row,"").trim()
        timestamp.findAll(row).map { m ->
            val (minutes,seconds,fraction)=m.destructured
            val ms=(minutes.toLong()*60+seconds.toLong())*1000 + fraction.padEnd(3,'0').toLong()
            Line((ms+offset).coerceAtLeast(0),text)
        }.toList()
    }
    return synced.ifEmpty { rows.map { Line(null,it) } }.sortedBy { it.time }
}

object LyricsLibrary {
    private val http=OkHttpClient.Builder().callTimeout(10,TimeUnit.SECONDS).followRedirects(false).build()

    // Only on explicit lookup. No account data, cookies or file paths.
    fun find(song: Song): String? {
        val url="https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name",song.artist.substringBefore(","))
            .addQueryParameter("track_name",song.title.substringBefore(" (")).build()
        val request=Request.Builder().url(url).header("User-Agent","YandexMusicX Android 0.4").build()
        http.newCall(request).execute().use { r ->
            if(!r.isSuccessful) throw MusicFailure("LRCLIB сейчас недоступна")
            val candidates=JSONArray(r.body.string()).objects().filter {
                abs(it.optDouble("duration",0.0)-song.duration/1000.0)<5 && !it.optBoolean("instrumental")
            }
            return listOf("syncedLyrics","plainLyrics").firstNotNullOfOrNull { key ->
                candidates.firstNotNullOfOrNull { if(it.isNull(key)) null else it.optString(key).ifBlank { null } }
            }
        }
    }
}
