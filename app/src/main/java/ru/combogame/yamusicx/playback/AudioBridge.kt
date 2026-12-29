package ru.combogame.yamusicx.playback

import java.nio.ByteBuffer

object AudioBridge {
    init { System.loadLibrary("ymx_audio") }
    external fun effect(pcm: ByteBuffer, state: ByteBuffer, length: Int, rate: Int,
                                 channels: Int, settings: Long, meter: Boolean, floating: Boolean = false): Boolean
    external fun version(): Int
    external fun automix(input: DoubleArray, duration: Int, requested: Int): DoubleArray?
    private external fun probe(buffer: ByteBuffer, length: Int): Int

    fun selfTest(): Boolean {
        val data = ByteBuffer.allocateDirect(64)
        return version() == 1 && probe(data, 64) == 0 &&
            (0 until 64).all { data.get(it).toInt() == 0 } &&
            probe(data, 0) == 0 && probe(data, 2) == -1 &&
            probe(data, -1) == -1 && probe(data, 68) == -1 &&
            probe(data.put(0, 37), 4) == 37
    }
}
