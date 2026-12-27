package ru.combogame.yamusicx.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import kotlinx.coroutines.*
import ru.combogame.yamusicx.data.yandex.MusicApi
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.data.yandex.artworkUrl
import java.io.File
import java.util.UUID

internal data class Portrait<T>(val image: T, val cutout: Boolean)
internal data class WaveArtwork(val portrait: Portrait<ImageBitmap>?)

// Keep the decoded portrait and any in-flight request above the tab switch, just like local.info.art.
// A new song gets its own state immediately, so a late response cannot replace the next portrait.
@Composable
internal fun rememberWaveArtwork(ui: MusicUi): State<WaveArtwork?> {
    val context = LocalContext.current.applicationContext
    val account = ui.library.uid
    val profile = if (account != null) MusicApi.profile else null
    val song = ui.local.playback?.takeIf { account != null && it.station != null }?.song
    val result = remember(profile,song) { mutableStateOf<WaveArtwork?>(null) }
    LaunchedEffect(result) {
        if (song == null) return@LaunchedEffect
        val portrait = withContext(Dispatchers.IO) {
            WavePortraits(context.cacheDir,profile).load(song) { url ->
                val request = ImageRequest.Builder(context).data(url).size(1024).build()
                context.imageLoader.execute(request).image?.toBitmap()?.asImageBitmap()
            }
        }
        result.value = WaveArtwork(portrait)
    }
    return result
}

// Older queues have no cutout link. Cache only the small link lookup per account and song.
// Encoded images remain in Coil's own cache. Never expose a temporary photo while resolving a cutout.
internal class WavePortraits(
    cacheDir: File,
    private val profile: String?,
    private val track: suspend (String) -> Song? = { MusicApi.tracks(listOf(it)).firstOrNull() },
    private val artist: suspend (String) -> String? = { MusicApi.artist(it).artist.cover }
) {
    private val dir = File(cacheDir,"wave-portraits")

    suspend fun <T : Any> load(song: Song, decode: suspend (String) -> T?): Portrait<T>? {
        val id = song.artistId ?: song.credits.firstOrNull()?.id
        val photo = song.credits.firstOrNull { it.id == id }?.cover
        val tried = mutableSetOf<String>()
        suspend fun attempt(url: String?, cutout: Boolean): Portrait<T>? {
            if (url == null || !tried.add(url)) return null
            currentCoroutineContext().ensureActive()
            return optional { decode(url) }?.let { Portrait(it,cutout) }
        }
        attempt(song.cutoutCover,true)?.let { return it }
        if (profile == null) return attempt(photo,false)
        val key = UUID.nameUUIDFromBytes("$profile:${song.id}:$id".toByteArray())
        val file = File(dir,"$key.txt")
        val cached = optional {
            file.takeIf { it.isFile && System.currentTimeMillis() - it.lastModified() < 7L*24*60*60*1000 }
                ?.readLines()
        }
        if (cached != null) {
            val cutout = cached.firstOrNull() == "cutout"
            val link = cached.getOrNull(1)?.let { artworkUrl(it,if (cutout) "orig" else "400x400") }
            attempt(link,cutout)?.let { return it }
        }
        currentCoroutineContext().ensureActive()
        val fresh = if (song.cutoutCover == null) optional { track(song.id) } else null
        currentCoroutineContext().ensureActive()
        val cutout = fresh?.cutoutCover
        attempt(cutout,true)?.let {
            save(file,"cutout",cutout)
            return it
        }
        val artistId = id ?: fresh?.artistId ?: fresh?.credits?.firstOrNull()?.id
        val primary = fresh?.credits?.firstOrNull { it.id == artistId }?.cover
        suspend fun fallback(url: String?): Portrait<T>? = attempt(url,false)?.also {
            // A temporary network error must not permanently hide a better image.
            if (fresh != null && cutout == null) save(file,"photo",url)
        }
        return fallback(primary) ?: fallback(photo) ?: artistId?.let { fallback(optional { artist(it) }) }
    }

    private fun save(file: File, type: String, url: String?) {
        if (url == null) return
        optional {
            dir.mkdirs()
            file.writeText("$type\n$url")
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(32)?.forEach { it.delete() }
        }
    }

    private inline fun <T> optional(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
