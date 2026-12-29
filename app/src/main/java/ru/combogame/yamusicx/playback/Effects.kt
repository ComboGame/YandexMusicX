package ru.combogame.yamusicx.playback

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class FxSettings(val enabled: Boolean = false, val levels: List<Int> = List(6) { 0 }) {
    fun packed(): Long = levels.foldIndexed(0L) { i, bits, db ->
        bits or ((db.coerceIn(-12,12).toLong() and 255L) shl (8*i))
    }
    companion object {
        fun read(prefs: SharedPreferences): FxSettings {
            val bits = prefs.getLong("fxBands",0)
            return FxSettings(prefs.getBoolean("fxOn",false),
                List(6) { (bits shr (8*it)).toByte().toInt().coerceIn(-12,12) })
        }
    }
}

internal object WaveLevel {
    fun current(): Float? = Effects.active?.level?.read()
}

internal object Effects {
    var selection by mutableStateOf(FxSettings())
        private set
    @Volatile var controls = 0L
        private set
    @Volatile var epoch = 0
    @Volatile var visible = false
    @Volatile var failed = false
    @Volatile var active: FxProcessor? = null

    fun load(prefs: SharedPreferences) {
        selection = FxSettings.read(prefs)
        controls = if (selection.enabled && !AudioState.clean) selection.packed() else 0
    }

    fun save(prefs: SharedPreferences, next: FxSettings) {
        failed = false
        prefs.edit {
            putBoolean("fxOn",next.enabled)
            putLong("fxBands",next.packed())
        }
        load(prefs)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FxRenderers(context: Context, private val fx: FxProcessor) : DefaultRenderersFactory(context) {
    private val floating = AudioState.floatOutput
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink {
        val builder = DefaultAudioSink.Builder(context)
            .setAudioTrackProvider { config, attributes, session, ctx ->
                DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, session, ctx)
                    .also { fx.outputTrack = java.lang.ref.WeakReference(it) }
            }
        if (!floating) return builder.setAudioProcessors(arrayOf(fx)).build()
        return FloatSink(builder.setEnableFloatOutput(true)
            .setEnableAudioOutputPlaybackParameters(true).build(), fx)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FxProcessor : BaseAudioProcessor() {
    @Volatile var outputTrack: java.lang.ref.WeakReference<android.media.AudioTrack>? = null
    private val state = ByteBuffer.allocateDirect(52*8).order(ByteOrder.nativeOrder())
    private var epoch = -1
    private var previous = 0L
    val level = PcmLevel()
    val spectrum = FloatArray(5)
    @Volatile var measuredAt = 0L
    @Volatile var micros = 0L
    @Volatile var underruns = 0
    @Volatile var rate = 0

    override fun onConfigure(input: AudioFormat): AudioFormat =
        if (input.encoding == C.ENCODING_PCM_16BIT && input.channelCount in 1..2 &&
            input.sampleRate in 8000..192000) input else AudioFormat.NOT_SET

    private fun clearHistory() {
        for (i in 0 until 52) state.putDouble(i*8,0.0)
        epoch = Effects.epoch
        measuredAt = 0L
    }

    override fun onFlush(streamMetadata: androidx.media3.common.audio.AudioProcessor.StreamMetadata) {
        clearHistory()
        level.reset()
        rate = if (isActive) inputAudioFormat.sampleRate else 0
    }

    override fun onReset() {
        level.reset()
        rate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n == 0) return
        val out = replaceOutputBuffer(n)
        out.put(inputBuffer).flip()
        process(out,inputAudioFormat.sampleRate,inputAudioFormat.channelCount,false)
    }

    fun resetFloat() {
        clearHistory()
        level.reset()
        rate = 0
    }

    fun process(out: ByteBuffer, hz: Int, channels: Int, floating: Boolean) {
        if(channels !in 1..2 || hz !in 8000..192000) return
        rate = hz
        val n = out.remaining()
        if (Effects.active === this) level.sample(out, channels, floating=floating)
        val bits = Effects.controls
        if (epoch != Effects.epoch || (bits == 0L && previous != 0L)) clearHistory()
        previous = bits
        val meter = Effects.visible && Effects.active === this
        if (Effects.failed || (bits == 0L && !meter)) return
        val start = System.nanoTime()
        val ok = try {
            AudioBridge.effect(out,state,n,hz,channels,bits,meter,floating)
        } catch (_: LinkageError) { false } catch (_: RuntimeException) { false }
        if (!ok) {
            Effects.failed = true
            clearHistory()
        } else if (meter) {
            for (i in spectrum.indices) spectrum[i] = state.getDouble((47+i)*8).toFloat()
            micros = (System.nanoTime()-start)/1000
            measuredAt = System.nanoTime()
        }
    }
}
