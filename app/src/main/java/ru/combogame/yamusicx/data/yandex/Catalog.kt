package ru.combogame.yamusicx.data.yandex

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

data class Song(
    val id: String, val title: String, val artist: String, val duration: Long = 0,
    val cover: String? = null, val album: String? = null, val artistId: String? = null,
    val explicit: Boolean = false, val genre: String? = null, val albumName: String? = null,
    val batch: String? = null,
    val credits: List<Section> = emptyList(),
    val cutoutCover: String? = null,
    val realId: String? = null,
)

data class Section(val type: String, val id: String, val name: String, val by: String, val cover: String?)
data class Results(
    val tracks: List<Song> = emptyList(),
    val albums: List<Section> = emptyList(),
    val artists: List<Section> = emptyList(),
    val playlists: List<Section> = emptyList()
)

internal fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
private fun JSONObject.str(key: String) = if (isNull(key)) null else optString(key).trim().takeIf { it.isNotBlank() }
private fun JSONObject.id() = str("id")?.substringBefore(':')?.takeIf { it.matches(Regex("[0-9]{1,20}")) }
private val realIdPattern = Regex("[1-9][0-9]{0,19}(?::[1-9][0-9]{0,19})?")
internal fun String.nativeTrackId() = takeIf(realIdPattern::matches)?.substringBefore(':')
internal fun JSONObject.realTrackId() = str("realId")?.nativeTrackId()
private fun JSONObject.artists() = optJSONArray("artists").objects().mapNotNull { it.str("name") }.joinToString(", ")

private fun JSONObject.art(): String? {
    val cover = optJSONObject("cover")
    val raw = str("coverUri") ?: cover?.str("uri") ?: cover?.optJSONArray("itemsUri")?.optString(0)
        ?: str("ogImage") ?: return null
    return artworkUrl(raw)
}

internal fun artworkUrl(raw: String, size: String = "400x400"): String? {
    val url = ("https://" + raw.removePrefix("https://").removePrefix("//").replace("%%",size)).toHttpUrlOrNull() ?: return null
    return url.takeIf { it.host in setOf("avatars.yandex.net","avatars.mds.yandex.net","avatars.yandex.ru")
        && it.username.isEmpty() && it.password.isEmpty() && it.port == 443 }?.toString()
}

// Yandex provides a separate transparent composition for My Wave, not the square artist photo.
private fun JSONObject.cutout(field: String = "cutoutCover") =
    optJSONObject(field)?.str("uri")?.let { artworkUrl(it,"orig") }

fun song(data: JSONObject): Song? {
    val item = data.optJSONObject("track") ?: data
    if (!item.optBoolean("available",true)) return null
    val album = item.optJSONArray("albums")?.optJSONObject(0)
    val version = item.str("version")
    val title = item.str("title") ?: return null
    return Song(item.id() ?: return null, if (version == null) title else "$title ($version)",
        item.artists().ifBlank { "Неизвестный исполнитель" },item.optLong("durationMs").coerceAtLeast(0),
        item.art() ?: album?.art(), album?.id(), item.optJSONArray("artists")?.optJSONObject(0)?.id(),
        item.str("contentWarning") == "explicit" || album?.str("contentWarning") == "explicit", album?.str("genre"),album?.str("title"),
        credits = sections(item.optJSONArray("artists"),"artist").distinctBy { it.id },
        cutoutCover = item.cutout() ?: item.optJSONArray("artists")?.optJSONObject(0)?.cutout()
            ?: item.cutout("artistCutoutCover"),
        realId = item.realTrackId())
}

fun songs(items: JSONArray?) = items.objects().mapNotNull(::song)

internal fun sections(items: JSONArray?, type: String): List<Section> = items.objects().mapNotNull { raw ->
    val o = raw.optJSONObject(type) ?: raw
    val id = if (type == "playlist") {
        val uid = o.optLong("uid",o.optJSONObject("owner")?.optLong("uid") ?: 0)
        val kind = o.optLong("kind")
        if (uid <= 0 || kind <= 0) return@mapNotNull null
        "$uid/$kind"
    } else o.id() ?: return@mapNotNull null
    Section(type,id,o.str("title") ?: o.str("name") ?: return@mapNotNull null,
        when(type) {
            "artist" -> "Исполнитель"
            "playlist" -> o.optJSONObject("owner")?.str("name") ?: "Плейлист"
            else -> o.artists()
        },o.art())
}

