package ru.combogame.yamusicx.data.yandex

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.UUID

internal enum class LyricsSource(val label: String) { LRCLIB("LRCLIB"), YANDEX("Яндекс") }

internal data class LyricsPolicy(val online: Boolean = true, val lrclib: Boolean = true) {
    fun allows(source: LyricsSource) = online && (source != LyricsSource.LRCLIB || lrclib)
}

internal data class LyricSheet(val source: LyricsSource, val lines: List<Line>, val cached: Boolean) {
    val synced get() = lines.firstOrNull()?.time != null
}

/** Network lyrics are disposable. Imported LRC/TXT files live separately and always win. */
internal class LyricsRepository(
    cacheDir: File,
    private val profile: String?,
    private val request: suspend (LyricsSource, Song) -> String? = { source, song ->
        when (source) {
            LyricsSource.LRCLIB -> LyricsLibrary.find(song)
            LyricsSource.YANDEX -> MusicApi.lyrics(song.id)
        }
    }
) {
    private val dir=File(cacheDir,"lyrics")

    private fun file(song: Song, source: LyricsSource): File {
        val key="$profile:$source:${song.id}:${song.duration}"
        return File(dir,"${UUID.nameUUIDFromBytes(key.toByteArray())}.txt")
    }

    private fun save(target: File, text: String) {
        dir.mkdirs()
        val temp=File.createTempFile("update", ".tmp", dir)
        try {
            temp.writeText(text)
            Files.move(temp.toPath(),target.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
        } finally { temp.delete() }
        dir.listFiles()?.filter { it.extension=="txt" }?.sortedByDescending { it.lastModified() }
            ?.drop(100)?.forEach { it.delete() }
    }

    fun load(
        song: Song,
        policy: LyricsPolicy,
        sources: List<LyricsSource> = LyricsSource.entries,
        refresh: Boolean = false
    ): Flow<LyricSheet> = flow {
        val cached=sources.mapNotNull { source ->
            runCatching {
                val raw=file(song,source).inputStream().use(::readLyrics)
                LyricSheet(source,parseLyrics(raw),cached=true)
            }.getOrNull()
        }
        var best=cached.firstOrNull { it.synced } ?: cached.firstOrNull()
        best?.let { emit(it) }
        if (!refresh && best?.synced==true) return@flow
        var failure: Exception?=null
        for (source in sources) {
            if (!policy.allows(source) || (!refresh && cached.any { it.source==source })) continue
            currentCoroutineContext().ensureActive()
            val sheet=try {
                val text=request(source,song) ?: continue
                val raw=readLyrics(text.byteInputStream())
                currentCoroutineContext().ensureActive()
                runCatching { save(file(song,source),raw) } // A full cache must not hide a valid response.
                LyricSheet(source,parseLyrics(raw),cached=false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure=e
                continue
            }
            // Show plain text immediately while looking for timestamps at the other source.
            if (best==null || sheet.synced || (!best.synced && best.source==source)) {
                emit(sheet)
                best=sheet
            }
            if (sheet.synced) break
        }
        if (best==null && failure!=null) throw failure
    }.flowOn(Dispatchers.IO)
}
