package ru.combogame.yamusicx.playback

import java.nio.ByteBuffer
import kotlin.math.sqrt

private const val FRESH_NS = 400_000_000L

internal class PcmLevel {
    @Volatile private var requestedAt = 0L
    @Volatile private var measuredAt = 0L
    private var rms = 0f

    fun read(now: Long = System.nanoTime()): Float? {
        requestedAt = now
        val at = measuredAt
        return if (at != 0L && now - at <= FRESH_NS) rms else null
    }

    fun reset() { measuredAt = 0L }

    // Sample at most 64 frames per buffer while the animation is reading.
    fun sample(pcm: ByteBuffer, channels: Int, now: Long = System.nanoTime(), floating: Boolean = false) {
        val request = requestedAt
        if (request == 0L || now - request > FRESH_NS || channels !in 1..2) return
        val width = if(floating) 4 else 2
        val frames = pcm.remaining() / (width * channels)
        if (frames == 0) return
        val count = minOf(frames, 64)
        var energy = 0f
        for (i in 0 until count) {
            val frame = (i.toLong() * (frames - 1) / maxOf(1, count - 1)).toInt()
            val offset = pcm.position() + frame * channels * width
            for (ch in 0 until channels) {
                val value = if(floating) pcm.getFloat(offset + ch * 4) else pcm.getShort(offset + ch * 2).toFloat() / 32768f
                energy += value * value
            }
        }
        rms = sqrt(energy / (count * channels))
        measuredAt = now
    }
}