internal data class ArtistProfile(
    val artist: Section,
    val likes: Long?,
    val albums: List<Section>,
    val similar: List<Section>,
    val popular: List<Song>
)

internal fun artistProfile(id: String, data: JSONObject): ArtistProfile? {
    val raw = data.optJSONObject("artist") ?: return null
    val artist = sections(JSONArray().put(raw),"artist").firstOrNull { it.id == id } ?: return null
    val likes = raw.str("likesCount")?.toLongOrNull()?.takeIf { it >= 0 }
    val albums = listOf("lastReleases","albums","alsoAlbums").flatMap {
        sections(data.optJSONArray(it),"album")
    }.distinctBy { it.id }
    val similar = sections(data.optJSONArray("similarArtists"),"artist").distinctBy { it.id }.filterNot { it.id == id }
    return ArtistProfile(artist, likes, albums, similar, songs(data.optJSONArray("popularTracks")))
}

internal fun followedArtistIds(items: JSONArray): Set<String>? {
    val ids = mutableSetOf<String>()
    for (i in 0 until items.length()) {
        val row = items.optJSONObject(i) ?: return null
        ids += (row.optJSONObject("artist") ?: row).id() ?: return null
    }
    return ids
}

internal fun releaseIds(o: JSONObject): List<String> {
    val items=o.optJSONArray("newReleases") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val value = items.optJSONObject(i)?.id() ?: items.optString(i)
        value.takeIf { it.matches(Regex("[0-9]{1,20}")) }
    }.distinct()
}

internal fun searchResult(o: JSONObject) = Results(songs(o.optJSONObject("tracks")?.optJSONArray("results")),
    sections(o.optJSONObject("albums")?.optJSONArray("results"),"album"),
    sections(o.optJSONObject("artists")?.optJSONArray("results"),"artist"),
    sections(o.optJSONObject("playlists")?.optJSONArray("results"),"playlist"))

enum class QualityMode(val label: String) {
    AUTO("Авто"), AAC("AAC"), MP3("MP3"), FLAC("FLAC"), SAVE("Экономия")
}

// Only this summary may outlive the request. Never retain signed stream URLs in the UI.
internal data class StreamOffer(
    val mode: QualityMode,
    val bitrate: Int,
    val available: Map<String, List<Int>>,
    val reason: String?
)

internal class Stream(val url: String, val codec: String, val offer: StreamOffer)
private class Candidate(val url: String, val bitrate: Int, val codec: String)
internal fun JSONObject.isFlac() = optString("codec").trim().lowercase() in
    setOf("flac","flac-mp4","audio/flac","audio/x-flac")

internal fun streamEntries(result: Any, id: String): JSONArray {
    val accepted=JSONArray()
    fun collect(value: Any?, depth: Int) {
        if(depth>4) return
        when(value) {
            is JSONArray -> value.objects().forEach { collect(it,depth+1) }
            is JSONObject -> {
                if(value.has("trackId") && value.optString("trackId")!=id) return
                if(value.has("codec")) accepted.put(value)
                else if(!value.optBoolean("preview") && !value.protectedAudio()) {
                    for(key in listOf("downloadInfo","download-info","result","data")) collect(value.opt(key),depth+1)
                }
            }
        }
    }
    collect(result,0)
    return accepted
}

private fun JSONObject.protectedAudio() =
    listOf("encrypted","drm").any { has(it) && optBoolean(it,true) } ||
    !isNull("key") || optString("transport").lowercase().startsWith("enc")

