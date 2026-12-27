package ru.combogame.yamusicx.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject
import ru.combogame.yamusicx.data.yandex.Section
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.data.yandex.realTrackId
import ru.combogame.yamusicx.data.yandex.sections
import ru.combogame.yamusicx.data.yandex.artworkUrl
import java.util.UUID

val MediaItem.sourceTitle get() = mediaMetadata.albumTitle?.toString() ?: "На устройстве"
val MediaItem.station get() = mediaMetadata.extras?.getString("station")
val MediaItem.trackId get() = requestMetadata.mediaUri?.takeIf { it.scheme == "ymx" && it.host == "track" }?.lastPathSegment

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun remoteItem(song: Song, source: String, station: String? = null, inRoom: Boolean = false): MediaItem {
    require(song.id.matches(Regex("[0-9]{1,20}")))
    val uri = Uri.parse("ymx://track/${song.id}")
    val extras = Bundle().apply {
        putString("station",station)
        putBoolean("inRoom",inRoom)
        putString("batch",song.batch)
        putString("album",song.album)
        putString("artistId",song.artistId)
        putString("cutoutCover",song.cutoutCover)
        song.realId?.let { putString("realId",it) }
        if (song.credits.isNotEmpty()) {
            putStringArray("artistIds",song.credits.map { it.id }.toTypedArray())
            putStringArray("artistNames",song.credits.map { it.name }.toTypedArray())
            putStringArray("artistPhotos",song.credits.map { it.cover.orEmpty() }.toTypedArray())
        }
        putBoolean("explicit",song.explicit)
        putString("genre",song.genre)
        putString("albumName",song.albumName)
    }
    val entry=UUID.randomUUID().toString()
    return MediaItem.Builder().setMediaId(entry).setCustomCacheKey(entry).setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist)
            .setAlbumTitle(source).setArtworkUri(song.cover?.let(Uri::parse))
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setDurationMs(song.duration).setExtras(extras)
            .setIsBrowsable(false).setIsPlayable(true).build()).build()
}

fun MediaItem.asSong(): Song? {
    val id = trackId ?: return null
    val m = mediaMetadata
    val ids = m.extras?.getStringArray("artistIds")
    val names = m.extras?.getStringArray("artistNames")
    val photos = m.extras?.getStringArray("artistPhotos")
    val credits = ids?.mapIndexedNotNull { i, artistId ->
        val name = names?.getOrNull(i) ?: return@mapIndexedNotNull null
        Section("artist",artistId,name,"Исполнитель",photos?.getOrNull(i)?.ifEmpty { null })
    }.orEmpty()
    return Song(id,m.title.toString(),m.artist.toString(),m.durationMs ?: 0,m.artworkUri?.toString(),
        m.extras?.getString("album"),m.extras?.getString("artistId"),m.extras?.getBoolean("explicit") == true,
        m.extras?.getString("genre"),m.extras?.getString("albumName"),m.extras?.getString("batch"),credits,
        m.extras?.getString("cutoutCover"),m.extras?.getString("realId"))
}

fun queueRow(item: MediaItem): JSONObject? {
    val uri = item.requestMetadata.mediaUri ?: return null
    if (uri.scheme != "content" && item.trackId == null) return null
    val row = JSONObject().put("uri",uri.toString()).put("title",item.mediaMetadata.title)
    item.asSong()?.let { song ->
        row.put("artist",song.artist).put("duration",song.duration).put("cover",song.cover)
            .put("inRoom",item.mediaMetadata.extras?.getBoolean("inRoom") == true)
            .put("album",song.album).put("artistId",song.artistId).put("explicit",song.explicit)
            .put("genre",song.genre).put("albumName",song.albumName).put("source",item.sourceTitle).put("station",item.station)
        // A recommendation batch belongs to this station, never to a copy enqueued from search.
        if (item.station != null) row.put("batch", song.batch)
        song.cutoutCover?.let { row.put("cutoutCover",it) }
        song.realId?.let { row.put("realId",it) }
        if (song.credits.isNotEmpty()) row.put("credits", JSONArray().apply {
            song.credits.forEach { put(JSONObject().put("id",it.id).put("name",it.name).put("coverUri",it.cover)) }
        })
    }
    return row
}

fun restoreRow(row: JSONObject, index: Int): MediaItem {
    val uri = Uri.parse(row.getString("uri"))
    val title = row.getString("title")
    if (uri.scheme == "content") return localItem(uri,title,index)
    require(uri.scheme == "ymx" && uri.host == "track")
    fun optional(key: String) = row.optString(key).ifBlank { null }
    return remoteItem(Song(requireNotNull(uri.lastPathSegment),title,row.getString("artist"),row.optLong("duration"),
        optional("cover"),optional("album"),optional("artistId"),row.optBoolean("explicit"),optional("genre"),optional("albumName"),
        batch = optional("batch").takeIf { optional("station") != null },
        credits = sections(row.optJSONArray("credits"),"artist"),
        cutoutCover = optional("cutoutCover")?.let { artworkUrl(it,"orig") },
        realId = row.realTrackId()),
        row.getString("source"),optional("station"),row.optBoolean("inRoom"))
}
