package ru.combogame.yamusicx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.combogame.yamusicx.playback.fckTrack
import ru.combogame.yamusicx.playback.parseFckCatalog

class FckCensorDataTest {
    private val root = "raw.githubusercontent.com/Hazzz895/FckCensorData/refs/heads/main/tracks/"
    private val split = "raw.githubusercontent.com/fcensor-data/FkCensorData_09/main/tracks/"

    private fun list(storage: String) = """{"sources":[{"tracksStorages":[$storage]}]}"""

    @Test fun lookupUsesRealIdThenTrackIdAndIgnoresInvalidAliases() {
        val index = mapOf("432" to "original", "123" to "reissue")
        assertEquals("original",index.fckTrack("123:77","432"))
        assertEquals("original",index.fckTrack("123","432:99"))
        assertEquals("reissue",index.fckTrack("123:77","789"))
        assertEquals("reissue",index.fckTrack("123","432:untrusted"))
        assertEquals(null,index.fckTrack("123:0",null))
    }

    @Test fun resolvesWindowsByNumericIdAndHandlesObjectIds() {
        val result = parseFckCatalog(list("""
            {"urlTemplate":"${root}%%","trackIds":[85971524,{"id":"1234","durationMs":100310},0,"-1","1:2",null]}
        """))
        assertEquals(mapOf("85971524" to "https://${root}85971524","1234" to "https://${root}1234"),result)
    }

    @Test fun explicitMappingWinsAndMayReferenceADifferentRecording() {
        val entries = parseFckCatalog(list("""
            {"urlTemplate":"https://${root}%%","tracks":{"149360077":149665384,"18":{"url":"https://${root}12"}},
             "trackIds":[149360077]},
            {"urlTemplate":"${root}%%","trackIds":[18]}
        """))
        assertEquals("https://${root}149665384",entries["149360077"])
        assertEquals("https://${root}12",entries["18"])
    }

    @Test fun acceptsOnlyTheCorrectRepositoryForEachList() {
        val json = list("""
            {"urlTemplate":"${split}%%","trackIds":[85971524,600000001000231]},
            {"urlTemplate":"${root}%%","trackIds":[7]},
            {"urlTemplate":"${split.replace("/main/", "/refs/heads/main/")}%%","trackIds":[{"id":42}]}
        """)
        val secondary = parseFckCatalog(json,secondary = true)
        assertEquals(setOf("85971524","25427167","42"),secondary.keys)
        assertEquals("https://${split}600000001000231",secondary["25427167"])
        assertEquals(setOf("7"),parseFckCatalog(json).keys)
    }

    @Test fun malformedEntriesCannotInjectUrlsOrCredentials() {
        val json = list("""
            {"urlTemplate":"https://user@${root}%%","trackIds":[88]},
            {"urlTemplate":"${root}90","trackIds":[91]},
            {"urlTemplate":"${root}%%","tracks":{
             "1":"http://${root}21","2":"https://example.org/file","3":"https://${root}21?token=1",
             "4":"${root}../21","5":"${root}21.mp3","6":"${root}21#x","7":"file:///tmp/1",
             "8":"${root}01","9":"${root}%2f33","x":"${root}4","10":false
            }}
        """)
        assertTrue(parseFckCatalog(json).isEmpty())
    }
}