// FileInfo is a single selected file, unlike the legacy DownloadInfo list.
// Accept only a matching, clear lossless response from the signed-in account.
internal fun losslessFile(result: JSONObject, id: String, mode: QualityMode): Stream? {
    if (mode!=QualityMode.FLAC && mode!=QualityMode.AUTO) return null
    fun find(value: Any?, depth: Int, matched: Boolean): String? {
        if (depth > 5) return null
        if (value is JSONArray) {
            for (i in 0 until value.length()) find(value.opt(i), depth+1, matched)?.let { return it }
            return null
        }
        if (value !is JSONObject || !value.isNull("error") || value.protectedAudio() ||
            value.has("preview") && value.optBoolean("preview",true) ||
            value.has("direct") && !value.optBoolean("direct") ||
            value.has("trackId") && value.optString("trackId") != id ||
            value.has("transport") && value.optString("transport") != "raw" ||
            value.has("quality") && value.optString("quality") != "lossless") return null
        val identified = matched || value.has("trackId")
        if (value.has("codec")) {
            if (!identified || !value.isFlac() || !value.has("transport") || !value.has("quality")) return null
            return value.audioLink()
        }
        for (key in listOf("downloadInfo","download-info","result","data"))
            find(value.opt(key), depth+1, identified)?.let { return it }
        return null
    }
    val link = find(result,0,false) ?: return null
    return Stream(link,"FLAC",StreamOffer(mode,0,mapOf("FLAC" to emptyList()),null))
}

private fun JSONObject.audioLink(): String? {
    for (key in listOf("downloadInfoUrl","url")) audioUrl(optString(key))?.let { return it }
    val urls = optJSONArray("urls") ?: return null
    for (i in 0 until urls.length()) audioUrl(urls.optString(i))?.let { return it }
    return null
}

private fun audioUrl(raw: String): String? {
    val link=raw.toHttpUrlOrNull() ?: return null
    if (!link.isHttps || link.port != 443 || link.username.isNotEmpty() || link.password.isNotEmpty() ||
        listOf("strm.yandex.net","strm.yandex.ru","storage.yandex.net","storage.yandexcloud.net")
            .none { allowed -> link.host == allowed || link.host.endsWith(".$allowed") }) return null
    return link.toString()
}

internal fun streamChoice(options: JSONArray, limit: Int) =
    streamChoice(options, if(limit<=128) QualityMode.SAVE else QualityMode.AUTO)

internal fun streamChoice(options: JSONArray, mode: QualityMode): Stream? {
    val entries = options.objects()
    val choices = entries.mapNotNull {
        val codec=if(it.isFlac()) "FLAC" else it.optString("codec").trim().uppercase()
        if (it.optBoolean("preview",true) || !it.optBoolean("direct") || codec !in setOf("MP3","AAC","FLAC") ||
            it.protectedAudio()) return@mapNotNull null
        val link = it.audioLink() ?: return@mapNotNull null
        Candidate(link, it.optInt("bitrateInKbps").coerceAtLeast(0),codec)
    }
    val best=choices.maxWithOrNull(compareBy<Candidate> { it.codec=="FLAC" }.thenBy { it.bitrate }) ?: return null
    val available = choices.groupBy { it.codec }.mapValues { (_, variants) ->
        variants.map { it.bitrate }.filter { it > 0 }.distinct().sortedDescending()
    }
    fun select(track: Candidate, reason: String? = null) =
        Stream(track.url,track.codec,StreamOffer(mode,track.bitrate,available,reason))
    return when(mode) {
        QualityMode.AUTO, QualityMode.FLAC -> {
            val reason = when {
                best.codec == "FLAC" -> null
                entries.any { it.isFlac() } ->
                    "FLAC указан, но для этой записи нет доступного прямого потока FLAC."
                else -> "Среди доступных потоков нет FLAC. Играет ${best.codec}."
            }
            select(best, reason)
        }
        QualityMode.SAVE -> {
            val known=choices.filter { it.codec!="FLAC" && it.bitrate>0 }
            known.filter { it.bitrate<=128 }.maxByOrNull { it.bitrate }?.let { return select(it) }
            val low=known.minByOrNull { it.bitrate } ?: best
            select(low,"Нет подтверждённого варианта до 128 кбит/с")
        }
        else -> {
            choices.filter { it.codec==mode.name }.maxByOrNull { it.bitrate }?.let { return select(it) }
            select(best,"${mode.label} недоступен для этой записи")
        }
    }
}

fun freshSongs(batch: List<Song>, recent: List<String>): List<Song> {
    val seen = recent.toMutableSet()
    return batch.filter { seen.add(it.id) }
}
