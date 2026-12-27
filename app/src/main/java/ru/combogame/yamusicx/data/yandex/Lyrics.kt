package ru.combogame.yamusicx.data.yandex

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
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
    private val http=OkHttpClient.Builder().callTimeout(7,TimeUnit.SECONDS).followRedirects(false).build()
    private val Song.leadArtist get() = credits.firstOrNull()?.name ?: artist.substringBefore(",").trim()

    // This client never shares the account's cookie jar or receives local file metadata.
    suspend fun find(song: Song): String? {
        if (song.duration <= 0 || song.artist.isBlank() || song.artist=="Неизвестный исполнитель") return null
        val url="https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name",song.leadArtist)
            .addQueryParameter("track_name",song.title.substringBefore(" (")).build()
        val request=Request.Builder().url(url).header("User-Agent","YandexMusicX Android").build()
        return suspendCancellableCoroutine { continuation ->
            val call=http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object: Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            if (!it.isSuccessful || it.body.source().request(2L * 1024 * 1024 + 1))
                                throw MusicFailure("LRCLIB сейчас недоступна")
                            select(song, JSONArray(it.body.string()))
                        }
                    })
                }
            })
        }
    }

    internal fun select(song: Song, results: JSONArray): String? {
        fun normalize(text: String) = text.lowercase().replace('ё','е').filter(Char::isLetterOrDigit)
        val artist=normalize(song.leadArtist)
        val title=normalize(song.title)
        val base=normalize(song.title.substringBefore(" ("))
        if (artist.isEmpty() || base.isEmpty() || song.duration<=0) return null
        val candidates=results.objects().filter {
            !it.optBoolean("instrumental") && abs(it.optDouble("duration",Double.NaN)-song.duration/1000.0)<5 &&
                it.optString("artistName").let { name -> normalize(name)==artist || normalize(name.substringBefore(","))==artist } &&
                normalize(it.optString("trackName")) in listOf(title,base)
        }.sortedWith(compareBy({ normalize(it.optString("trackName"))!=title },
            { abs(it.optDouble("duration")-song.duration/1000.0) }))
        for (field in listOf("syncedLyrics","plainLyrics")) {
            for (candidate in candidates) {
                val value=candidate.opt(field) as? String ?: continue
                val raw=runCatching { readLyrics(value.byteInputStream()) }.getOrNull() ?: continue
                if (field=="plainLyrics" || parseLyrics(raw).any { it.time!=null && it.text.isNotBlank() })
                    return raw
            }
        }
        return null
    }
}
