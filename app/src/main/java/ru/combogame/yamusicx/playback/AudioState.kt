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
                        val offer: StreamOffer?=null, val nominalRate: Boolean=false, val depth: Int?=null)

internal data class OutputInfo(val encoding: String, val depth: Int?, val channels: Int, val hz: Int)

internal fun pcmDepth(encoding: Int) = when(encoding) {
    C.ENCODING_PCM_8BIT -> 8
    C.ENCODING_PCM_16BIT -> 16
    C.ENCODING_PCM_24BIT -> 24
    C.ENCODING_PCM_32BIT,C.ENCODING_PCM_FLOAT -> 32
    else -> null
}

// FLAC metadata starts with fLaC, the block header and STREAMINFO.
internal fun flacDepth(header: ByteArray?): Int? {
    if(header == null || header.size < 22 || String(header,0,4,Charsets.US_ASCII)!="fLaC" ||
        header[4].toInt() and 127 != 0) return null
    return (1 + ((header[20].toInt() and 1) shl 4) + ((header[21].toInt() and 255) shr 4)).takeIf { it>=4 }
}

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
    var floatOutput by mutableStateOf(false)
    internal var output by mutableStateOf<OutputInfo?>(null)
    var device by mutableStateOf("—")
    var route by mutableStateOf("—")
    var waveError by mutableStateOf<String?>(null)
    var retryWave: (() -> Unit)?=null
    var nextWave: ((String) -> Unit)?=null
    var react: ((String,Boolean) -> Unit)?=null
    val quality get()=if(cellular) mobile else wifi
    private val offered = ConcurrentHashMap<String,StreamOffer>()
    // Pin each opened stream (including catalogue misses) across seeks and range retries.
    // Separate playback keys keep preloading and repeated entries out of the active badge.
    private val archiveStreams = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String,String>(32,.75f,true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,String>?) = size > 128
        }
    )

    internal fun recording(item: MediaItem): Recording? {
        item.recording?.let { return it }
        val key = item.localConfiguration?.customCacheKey ?: return null
        if (!item.checkArchive || archiveStreams[key].isNullOrEmpty()) return null
        return Recording("fck:${item.trackId}", manual=false, fckCensor=true)
    }

    fun preferences(prefs:android.content.SharedPreferences) {
        val fallback=if(prefs.getInt("bitrate",320)<=128) QualityMode.SAVE else QualityMode.AUTO
        fun mode(key:String)=QualityMode.entries.firstOrNull { it.name==prefs.getString(key,null) } ?: fallback
        wifi=mode("wifi")
        mobile=mode("mobile")
        downloads=mode("downloads")
        floatOutput=prefs.getBoolean("floatOutput",false)
        clean=prefs.getBoolean("clean",false)
        Effects.load(prefs)
        crossfadeMs=if(clean) 0 else prefs.getInt("fade",0)
        automix = !clean && crossfadeMs > 0 && prefs.getBoolean("automix",false)
    }

    fun reset() {
        offered.clear()
        archiveStreams.clear()
        details=null
        output=null
        device="—"
        route="—"
        error=null
        waveError=null
        retryWave=null
        nextWave=null
        react=null
    }

    fun sources(context: android.content.Context): DefaultMediaSourceFactory {
        val resolver = TrackResolver(archive = { id, realId ->
            FckCensorData.lookup(context.applicationContext,id,realId)
        })
        val factory = ResolvingDataSource.Factory(DefaultDataSource.Factory(context),resolver)
        return DefaultMediaSourceFactory(context).setDataSourceFactory(factory)
    }

    internal class TrackResolver(
        private val archive: (id: String, realId: String?) -> String?,
        private val nativeStream: (String, QualityMode) -> Stream = MusicApi::resolve
    ) : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            if (dataSpec.uri.scheme != "ymx") return dataSpec
            val id = dataSpec.uri.lastPathSegment ?: throw IOException("Нет трека")
            val key = dataSpec.key ?: id
            val eligible = key.startsWith("fck:")
            val pinned = if (eligible) archiveStreams[key] else null
            if (!pinned.isNullOrEmpty()) return dataSpec.withUri(Uri.parse(pinned))

            // As on desktop, only substitute a playable, full native stream. Keep its
            // signed URL local to this request in case the archive probe fails.
            val stream = try {
                nativeStream(id,offered[key]?.mode ?: quality)
            } catch (e: MusicFailure) {
                throw e
            } catch (_: Exception) {
                throw IOException("Поток недоступен")
            }
            if (eligible && pinned == null && stream.codec=="FLAC") archiveStreams.putIfAbsent(key,"")
            if (eligible && pinned == null && stream.codec != "FLAC") {
                val realId = key.substringAfter("fck:").substringBefore(':').ifEmpty { null }
                val url = try { archive(id,realId).orEmpty() } catch (_: IOException) { "" }
                val chosen = archiveStreams.putIfAbsent(key,url) ?: url
                if (chosen.isNotEmpty()) return dataSpec.withUri(Uri.parse(chosen))
            }
            if (offered.size > 64) offered.clear()
            offered[key] = stream.offer
            return dataSpec.withUri(Uri.parse(stream.url))
        }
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
        details = AudioDetails(item.mediaId,recording(item),fmt.sampleMimeType,rate,fmt.sampleRate.takeIf { it > 0 },fmt.channelCount.takeIf { it > 0 },
            offer,nominalRate = average == null && rate != null,
            depth = if(fmt.sampleMimeType == MimeTypes.AUDIO_FLAC) flacDepth(fmt.initializationData.firstOrNull())
                ?: pcmDepth(fmt.pcmEncoding) else pcmDepth(fmt.pcmEncoding))
    }
}
