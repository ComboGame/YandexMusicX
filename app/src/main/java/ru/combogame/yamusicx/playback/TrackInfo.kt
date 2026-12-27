package ru.combogame.yamusicx.playback

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import ru.combogame.yamusicx.ui.components.Art

data class TrackInfo(val title: String?, val artist: String?, val art: Art?, val durationMs:Long? = null)

internal fun readInfo(context: Context, uri: Uri, includeCover: Boolean = true): TrackInfo? = try {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        fun tag(key: Int) = reader.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
        TrackInfo(tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
            tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            if (includeCover) reader.embeddedPicture?.let(::decodeCover) else null,
            tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
    } finally {
        reader.release()
    }
} catch (_: Exception) {
    null // A missing tag or revoked document grant must not block playback.
}

internal fun decodeCover(bytes: ByteArray): Art? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1024) {
        options.inSampleSize = options.inSampleSize * 2
    }
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { Art(it) }
}
