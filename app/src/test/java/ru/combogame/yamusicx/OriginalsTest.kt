package ru.combogame.yamusicx

import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.playback.*

class OriginalsTest {
    private val song = Song("12","Трек","Артист",180_000)
    private val files = OriginalIndex(listOf("12|a","12-456|b").map { OriginalFile.decode(it)!! })

    @Test fun strictTrackAndAlbumMatching() {
        assertEquals(Recording("b",false),files.select(song.copy(album="456"),null,true,false))
        assertEquals(Recording("a",false),files.select(song.copy(album="457"),null,true,false))
        assertNull(files.select(song.copy(id="13",album="456"),null,true,false))
        val albumOnly = OriginalIndex(listOf(OriginalFile.decode("12-456|b")!!))
        assertNull(albumOnly.select(song,null,true,false))
    }

    @Test fun explicitChoiceThenOriginalThenCatalog() {
        assertEquals(Recording("manual",true),files.select(song,"manual",true,false))
        assertEquals(Recording("a",false),files.select(song,"manual",true,false,setOf("manual")))
        assertNull(files.select(song,"manual",true,false,setOf("manual","a")))
    }

    @Test fun disabledAndRoomSuppressBothSources() {
        assertNull(files.select(song,"manual",false,false))
        assertNull(files.select(song,"manual",true,true))
    }

    @Test fun ambiguousNamesTitlesAndUnsafeExtensionsAreIgnored() {
        val indexed = listOf("12.FLAC","12.mp3","13","14-56.wav","0","015.mp3",
            "Title.mp3","15.mp3.txt","16.m3u","17-a.mp3","../18.mp3","19.opus")
            .mapNotNull { originalFile(it,"file/$it",null,null,0) }
        assertEquals(setOf("12","13","14-56","19"),indexed.map { it.key }.toSet())
        assertNull(OriginalIndex(indexed).select(song,null,true,false))
    }

    @Test fun tagsMatchBeforePlaybackAndPreserveVersions() {
        val file = originalFile("original.mp3","content://a/1|2","   ТРЕК ","артист",181_200)!!
        assertEquals(file,OriginalFile.decode(file.encode()))
        val index = OriginalIndex(listOf(file))
        assertEquals(Recording(file.uri,false),index.select(song,null,true,false))
        assertNull(index.select(song.copy(duration=0),null,true,false))
        assertNull(index.select(song.copy(duration=175_000),null,true,false))
        assertNull(index.select(song.copy(title="Трек (Live)"),null,true,false))
        assertNull(index.select(song.copy(artist="Другой"),null,true,false))
        assertNull(index.select(song,null,true,false,setOf(file.uri)))
    }

    @Test fun filenameMatchingNeedsDurationAndOnlyOneCandidate() {
        val name = "Артист — Трек.flac"
        assertNull(originalFile(name,"a",null,null,0))
        assertNull(originalFile("Трек.flac","a","Трек",null,180_000))
        val file = originalFile(name,"a",null,null,180_000)!!
        val other = file.copy(uri="b",duration=174_000)
        val index = OriginalIndex(listOf(file,other))
        assertEquals("a",index.select(song,null,true,false)?.uri)
        assertEquals("b",index.select(song.copy(duration=174_000),null,true,false)?.uri)
        val duplicates = OriginalIndex(listOf(file,other.copy(duration=180_500)))
        assertNull(duplicates.select(song,null,true,false))
        assertNull(duplicates.select(song,null,true,false,setOf("b")))
    }

    @Test fun conflictingTagsRejectAnIdFileAndDoNotReassignItToAnotherId() {
        val file = originalFile("12.wav","a","Трек","Другой",180_000)!!
        val index = OriginalIndex(listOf(file))
        assertNull(index.select(song,null,true,false))
        assertNull(index.select(song.copy(id="23",artist="Другой"),null,true,false))
        assertNull(index.select(song.copy(artist="Другой",duration=150_000),null,true,false))
        assertEquals(Recording("a",false),index.select(song.copy(artist="Другой"),null,true,false))
    }
}
