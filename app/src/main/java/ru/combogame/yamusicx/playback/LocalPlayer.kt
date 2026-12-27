package ru.combogame.yamusicx.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import ru.combogame.yamusicx.data.yandex.Song
import androidx.media3.common.MediaItem
import coil3.imageLoader
import coil3.request.*
import coil3.toBitmap

data class Playback(
    val controller: MediaController,
    val uri: Uri?,
    val title: String,
    val playing: Boolean,
    val failed: Boolean,
    val shuffle: Boolean,
    val repeat: Int,
    val index: Int,
    val ids: List<String>,
    val titles: List<String>,
    val items: List<MediaItem>,
    val buffering: Boolean
) {
    val count get() = titles.size
    val current get() = items[index]
    val song get() = current.asSong()
    val station get() = current.station
    internal val details get() = AudioState.details?.takeIf { it.entry == current.mediaId && !failed }
    internal val recording get() = details?.recording
    val message get() = if (failed) AudioState.error ?: if (song == null) "Файл недоступен" else "Ошибка потока"
        else if(station!=null) AudioState.waveError else null

    fun toggle() = with(controller) {
        if (playWhenReady && playerError == null && playbackState != Player.STATE_ENDED) pause() else {
            if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(0)
            if (playerError != null) seekTo(currentPosition.coerceAtLeast(0))
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
    }

    fun move(forward: Boolean) = with(controller) {
        if (forward) {
            if (hasNextMediaItem()) seekToNextMediaItem()
        } else if (hasPreviousMediaItem()) seekToPreviousMediaItem() else seekTo(0)
        if (playbackState == Player.STATE_IDLE) prepare()
    }

    fun stop() { controller.stop(); controller.clearMediaItems() }
}

class LocalPlayer {
    var controller by mutableStateOf<MediaController?>(null)
        internal set
    var files by mutableStateOf(emptyList<MediaItem>())
        private set

    fun addFiles(items: List<MediaItem>) {
        files = (items + files).filter { it.requestMetadata.mediaUri?.scheme=="content" }
            .distinctBy { it.requestMetadata.mediaUri }
    }

    fun playFile(index: Int, files: List<MediaItem> = this.files) {
        val player = controller ?: return
        if(index !in files.indices) return
        val queue = files.mapIndexed { i,item ->
            item.buildUpon().setMediaId("local-$i").build()
        }
        player.setMediaItems(queue,index,0L)
        player.prepare()
        player.play()
    }

    fun play(songs: List<Song>, index: Int, source: String, station: String? = null) {
        val player = controller ?: return
        if (index !in songs.indices) return
        val items = songs.map { remoteItem(it,source,station) }
        if (station != null) {
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.shuffleModeEnabled = false
        }
        player.setMediaItems(items,index,0L)
        player.prepare()
        player.play()
    }

    fun enqueue(song: Song, next: Boolean) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return play(listOf(song),0,"Очередь")
        player.addMediaItem(if (next) player.currentMediaItemIndex+1 else player.mediaItemCount,remoteItem(song,"Очередь"))
    }

    var info by mutableStateOf<TrackInfo?>(null)
        internal set
    var playback by mutableStateOf<Playback?>(null)
        internal set
    var error by mutableStateOf<String?>(null)
    var choose by mutableStateOf<(() -> Unit)?>(null)

    fun update(player: MediaController) {
        controller = player
        if (playback?.uri != player.currentMediaItem?.requestMetadata?.mediaUri) info = null
        playback = player.currentMediaItem?.let {
            val items = List(player.mediaItemCount) { i -> player.getMediaItemAt(i) }
            Playback(player, it.requestMetadata.mediaUri, it.mediaMetadata.title?.toString() ?: "Аудиофайл",
                player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null,
                player.playerError != null, player.shuffleModeEnabled, player.repeatMode,
                player.currentMediaItemIndex,items.map { item -> item.mediaId },
                items.map { item -> item.mediaMetadata.title?.toString().orEmpty() },items,
                player.playbackState == Player.STATE_BUFFERING)
        }
    }
}

private fun readSelection(context: Context, uris: List<Uri>, persist: Boolean = true) = uris.mapIndexed { i, uri ->
    require(uri.scheme == "content")
    val resolver = context.contentResolver
    if(persist) {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Originals(context).addToLibrary(uri)
    }
    val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    localItem(uri, title ?: "Аудиофайл ${i+1}", i)
}

@Composable
fun rememberLocalPlayer(): LocalPlayer {
    val context = LocalContext.current.applicationContext
    val local = remember { LocalPlayer() }
    val scope = rememberCoroutineScope()
    var controller by remember { mutableStateOf<MediaController?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            try {
                val items = withContext(Dispatchers.IO) { readSelection(context, uris) }
                local.addFiles(items)
                val current = checkNotNull(controller)
                current.setMediaItems(items)
                current.prepare()
                current.play()
                local.error = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                local.error = "Не удалось открыть файлы. Выберите их заново"
            }
        }
    }
    LaunchedEffect(context) {
        val saved = withContext(Dispatchers.IO) {
            val originals = Originals(context)
            context.contentResolver.persistedUriPermissions.filter {
                it.isReadPermission && !android.provider.DocumentsContract.isTreeUri(it.uri) && !originals.exclusiveGrant(it.uri)
            }.sortedByDescending { it.persistedTime }
                .mapNotNull { grant -> runCatching { readSelection(context,listOf(grant.uri),false).first() }.getOrNull() }
        }
        local.addFiles(saved)
    }
    var attempt by remember { mutableIntStateOf(0) }
    DisposableEffect(context, attempt) {
        val session = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        var disposed = false
        fun reconnect() {
            if (disposed) return
            controller = null
            local.playback = null
            local.controller = null
            local.choose = null
            local.error = "Переподключение к плееру"
            scope.launch {
                delay(1500)
                if (!disposed) attempt++
            }
        }
        val future = MediaController.Builder(context, session).setListener(object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) { reconnect() }
        }).buildAsync()
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if(events.size()==1 && events.contains(Player.EVENT_VOLUME_CHANGED)) return
                controller?.let(local::update)
            }
        }
        future.addListener({
            if (!disposed) try {
                val player = future.get()
                local.error = null
                controller = player
                player.addListener(listener)
                local.update(player)
                local.choose = { picker.launch(arrayOf("audio/*")) }
            } catch (_: Exception) { reconnect() }
        }, context.mainExecutor)
        onDispose {
            disposed = true
            controller?.removeListener(listener)
            MediaController.releaseFuture(future)
        }
    }
    val uri = local.playback?.uri
    LaunchedEffect(uri) {
        local.info = null
        val song = local.playback?.song
        if (song != null) {
            local.info = TrackInfo(song.title,song.artist,null)
            if (song.cover != null) {
                val art = loadArtwork(context, song.cover, preview = false)
                local.info = TrackInfo(song.title,song.artist,art)
            }
        } else if (uri != null) local.info = withContext(Dispatchers.IO) { readInfo(context,uri) }
    }
    return local
}

internal suspend fun loadArtwork(context: Context, url: String, preview: Boolean) = withContext(Dispatchers.IO) {
    val data = if (preview) url else url.replace("400x400","1000x1000")
    val request = ImageRequest.Builder(context).data(data)
        .size(if (preview) 400 else 1024).allowHardware(false).build()
    val image = context.imageLoader.execute(request).image ?: if (data != url)
        context.imageLoader.execute(request.newBuilder().data(url).build()).image else null
    image?.let { ru.combogame.yamusicx.ui.components.Art(it.toBitmap()) }
}
