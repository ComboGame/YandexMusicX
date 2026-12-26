package ru.combogame.yamusicx

import org.junit.Test
import org.junit.Assert.*
import ru.combogame.yamusicx.playback.*

class FadeTest {
    @Test fun validatesNativeTimingAndTempo() {
        fun valid(vararg p: Double) = validateMix(p + 500.0, 10000, 3000)
        assertNotNull(valid(7200.0,0.0,2800.0,1.04))
        assertNull(valid(7200.0,0.0,2800.0,1.07))
        assertNull(valid(7200.0,1.0,2800.0,1.0))
        assertNull(valid(7200.0,0.0,2900.0,1.0))
        assertNull(valid(Double.NaN,0.0,2800.0,1.0))
        assertNull(valid(6000.0,0.0,4000.0,1.0))
        assertNull(valid(7200.0))
    }

    @Test fun neverOverlapsShortTracks() {
        for(ms in listOf(1000,3000,5000,12000)) {
            assertEquals(ms,fadeLength(ms,180000,120000))
            assertEquals(0,fadeLength(ms,ms.toLong()-1,180000))
            assertEquals(0,fadeLength(ms,180000,ms.toLong()-1))
        }
        assertEquals(0,fadeLength(0,180000,180000))
    }

    @Test fun albumAndRoomBoundaries() {
        assertFalse(allowOverlap("42","42",false))
        assertTrue(allowOverlap("42","43",false))
        assertTrue(allowOverlap(null,null,false))
        assertTrue(allowOverlap("","",false))
        assertFalse(allowOverlap(null,null,true))
        assertFalse(allowOverlap("42","43",true))
    }

    @Test fun gainsNeverSumAboveUnityAndAreContinuous() {
        val points=(0..100).map { fadeMix(it/100f) }
        assertEquals(1f,points.first().first,0f)
        assertEquals(1f,points.last().second,0f)
        assertEquals(.5f,points[50].second,.001f)
        assertTrue(points.all { (a,b) -> a>=0 && b>=0 && a+b<=1.00001f })
        assertTrue(points.zipWithNext().all { (a,b) -> a.first>=b.first && a.first-b.first<.016f })
    }
}
