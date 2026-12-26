package ru.combogame.yamusicx.playback

import android.os.Handler
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.min
import kotlinx.coroutines.*

internal fun allowOverlap(album: String?, nextAlbum: String?, inRoom: Boolean): Boolean =
    !inRoom && (album.isNullOrBlank() || album != nextAlbum)

internal fun fadeLength(ms: Int, first: Long, next: Long): Int =
    if (ms in 1000..12000 && first>ms+500L && next>ms+500L) ms else 0

internal fun fadeMix(progress: Float): Pair<Float,Float> {
    val p=progress.coerceIn(0f,1f)
    val rising=p*p*(3f-2f*p)
    return 1f-rising to rising
}

// Operates on the session looper. The first player owns audio focus until hand-off.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class Crossfade(
    private val handler: Handler,
    private val primary: ()->ExoPlayer,
    private val create: ()->ExoPlayer,
    private val promote: (ExoPlayer)->Unit,
    private val scope: CoroutineScope? = null,
    private val analyzer: Automix? = null
) : Runnable {
    private var analysis: Job? = null
    private var plan: MixPlan? = null
    private var attempted = false
    private var generation = 0L
    private var beatDeadline = 0L

    private fun analyze(player: ExoPlayer, item: MediaItem, ms: Int) {
        attempted = true
        val engine = analyzer ?: return
        val first = player.currentMediaItem ?: return
        val a = first.localConfiguration?.uri ?: return
        val b = item.localConfiguration?.uri ?: return
        if (a.scheme == "ymx" || b.scheme == "ymx") return
        val duration = player.duration
        val token = generation
        analysis = scope?.launch {
            val result = withTimeoutOrNull(4000) { engine.plan(a,b,duration,ms) } ?: return@launch
            if (generation == token && primary() === player && player.isPlaying &&
                player.duration == duration && player.currentMediaItem == first && candidate(player) == item &&
                AudioState.automix && AudioState.crossfadeMs == ms && overlap == 0L &&
                player.currentPosition < duration - ms - 250) plan = result
        }
    }
    private var prepared: ExoPlayer?=null
    private var target: String?=null
    private val regularPreload = ExoPlayer.PreloadConfiguration(3_000_000L)
    private var original=1f
    private var overlap=0L
    private var lead=0

    private fun candidate(player: ExoPlayer): MediaItem? {
        val i = player.nextMediaItemIndex
        if (AudioState.crossfadeMs !in 1000..12000 || i == C.INDEX_UNSET ||
            i == player.currentMediaItemIndex || player.shuffleModeEnabled ||
            player.repeatMode == Player.REPEAT_MODE_ONE || player.isPlayingAd ||
            player.duration <= AudioState.crossfadeMs + 500L) return null
        val a = player.currentMediaItem?.mediaMetadata?.extras
        val item = player.getMediaItemAt(i)
        val b = item.mediaMetadata.extras
        return item.takeIf { allowOverlap(a?.getString("album"), b?.getString("album"),
            a?.getBoolean("inRoom") == true || b?.getBoolean("inRoom") == true) }
    }

    fun changed() {
        cancel()
        val player = primary()
        val overlapAllowed = candidate(player) != null
        // Either Media3 preloads the album, or the second player prepares the transition.
        player.preloadConfiguration = if (overlapAllowed) ExoPlayer.PreloadConfiguration.DEFAULT else regularPreload
        if (player.isPlaying && overlapAllowed) handler.post(this)
    }

    fun outputChanged() {
        if (overlap > 0) skip() else changed()
    }

    private fun skip() {
        cancel()
        primary().preloadConfiguration = regularPreload
    }

    fun cancel() {
        generation++
        beatDeadline = 0L
        analysis?.cancel()
        analysis = null
        attempted = false
        plan = null
        AudioState.beatMatched = false
        handler.removeCallbacks(this)
        val next=prepared
        prepared=null
        if(next!=null) {
            next.pause()
            next.release()
            primary().volume=original
        }
        overlap=0L
        target=null
        AudioState.mixing=false
    }

    override fun run() {
        val player=primary()
        val ms=AudioState.crossfadeMs
        if (!player.isPlaying) return cancel()
        val item = candidate(player) ?: return skip()
        val i=player.nextMediaItemIndex
        if(prepared!=null && (target!=item.mediaId || lead!=ms)) return changed()
        val left=player.duration-player.currentPosition
        if (AudioState.automix && !attempted && left in (ms+500L)..(ms+18000L)) analyze(player,item,ms)
        if(left>ms+4500) {
            if(prepared!=null) cancel()
            handler.postDelayed(this,min(1000L,(left-ms-4500)/2+20))
            return
        }
        try {
            val next=prepared ?: run {
                if(left<ms/2) return skip()
                original=player.volume
                target=item.mediaId
                lead=ms
                create().also {
                    prepared=it
                    it.volume=0f
                    it.playbackParameters=player.playbackParameters
                    it.repeatMode=player.repeatMode
                    // Keep the following track out of the temporary decoder's buffer.
                    it.setMediaItem(item)
                    it.prepare()
                }
            }
            if(next.playerError!=null || next.playbackState==Player.STATE_ENDED || left<=0) return skip()
            if(next.playbackState==Player.STATE_READY) {
                if(fadeLength(ms,player.duration,next.duration)==0) return skip()
                // A delayed looper tick can miss the first beat. Try the next one without cutting the intro.
                if (overlap == 0L) {
                    val now = android.os.SystemClock.uptimeMillis()
                    val speed = player.playbackParameters.speed
                    // AudioTrack can publish its position in large steps. Arm a monotonic timer
                    // shortly before the beat. Discontinuities invalidate it through cancel().
                    while (plan != null) {
                        val until = left - plan!!.length
                        if (until > 250 && beatDeadline == 0L) break
                        if (beatDeadline == 0L) beatDeadline = now + (until / speed).toLong()
                        if (now < beatDeadline) {
                            handler.postAtTime(this,beatDeadline)
                            return
                        }
                        if (now - beatDeadline <= 30) break
                        plan = plan?.nextBeat()
                        beatDeadline = 0L
                    }
                }
                val mix = plan
                if(overlap > 0L || (mix != null && beatDeadline != 0L) || (mix == null && left <= ms)) {
                    if(overlap==0L) {
                        if(left<ms/2 && mix == null) return skip()
                        analysis?.cancel()
                        overlap=left
                        if (mix != null) {
                            val base = player.playbackParameters
                            next.playbackParameters = base.withSpeed(base.speed * mix.speed)
                            AudioState.beatMatched = true
                        }
                        next.play()
                        AudioState.mixing=true
                    }
                    val (outVolume,inVolume)=fadeMix(1f-left.toFloat()/overlap)
                    player.volume=outVolume*original
                    next.volume=inVolume*original
                    if (mix != null) {
                        // Ease back before promotion so session controls always see the user's speed.
                        val remaining = ((left-90f)/min(800f,overlap/2f)).coerceIn(0f,1f)
                        val base = player.playbackParameters
                        val speed = base.speed * (1f + (mix.speed-1f)*fadeMix(remaining).second)
                        if (next.playbackParameters.speed != speed) next.playbackParameters = base.withSpeed(speed)
                    }
                    if(left<=min(90L,overlap/8)) {
                        if(!next.isPlaying || next.currentMediaItem?.mediaId!=target) return skip()
                        // Insert around the playing item without seeking or restarting it.
                        val queue = List(player.mediaItemCount, player::getMediaItemAt)
                        if (i > 0) next.addMediaItems(0, queue.subList(0, i))
                        if (i < queue.lastIndex) next.addMediaItems(queue.subList(i+1, queue.size))
                        prepared=null
                        AudioState.mixing=false
                        overlap=0L
                        next.playbackParameters = player.playbackParameters
                        next.volume=original
                        promote(next)
                        changed()
                        return
                    }
                }
            } else if(overlap>0 || left<ms/2) return skip()
        } catch (_: RuntimeException) { return skip() }
        handler.postDelayed(this,when {
            overlap>0 -> 20L
            plan != null && left < ms+650L -> 20L
            left<ms+200L -> 32L
            else -> 180L
        })
    }
}
