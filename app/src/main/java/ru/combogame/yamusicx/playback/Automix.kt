package ru.combogame.yamusicx.playback

import android.content.Context
import android.media.*
import android.net.Uri
import android.system.Os
import android.util.LruCache
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*
import kotlin.math.*

internal data class MixPlan(val start: Long, val intro: Long, val length: Long, val speed: Float, val period: Long) {
    fun nextBeat(): MixPlan? = if (length-period >= 750)
        copy(start=start+period, length=length-period) else null
}

internal fun validateMix(values: DoubleArray?, duration: Long, requested: Int): MixPlan? {
    if (values == null || values.size != 5 || values.any { !it.isFinite() }) return null
    val (start, intro, length, speed, period) = values
    if (period !in 330.0..860.0 || start < 0 || intro != 0.0 || length !in 750.0..requested.toDouble() ||
        abs(start + length - duration) > 1 || speed !in 0.94..1.06) return null
    return MixPlan(start.roundToLong(), 0, length.roundToLong(), speed.toFloat(), period.roundToLong())
}

// Local, seekable recordings only. A cache entry contains four numbers, never PCM.
internal class Automix(private val context: Context) {
    private data class Key(val uri: Uri, val size: Long, val modified: Long, val nanos: Long,
                           val inode: Long, val start: Long, val algorithm: Int = 1)
    private val cache = LruCache<Key, DoubleArray>(96)
    private val worker = Dispatchers.IO.limitedParallelism(1)

    suspend fun plan(a: Uri, b: Uri, duration: Long, ms: Int): MixPlan? = withContext(worker) {
        if (duration !in 5000L..Int.MAX_VALUE.toLong()) return@withContext null
        val start = (duration - 16000).coerceAtLeast(0)
        try {
            val end = analyze(a, start) ?: return@withContext null
            val intro = analyze(b, 0) ?: return@withContext null
            validateMix(AudioBridge.automix(end + intro + start.toDouble(), duration.toInt(), ms), duration, ms)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    private suspend fun analyze(uri: Uri, start: Long): DoubleArray? {
        currentCoroutineContext().ensureActive()
        if (uri.scheme != "content" && uri.scheme != "file") return null
        val afd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return null
        afd.use {
            val info = Os.fstat(it.fileDescriptor)
            val key = Key(uri, info.st_size, info.st_mtim.tv_sec, info.st_mtim.tv_nsec, info.st_ino, start)
            if (info.st_size <= 0) return null
            cache.get(key)?.let { beat -> return beat }
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(it)
                val track = (0 until extractor.trackCount).firstOrNull { i ->
                    extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: return null
                extractor.selectTrack(track)
                if (start > 0) extractor.seekTo(start*1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val power = decode(extractor, extractor.getTrackFormat(track), start*1000)
                val beat = AudioBridge.automix(power, 0, 0) ?: return null
                cache.put(key, beat)
                return beat
            } finally { extractor.release() }
        }
    }

    private suspend fun decode(input: MediaExtractor, format: MediaFormat, startUs: Long): DoubleArray {
        val window = EnergyWindow(startUs)
        val type = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        val raw = type == MediaFormat.MIMETYPE_AUDIO_RAW
        val scratch = if (raw) ByteBuffer.allocateDirect(256*1024) else null
        val codec = if (raw) null else MediaCodec.createDecoderByType(type)
        try {
            codec?.configure(format, null, null, 0)
            codec?.start()
            val info = MediaCodec.BufferInfo()
            var eos = false
            while (!window.full) {
                currentCoroutineContext().ensureActive()
                val slot = if (eos) -1 else codec?.dequeueInputBuffer(5000) ?: 0
                if (slot >= 0) {
                    val buffer = requireNotNull(scratch ?: codec?.getInputBuffer(slot))
                    buffer.clear()
                    val time = input.sampleTime
                    val count = input.readSampleData(buffer, 0)
                    if (count < 0 || time >= startUs + 16_000_000) {
                        if (codec == null) break
                        codec.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eos = true
                    } else {
                        require(input.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                        if (codec == null) {
                            buffer.position(0).limit(count)
                            window.add(buffer, format, time)
                        } else codec.queueInputBuffer(slot,0,count,time,0)
                        input.advance()
                    }
                }
                if (codec != null) {
                    val out = codec.dequeueOutputBuffer(info, 2000)
                    if (out >= 0) {
                        if (info.size > 0) window.add(requireNotNull(codec.getOutputBuffer(out)),
                            codec.outputFormat, info.presentationTimeUs)
                        codec.releaseOutputBuffer(out, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
            return window.finish()
        } finally { codec?.release() }
    }
}

private class EnergyWindow(private val startUs: Long) {
    private val energy = DoubleArray(3200)
    private val count = IntArray(3200)
    private var used = 0
    val full get() = used == energy.size

    fun add(buffer: ByteBuffer, format: MediaFormat, time: Long) {
        require(!format.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
            format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        require(rate in 8000..192000 && channels in 1..2)
        val samples = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var frame = 0L
        while (samples.remaining() >= channels) {
            val us = time - startUs + frame++ * 1_000_000 / rate
            val bin = (us / 5000).toInt()
            if (bin >= energy.size) break
            repeat(channels) {
                val v = samples.get() / 32768.0
                if (us >= 0) { energy[bin] += v*v; count[bin]++ }
            }
            used = max(used, bin+1)
        }
    }

    fun finish() = DoubleArray(used) { energy[it] / max(1,count[it]) }
}
