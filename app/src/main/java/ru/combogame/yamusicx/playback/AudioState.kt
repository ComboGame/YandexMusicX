package ru.combogame.yamusicx.playback

import android.net.Uri
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import ru.combogame.yamusicx.data.yandex.*
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

internal data class AudioDetails(val entry: String, val recording: Recording?,
                        val type: String?, val kbps: Int?, val sampleRate: Int?, val channels: Int?,
                        val offer: StreamOffer?=null, val nominalRate: Boolean=false)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object AudioState {
    var error by mutableStateOf<String?>(null)
    internal var details by mutableStateOf<AudioDetails?>(null)
    var timer by mutableLongStateOf(0L)
    var mixing by mutableStateOf(false)
    var automix by mutableStateOf(false)
    var beatMatched by mutableStateOf(false)
    var crossfadeMs by mutableIntStateOf(0)
    var wifi by mutableStateOf(QualityMode.AUTO)
    var mobile by mutableStateOf(QualityMode.AUTO)
    var downloads by mutableStateOf(QualityMode.AUTO)
    var cellular by mutableStateOf(false)
    var clean by mutableStateOf(false)
    var pcm by mutableStateOf("—")
    var route by mutableStateOf("—")
    var waveError by mutableStateOf<String?>(null)
    var retryWave: (() -> Unit)?=null
    var react: ((String,Boolean) -> Unit)?=null
    val quality get()=if(cellular) mobile else wifi
    private val offered = ConcurrentHashMap<String,StreamOffer>()

    fun preferences(prefs:android.content.SharedPreferences) {
        val fallback=if(prefs.getInt("bitrate",320)<=128) QualityMode.SAVE else QualityMode.AUTO
        fun mode(key:String)=QualityMode.entries.firstOrNull { it.name==prefs.getString(key,null) } ?: fallback
        wifi=mode("wifi")
        mobile=mode("mobile")
        downloads=mode("downloads")
        clean=prefs.getBoolean("clean",false)
        Effects.load(prefs)
        crossfadeMs=if(clean) 0 else prefs.getInt("fade",0)
        automix = !clean && crossfadeMs > 0 && prefs.getBoolean("automix",false)
    }

    fun reset() {
        offered.clear()
        details=null
        pcm="—"
        route="—"
        error=null
        waveError=null
        retryWave=null
        react=null
    }

    fun sources(context: android.content.Context): DefaultMediaSourceFactory {
        val factory = ResolvingDataSource.Factory(DefaultDataSource.Factory(context),
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    if (dataSpec.uri.scheme != "ymx") return dataSpec
                    val id = dataSpec.uri.lastPathSegment ?: throw IOException("Нет трека")
                    try {
                        val key=dataSpec.key ?: id
                        val mode=offered[key]?.mode ?: quality
                        val stream = MusicApi.resolve(id,mode)
                        if (offered.size > 64) offered.clear()
                        offered[key] = stream.offer
                        return dataSpec.withUri(Uri.parse(stream.url))
                    } catch (e: MusicFailure) {
                        throw e
                    } catch (_: Exception) {
                        throw IOException("Поток недоступен")
                    }
                }
            })
        return DefaultMediaSourceFactory(context).setDataSourceFactory(factory)
    }

    fun update(player: ExoPlayer) {
        if (player.playerError != null || player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED) {
            details = null
            return
        }
        if (player.playbackState != Player.STATE_READY) return
        val fmt = player.audioFormat ?: return
        val item=player.currentMediaItem ?: return
        val source = item.localConfiguration ?: return
        val offer = if (source.uri.scheme == "ymx") (source.customCacheKey ?: item.trackId)?.let { offered[it] } else null
        // Format.bitrate can be the peak of a VBR track. Don't present it as its average.
        val average = (fmt.averageBitrate / 1000).takeIf { it > 0 }
        val rate = average ?: offer?.bitrate?.takeIf { it > 0 }
        details = AudioDetails(item.mediaId,item.recording,fmt.sampleMimeType,rate,fmt.sampleRate.takeIf { it > 0 },fmt.channelCount.takeIf { it > 0 },
            offer,nominalRate = average == null && rate != null)
    }
}
