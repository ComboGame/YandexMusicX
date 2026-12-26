package ru.combogame.yamusicx.playback

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import ru.combogame.yamusicx.data.yandex.readLyrics
import java.io.File
import java.util.UUID

// Queue positions change. Bind the private copy to the audio document instead.
internal fun lyricsFile(context: Context, audio: Uri): File =
    File(context.noBackupFilesDir, "lyrics-${UUID.nameUUIDFromBytes(audio.toString().toByteArray())}.txt")

internal fun importLyrics(context: Context, audio: Uri, document: Uri) {
    require(document.scheme == "content")
    val text = requireNotNull(context.contentResolver.openInputStream(document)).use(::readLyrics)
    val target = AtomicFile(lyricsFile(context, audio))
    val out = target.startWrite()
    try {
        out.write(text.toByteArray())
        target.finishWrite(out)
    } catch (e: Exception) {
        target.failWrite(out)
        throw e
    }
}
