package ru.combogame.yamusicx.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Float mode in Media3 alone keeps PCM16 input at 16 bits and bypasses custom processors.
// Convert before the sink and run the same EQ on float samples, once per decoder buffer.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FloatSink(sink: AudioSink, private val fx: FxProcessor) : ForwardingAudioSink(sink) {
    private var input: Format? = null
    private var output = ByteBuffer.allocateDirect(0)
    private var pending = false

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        input = format.takeIf { it.sampleMimeType == MimeTypes.AUDIO_RAW &&
            it.pcmEncoding in setOf(C.ENCODING_PCM_8BIT,C.ENCODING_PCM_16BIT,
                C.ENCODING_PCM_24BIT,C.ENCODING_PCM_32BIT,C.ENCODING_PCM_FLOAT) }
        clear()
        if (input == null) return super.configure(config)
        val floatFormat = format.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build()
        super.configure(AudioSink.AudioSinkConfig.Builder(floatFormat)
            .setOutputChannelMapping(config.outputChannelMapping)
            .setTimeline(config.timeline).setMediaPeriodId(config.mediaPeriodId).build())
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val format = input ?: return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
        if (!buffer.hasRemaining()) return true
        // DefaultAudioSink may consume only part of the buffer. Keep its identity until drained.
        if (!pending) {
            output = floatPcm(buffer,format.pcmEncoding,output)
            fx.process(output,format.sampleRate,format.channelCount,true)
            pending = true
        }
        if (!super.handleBuffer(output,presentationTimeUs,encodedAccessUnitCount)) return false
        buffer.position(buffer.limit())
        pending = false
        return true
    }

    private fun clear() { pending = false; fx.resetFloat() }
    override fun flush() { super.flush(); clear() }
    override fun reset() { super.reset(); clear(); input = null }
}

internal fun floatPcm(source: ByteBuffer, encoding: Int, reuse: ByteBuffer): ByteBuffer {
    val width = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
    }
    val src = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val size = src.remaining() / width * 4
    val dst = (if (reuse.capacity() >= size) reuse else ByteBuffer.allocateDirect(size))
        .order(ByteOrder.LITTLE_ENDIAN)
    dst.clear()
    while (src.remaining() >= width) {
        val sample = when (encoding) {
            C.ENCODING_PCM_FLOAT -> src.float
            C.ENCODING_PCM_8BIT -> ((src.get().toInt() and 255) - 128) / 128f
            C.ENCODING_PCM_16BIT -> src.short / 32768f
            C.ENCODING_PCM_24BIT -> ((src.short.toInt() and 65535) or (src.get().toInt() shl 16)) / 8388608f
            else -> src.int / 2147483648f
        }
        dst.putFloat(if (sample.isFinite()) sample else 0f)
    }
    dst.flip()
    return dst
}
