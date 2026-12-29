package ru.combogame.yamusicx

import androidx.media3.common.C
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.playback.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FloatPcmTest {
    @Test fun signedPcmAndFloatHaveNoIntermediate16BitQuantization() {
        val scratch=ByteBuffer.allocateDirect(64)
        fun check(encoding:Int, bytes:ByteArray, value:Float) {
            val src=ByteBuffer.wrap(bytes)
            val out=floatPcm(src,encoding,scratch)
            assertSame(scratch,out)
            assertEquals(0,src.position())
            assertEquals(4,out.remaining())
            assertEquals(value,out.float,0f)
        }
        check(C.ENCODING_PCM_8BIT,byteArrayOf(0),-1f)
        check(C.ENCODING_PCM_16BIT,byteArrayOf(0,-128),-1f)
        check(C.ENCODING_PCM_24BIT,byteArrayOf(1,0,0),1f/8388608)
        check(C.ENCODING_PCM_24BIT,byteArrayOf(-1,-1,-1),-1f/8388608)
        check(C.ENCODING_PCM_32BIT,byteArrayOf(1,0,0,0),1f/2147483648f)
        check(C.ENCODING_PCM_FLOAT,ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(.000001f).array(),.000001f)
    }

    @Test fun sourceDepthComesFromStreamInfo() {
        val header="fLaC".toByteArray().copyOf(42)
        header[20]=1
        header[21]=0x70
        assertEquals(24,flacDepth(header))
        assertNull(flacDepth(header.copyOf(10)))
    }
}
