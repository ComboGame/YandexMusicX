package ru.combogame.yamusicx

import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.playback.*

class OriginalsTest {
    private val files = mapOf("12" to "a","12-456" to "b")

    @Test fun strictTrackAndAlbumMatching() {
        assertEquals(Recording("b",false),selectRecording("12","456",null,files,true,false))
        assertEquals(Recording("a",false),selectRecording("12","457",null,files,true,false))
        assertNull(selectRecording("13","456",null,files,true,false))
        assertNull(selectRecording("12",null,null,files - "12",true,false))
    }

    @Test fun explicitChoiceThenOriginalThenCatalog() {
        assertEquals(Recording("manual",true),selectRecording("12",null,"manual",files,true,false))
        assertEquals(Recording("a",false),selectRecording("12",null,"manual",files,true,false,setOf("manual")))
        assertNull(selectRecording("12",null,"manual",files,true,false,setOf("manual","a")))
    }

    @Test fun disabledAndRoomSuppressBothSources() {
        assertNull(selectRecording("12",null,"manual",files,false,false))
        assertNull(selectRecording("12",null,"manual",files,true,true))
    }

    @Test fun ambiguousNamesTitlesAndUnsafeExtensionsAreIgnored() {
        val indexed = indexOriginals(sequenceOf("12.FLAC","12.mp3","13","14-56.wav","0","015.mp3",
            "Title.mp3","15.mp3.txt","16.m3u","17-a.mp3","../18.mp3","19.opus").map { it to "file/$it" })
        assertEquals(setOf("13","14-56","19"),indexed.keys)
    }
}
