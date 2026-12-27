package ru.combogame.yamusicx

import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.ui.screens.dragOffset
import ru.combogame.yamusicx.ui.screens.swipeDirection

class CoverMotionTest {
    @Test fun freeMovementFollowsTheFingerAndEdgesResist() {
        assertEquals(-.38f,dragOffset(-.38f,false,true),.001f)
        assertEquals(1f,dragOffset(2f,true,false),.001f)
        assertTrue(dragOffset(.7f,false,true) in .01f.. .15f)
        assertTrue(dragOffset(-.7f,true,false) in -.15f.. -.01f)
    }

    @Test fun flicksAdvanceOnceAndReversalCancels() {
        assertEquals(0,swipeDirection(.02f,3.8f))
        assertEquals(0,swipeDirection(.13f,.11f))
        assertEquals(0,swipeDirection(-.34f,1.3f))
        assertEquals(1,swipeDirection(-.09f,-2f))
        assertEquals(-1,swipeDirection(.4f,0f))
    }
}
