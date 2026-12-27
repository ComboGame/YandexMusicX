package ru.combogame.yamusicx

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.playback.PcmLevel

class PcmLevelTest {
    @Test fun samplesBothChannelsOnlyOnDemandWithoutConsumingAudio() {
        val meter = PcmLevel()
        val pcm = ByteBuffer.allocateDirect(4098).order(ByteOrder.nativeOrder())
        pcm.putShort(0)
        repeat(1024) { pcm.putShort(0).putShort(Short.MIN_VALUE) }
        pcm.flip().position(2)
        meter.sample(pcm, 2, 1)
        assertNull(meter.read(2))
        meter.sample(pcm, 2, 3)
        assertEquals(.7071f, requireNotNull(meter.read(4)), .0001f)
        assertEquals(2, pcm.position())
        assertEquals(4096, pcm.remaining())
        assertNull(meter.read(500_000_000))
        meter.sample(ByteBuffer.allocate(2), 1, 500_000_001)
        assertEquals(0f, meter.read(500_000_002))
        meter.reset()
        assertNull(meter.read(500_000_003))
        meter.sample(pcm, 2, 1_000_000_000)
        assertNull(meter.read(1_000_000_001))
    }
}
