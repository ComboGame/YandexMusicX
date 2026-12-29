package ru.combogame.yamusicx.playback

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock.elapsedRealtime
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import kotlinx.coroutines.*
import ru.combogame.yamusicx.MainActivity
import ru.combogame.yamusicx.R
import ru.combogame.yamusicx.data.yandex.*

fun localItem(uri: Uri, title: String, slot: Int): MediaItem =
    MediaItem.Builder().setMediaId("local-$slot").setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("На устройстве")
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setIsPlayable(true).setIsBrowsable(false).build()).build()

internal fun privateOutput(type: Int) = when (type) {
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET -> true
    else -> false
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private val failures = mutableSetOf<String>()
    private val storage by lazy { getSharedPreferences("local_queue", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadingWave: Job? = null
    private var lastBatch: String? = null
    private var advanceFrom: String? = null
    private val events=kotlinx.coroutines.channels.Channel<Pair<String,WaveEvent>>(64)
    private val wave=WaveSession { event -> MusicApi.profile?.let { events.trySend(it to event) } }
    private fun syncWave() {
        val item=player.currentMediaItem
        if(item==null || player.playbackState==Player.STATE_ENDED) {
            wave.finish(item!=null,elapsedRealtime())
        } else wave.playing(item.mediaId,item.station,item.mediaMetadata.extras?.getString("batch"),
            item.trackId,player.isPlaying,elapsedRealtime())
    }

    private fun refill(force:Boolean=false) {
        val current = player.currentMediaItem ?: return
        val station = current.station ?: return
        val size = player.mediaItemCount
        if ((!force && (!player.playWhenReady || player.currentMediaItemIndex < size - 4)) || loadingWave?.isActive == true) return
        val tail = player.getMediaItemAt(size - 1).mediaId
        if (!force && lastBatch == tail) return
        lastBatch = tail
        AudioState.waveError=null
        val recent = (maxOf(size-60,0) until size).mapNotNull { player.getMediaItemAt(it).trackId }
        loadingWave = scope.launch {
            val more = try {
                var batch=emptyList<Song>()
                for(attempt in 0..2) {
                    if(attempt>0) delay(1500L*attempt)
                    batch=try { withContext(Dispatchers.IO) { freshSongs(MusicApi.wave(station,recent),recent) } }
                    catch(e:java.io.IOException) { if(e is MusicFailure) throw e else emptyList() }
                    if(batch.isNotEmpty()) break
                }
                batch
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
            val skip = advanceFrom == tail && player.currentMediaItem?.mediaId == tail
            advanceFrom = null
            if (player.mediaItemCount != size || player.currentMediaItem?.station != station ||
                player.getMediaItemAt(size-1).mediaId != tail) return@launch
            if (more.isNotEmpty()) {
                val ended = player.playbackState == Player.STATE_ENDED
                val originals = Originals(this@PlaybackService)
                player.addMediaItems(more.map { originals.route(remoteItem(it,current.sourceTitle,station)) })
                if (ended || skip) {
                    player.seekToDefaultPosition(size)
                    if(force && !skip) player.play()
                }
            } else {
                AudioState.waveError = "Волна не загрузилась. Нажмите повтор"
            }
        }
    }

    private val sleepTimer = object : Runnable {
        override fun run() {
            if (AudioState.timer > 0 && android.os.SystemClock.elapsedRealtime() >= AudioState.timer) {
                player.pause()
                AudioState.timer = 0L
            }
            if (player.isPlaying && (AudioState.output==null || AudioState.device=="—")) route()
            handler.postDelayed(this,1000)
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var listener: Player.Listener
    private val processors = java.util.WeakHashMap<ExoPlayer,FxProcessor>()
    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    private fun buildPlayer(focus: Boolean, fx: FxProcessor = FxProcessor()) = ExoPlayer.Builder(this,FxRenderers(this,fx))
        .setMediaSourceFactory(AudioState.sources(this))
        .setAudioAttributes(musicAttributes,focus)
        // Match the in-app Previous button even when the track has played for several minutes.
        .setMaxSeekToPreviousPositionMs(Long.MAX_VALUE)
        .setHandleAudioBecomingNoisy(true).build().also { engine ->
            processors[engine] = fx
            if (focus) Effects.active = fx
            engine.addAnalyticsListener(object: AnalyticsListener {
                override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int,
                                              bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                    fx.underruns++
                }
                override fun onAudioTrackInitialized(eventTime:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) {
                    val config=audioTrackConfig
                    outputs[engine]=OutputInfo(if(config.encoding==C.ENCODING_PCM_FLOAT) "Float" else "Integer",
                        pcmDepth(config.encoding), Integer.bitCount(config.channelConfig),config.sampleRate)
                    if(engine===player) {
                        AudioState.output=outputs[engine]
                        route()
                    }
                }
                override fun onAudioTrackReleased(eventTime:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) {
                    // Releases may arrive after the next AudioTrack has already started.
                    val live = liveOutput(engine)
                    if (live == null) outputs.remove(engine) else outputs[engine]=live
                    if(engine===player) AudioState.output=live
                }
            })
        }

    private val outputs=java.util.WeakHashMap<ExoPlayer,OutputInfo>()

    private val fade = Crossfade(handler,{ player },{ buildPlayer(false) },::promote,scope,Automix(this))

    private fun promote(next: ExoPlayer) {
        wave.finish(true,elapsedRealtime())
        val previous=player
        previous.removeListener(listener)
        previous.pause()
        next.setAudioAttributes(musicAttributes,true)
        next.setHandleAudioBecomingNoisy(true)
        session.setPlayer(next)
        player=next
        AudioState.output=outputs[next]
        route()
        syncWave()
        player.addListener(listener)
        previous.release()
        Effects.active = processors[next]
        AudioState.update(player)
        save()
        refill()
    }

    private val preferences by lazy { getSharedPreferences("appearance",MODE_PRIVATE) }
    private val sourcePrefs by lazy { Originals(this).prefs }
    private val rejected = mutableSetOf<String>()
    private var switching = false
    private val sourceChange = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
        if (key == null || key == "enabled" || key.startsWith("manual:") || key.startsWith("index:")) {
            rejected.clear()
            reroute()
        }
    }

    private fun reroute(fallback: Boolean = false) {
        val index = player.currentMediaItemIndex
        val current = player.currentMediaItem ?: return
        val originals = Originals(this)
        val items = List(player.mediaItemCount) { i ->
            val item = player.getMediaItemAt(i)
            if (i == index) originals.route(item,rejected) else if (fallback) item else originals.route(item)
        }
        if (items.indices.all { items[it] === player.getMediaItemAt(it) }) return
        fade.cancel()
        if (items[index] === current) {
            // Invalidate preloads without interrupting an unrelated song.
            for (i in items.indices) if (items[i] !== player.getMediaItemAt(i)) player.replaceMediaItem(i,items[i])
            return
        }
        val ended = player.playbackState == Player.STATE_ENDED
        if (ended) player.pause()
        val prepared = fallback || (!ended && player.playbackState != Player.STATE_IDLE)
        val position = if (ended) 0L else player.currentPosition.coerceAtLeast(0)
        val catalogDuration = current.mediaMetadata.durationMs ?: 0L
        val resumeAt = if (items[index].recording == null && catalogDuration in 1..position) 0L else position
        AudioState.details = null
        AudioState.error = null
        switching = true
        try {
            player.setMediaItems(items,index,resumeAt)
            if (prepared) player.prepare()
        } finally { switching = false }
    }

    // AudioSink format is fixed when renderers are created. Replace both the main
    // renderer and any preloaded fade player, keeping the session and queue.
    private fun restartOutput() {
        fade.cancel()
        val old = player
        val playing = old.playWhenReady && old.playbackState != Player.STATE_ENDED
        val ready = old.playbackState != Player.STATE_IDLE && old.playbackState != Player.STATE_ENDED
        val next = buildPlayer(true)
        next.repeatMode = old.repeatMode
        next.shuffleModeEnabled = old.shuffleModeEnabled
        next.volume = old.volume
        next.playbackParameters = old.playbackParameters
        if(old.mediaItemCount > 0) next.setMediaItems(List(old.mediaItemCount,old::getMediaItemAt),
            old.currentMediaItemIndex,old.currentPosition.coerceAtLeast(0))
        old.removeListener(listener)
        old.pause()
        player = next
        session.setPlayer(next)
        next.addListener(listener)
        old.release()
        AudioState.output = null
        if(ready || playing) next.prepare()
        next.playWhenReady = playing
    }

    private val options = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
        if (key=="keepQueue") save()
        val old=AudioState.quality
        AudioState.preferences(preferences)
        if(key=="floatOutput") restartOutput()
        if(key=="clean") {
            if(AudioState.clean) player.playbackParameters=PlaybackParameters.DEFAULT
            Effects.epoch++
        }
        if(key=="fade" || key=="clean" || key=="automix") fade.changed()
        if(old!=AudioState.quality) invalidateNext()
    }

    private fun invalidateNext() {
        fade.changed()
        // Keep the current source and its byte ranges intact. Replace only preloaded sources.
        val index=player.nextMediaItemIndex
        if(index==C.INDEX_UNSET || index==player.currentMediaItemIndex) return
        val item=player.getMediaItemAt(index)
        if(item.trackId!=null) player.replaceMediaItem(index,item.buildUpon()
            .setCustomCacheKey(item.playbackKey(item.checkArchive)).build())
    }

    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private fun updateNetwork() {
        val caps=connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return
        val old=AudioState.quality
        AudioState.cellular=caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && connectivity.isActiveNetworkMetered)
        if(old!=AudioState.quality) invalidateNext()
        if(AudioState.waveError!=null && player.playWhenReady && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            refill(true)
    }
    private val network=object:ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network:Network,networkCapabilities:NetworkCapabilities)=updateNetwork()
    }

    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private fun liveOutput(engine: ExoPlayer): OutputInfo? {
        val track = processors[engine]?.outputTrack?.get() ?: return null
        if(track.state!=android.media.AudioTrack.STATE_INITIALIZED) return null
        return OutputInfo(if(track.audioFormat==C.ENCODING_PCM_FLOAT) "Float" else "Integer",
            pcmDepth(track.audioFormat),track.channelCount,track.sampleRate)
    }

    private fun route() {
        val track = processors[player]?.outputTrack?.get()
        liveOutput(player)?.let { AudioState.output=it }
        val device = runCatching { track?.routedDevice }.getOrNull()
            ?: if(android.os.Build.VERSION.SDK_INT>=33) runCatching {
                val attributes=android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build()
                val type=audio.getAudioDevicesForAttributes(attributes).singleOrNull()?.type
                audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).singleOrNull { it.type==type }
            }.getOrNull() else null
        AudioState.device=device?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "—"
        AudioState.route=when(device?.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Динамик"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT SCO"
            AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_SPEAKER -> "BT LE"
            AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
            AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Наушники"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            else -> "—"
        }
    }
    // A headset can disappear during transient focus loss, before playback resumes.
    private val routes = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added:Array<out AudioDeviceInfo>) {
            route()
            if (added.any { it.isSink }) { Effects.epoch++; fade.outputChanged() }
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            route()
            if (removed.any { it.isSink }) Effects.epoch++
            if (player.playWhenReady && removed.any { it.isSink && privateOutput(it.type) }) player.pause()
            else if (removed.any { it.isSink }) fade.outputChanged()
        }
    }

    private val checkpoint = object : Runnable {
        override fun run() {
            if (!player.isPlaying) return
            storage.edit().putLong("position", player.currentPosition.coerceAtLeast(0)).apply()
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Media3 owns the single MediaStyle notification and its compact transport actions.
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_music_notification)
        })
        AudioState.preferences(preferences)
        AudioState.retryWave={ refill(true) }
        // Extend the current station instead of replacing its history on a manual skip at the tail.
        AudioState.nextWave={ entry ->
            if (player.currentMediaItem?.mediaId == entry && player.currentMediaItem?.station != null) {
                if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                else {
                    advanceFrom = entry
                    refill(true)
                }
            }
        }
        AudioState.react={ id,positive -> wave.reaction(id,positive,elapsedRealtime()) }
        scope.launch(Dispatchers.IO) {
            for((profile,event) in events) {
                if(profile==MusicApi.profile) runCatching { MusicApi.feedback(event) }
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(options)
        sourcePrefs.registerOnSharedPreferenceChangeListener(sourceChange)
        if (MusicApi.profile != null && sourcePrefs.getBoolean("enabled",true)) {
            scope.launch(Dispatchers.IO) { FckCensorData.warmUp(applicationContext) }
        }
        player = buildPlayer(true)
        connectivity.registerDefaultNetworkCallback(network,handler)
        updateNetwork()
        route()
        audio.registerAudioDeviceCallback(routes, handler)
        handler.post(sleepTimer)
        restore()
        listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (switching) return
                advanceFrom = null
                rejected.clear()
                wave.finish(reason==Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,elapsedRealtime())
                AudioState.error = null
                AudioState.waveError=null
                AudioState.details = null
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    loadingWave?.cancel()
                    lastBatch = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val failed = player.currentMediaItem ?: return
                AudioState.details = null
                val resume = player.playWhenReady
                handler.post {
                    if (player.playerError !== error || player.currentMediaItem != failed) return@post
                    if (AudioState.floatOutput && error.errorCode in listOf(
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)) {
                        android.widget.Toast.makeText(this@PlaybackService,
                            "Float недоступен. Возвращаем обычный PCM.",android.widget.Toast.LENGTH_LONG).show()
                        preferences.edit().putBoolean("floatOutput",false).apply()
                        if (!resume) player.prepare()
                        return@post
                    }
                    if (failed.trackId != null) {
                        val source = AudioState.recording(failed)
                        if (source != null && rejected.add(source.uri)) {
                            reroute(fallback = true)
                            return@post
                        }
                        val issue = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<MusicFailure>().firstOrNull()
                        AudioState.error = issue?.reason ?: "Не удалось воспроизвести. Проверьте сеть и повторите"
                        player.pause()
                        return@post
                    }
                    failures.add(failed.mediaId)
                    val next = player.nextMediaItemIndex
                    if (resume && player.playWhenReady && next != C.INDEX_UNSET && player.getMediaItemAt(next).mediaId !in failures) {
                        android.widget.Toast.makeText(this@PlaybackService, "Файл недоступен, пропускаем", android.widget.Toast.LENGTH_SHORT).show()
                        player.seekToDefaultPosition(next)
                        player.prepare()
                    } else player.pause()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                route()
                handler.removeCallbacks(checkpoint)
                if (isPlaying) {
                    failures.clear()
                    AudioState.error = null
                    AudioState.update(player)
                    handler.postDelayed(checkpoint, 5000)
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                syncWave()
                if(events.containsAny(Player.EVENT_TRACKS_CHANGED,Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION)) AudioState.update(this@PlaybackService.player)
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED)) fade.changed()
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED)) refill()
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) save()
            }
        }
        player.addListener(listener)
        val openApp = PendingIntent.getActivity(this, 0,
            Intent.makeMainActivity(ComponentName(this, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        session = MediaLibrarySession.Builder(this, player, object : MediaLibrarySession.Callback {
            override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
                val resolved = mediaItems.mapNotNull { item ->
                    if (!item.mediaId.startsWith("copy:")) item else {
                        val id = item.mediaId.removePrefix("copy:")
                        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                            .firstOrNull { it.mediaId == id }?.let { original ->
                                val copy = original.buildUpon().setMediaId(java.util.UUID.randomUUID().toString())
                                if (original.trackId != null) copy.setCustomCacheKey(original.playbackKey(original.checkArchive))
                                copy.build()
                            }
                    }
                }
                val originals = Originals(this@PlaybackService)
                return Futures.immediateFuture(resolved.map { originals.route(it) })
            }

            @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
            override fun onConnectAsync(session: MediaSession, controller: MediaSession.ControllerInfo):
                ListenableFuture<MediaSession.ConnectionResult> {
                val own = controller.packageName == packageName && controller.uid == applicationInfo.uid
                if (!own && !controller.isTrusted) return Futures.immediateFuture(MediaSession.ConnectionResult.reject())
                // System UI mirrors the notification controller's commands in platform PlaybackState.
                if (own && !session.isMediaNotificationController(controller))
                    return super.onConnectAsync(session, controller)
                val commands = Player.Commands.Builder().addAll(
                    Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_METADATA,
                    Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_AUDIO_ATTRIBUTES).build()
                return Futures.immediateFuture(MediaSession.ConnectionResult.AcceptedResultBuilder()
                    .setAvailablePlayerCommands(commands).build())
            }
        }).setSessionActivity(openApp).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    private fun save() {
        if (!preferences.getBoolean("keepQueue",true)) {
            if (storage.contains("items")) storage.edit().clear().apply()
            return
        }
        val list = JSONArray()
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            queueRow(item)?.let { list.put(it) }
        }
        val profile = if ((0 until player.mediaItemCount).any { player.getMediaItemAt(it).trackId != null }) MusicApi.profile else null
        storage.edit().putString("owner",profile).putString("items", list.toString()).putInt("index", player.currentMediaItemIndex)
            .putLong("position", player.currentPosition.coerceAtLeast(0))
            .putInt("repeat", player.repeatMode).putBoolean("shuffle", player.shuffleModeEnabled).apply()
    }

    private fun restore() {
        if (!preferences.getBoolean("keepQueue",true)) return
        runCatching {
            val owner = storage.getString("owner",null)
            if (owner != null && owner != MusicApi.profile) return
            val list = JSONArray(storage.getString("items", "[]"))
            val originals = Originals(this)
            val items = List(list.length()) { i ->
                originals.route(restoreRow(list.getJSONObject(i),i))
            }
            if (items.isEmpty()) return
            player.setMediaItems(items, storage.getInt("index", 0).coerceIn(items.indices),
                storage.getLong("position", 0))
            player.repeatMode = storage.getInt("repeat", Player.REPEAT_MODE_OFF)
            player.shuffleModeEnabled = storage.getBoolean("shuffle", false)
            val resume = preferences.getBoolean("autoplay",false)
            if (resume || items[player.currentMediaItemIndex].trackId == null) player.prepare()
            if (resume) player.play()
        }.onFailure { storage.edit().clear().apply() }
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        save()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        save()
        preferences.unregisterOnSharedPreferenceChangeListener(options)
        sourcePrefs.unregisterOnSharedPreferenceChangeListener(sourceChange)
        fade.cancel()
        player.removeListener(listener)
        audio.unregisterAudioDeviceCallback(routes)
        connectivity.unregisterNetworkCallback(network)
        events.close()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        Effects.active = null
        AudioState.reset()
        AudioState.timer = 0L
        session.release()
        player.release()
        super.onDestroy()
    }
}
