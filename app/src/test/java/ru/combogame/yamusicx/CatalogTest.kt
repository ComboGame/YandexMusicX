package ru.combogame.yamusicx

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*

class CatalogTest {
    private val item = """{"id":"71","title":"A","durationMs":62000,"artists":[{"name":"B"},{"name":"C"}],"albums":[{"id":27,"coverUri":"avatars.yandex.net/get-music-content/123/%%"}]}"""

    @Test fun replenishmentSkipsRecentSongsAndDuplicates() {
        val one = Song("1","One","Artist")
        val two = one.copy(id="2")
        val three = one.copy(id="3")
        assertEquals(listOf(two,three), freshSongs(listOf(one,two,three,two),listOf("1")))
    }

    @Test fun releaseIdsAcceptNumbersButNeverPaths() {
        val records=JSONObject("""{"newReleases":[123,"456",null,123,"bad/1",{"id":7}]}""")
        assertEquals(listOf("123","456","7"),releaseIds(records))
    }

    @Test fun chartAndWaveHaveNestedTracks() {
        val songs = songs(JSONArray("""[{"track":$item},null,{"id":false},$item]"""))
        assertEquals(2, songs.size)
        assertEquals("B, C", songs.first().artist)
        assertEquals(62000L, songs.first().duration)
        assertEquals("https://avatars.yandex.net/get-music-content/123/400x400", songs.first().cover)
        assertEquals("27", songs.first().album)
    }
    @Test fun acceptsOnlyServerProvidedFullStreams() {
        fun link(url: String, preview: Boolean = false, direct: Boolean = true, bitrate: Int = 320) =
            JSONObject().put("codec","mp3").put("bitrateInKbps",bitrate).put("preview",preview)
                .put("direct",direct).put("downloadInfoUrl",url)
        val valid = "https://a.strm.yandex.net/audio"
        val options = JSONArray().put(link(valid,preview=true)).put(link(valid,direct=false))
            .put(link("http://a.strm.yandex.net/audio")).put(link("https://strm.yandex.net.example.org/foo"))
            .put(link("https://strm.yandex.net@another.example.org"))
        assertNull(streamChoice(options,320))
        options.put(link(valid,bitrate=128)).put(link(valid+"2"))
        assertEquals(valid,streamChoice(options,128)?.url)
        assertEquals(valid+"2",streamChoice(options,320)?.url)
    }
    @Test fun urlsAndInvalidIdsCannotBeInjectedByCatalog() {
        assertNull(song(JSONObject("""{"id":"1/../2","title":"x"}""")))
        assertNull(song(JSONObject("""{"id":"1","title":"x","coverUri":"example.org/a"}"""))?.cover)
        assertNull(song(JSONObject("""{"id":"123","title":"x","available":false}""")))
    }
}
