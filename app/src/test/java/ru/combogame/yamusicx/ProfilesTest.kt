package ru.combogame.yamusicx

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*

class ProfilesTest {
    private fun offer(codec:String,rate:Int) = JSONObject().put("codec",codec).put("bitrateInKbps",rate)
        .put("preview",false).put("direct",true).put("downloadInfoUrl","https://a.strm.yandex.net/audio")

    @Test fun nestedDirectFlacAndProtectedOffers() {
        val audio=offer("flac-mp4",0).put("trackId",42).put("url","https://a.strm.yandex.net/song")
        audio.remove("downloadInfoUrl")
        val response=JSONObject().put("downloadInfo",audio)
        assertEquals("FLAC",streamChoice(streamEntries(response,"42"),QualityMode.AUTO)?.codec)
        assertNull(streamChoice(streamEntries(response,"43"),QualityMode.AUTO))
        audio.put("transport","encraw")
        assertNull(streamChoice(streamEntries(response,"42"),QualityMode.AUTO))
        audio.put("transport","raw").put("preview",true)
        assertNull(streamChoice(streamEntries(response,"42"),QualityMode.AUTO))
    }

    @Test fun codecAndFallback() {
        val options=JSONArray().put(offer("aac",128)).put(offer("mp3",320))
        assertEquals("MP3",streamChoice(options,QualityMode.AUTO)?.codec)
        assertEquals("AAC",streamChoice(options,QualityMode.AAC)?.codec)
        assertNotNull(streamChoice(options,QualityMode.FLAC)?.offer?.reason)
        options.put(offer("flac",0))
        assertEquals("FLAC",streamChoice(options,QualityMode.AUTO)?.codec)
        assertEquals("AAC",streamChoice(options,QualityMode.SAVE)?.codec)
        assertEquals("MP3",streamChoice(options,QualityMode.MP3)?.codec)
    }

    @Test fun unknownBitrateIsNotASavingsClaim() {
        val list=JSONArray().put(offer("FLAC",900).put("encrypted",true))
        assertNull(streamChoice(list,QualityMode.FLAC))
        list.put(offer("mp3",0))
        assertNotNull(streamChoice(list,QualityMode.SAVE)?.offer?.reason)
    }

    @Test fun onlyPlayableVariantsAreListedAndMp3FallbackIsExplained() {
        val options = JSONArray().put(offer("mp3",192)).put(offer("MP3",320)).put(offer("mp3",192))
        for (mode in listOf(QualityMode.AUTO, QualityMode.FLAC)) {
            val stream = requireNotNull(streamChoice(options,mode))
            assertEquals("MP3",stream.codec)
            assertEquals(320,stream.offer.bitrate)
            assertEquals(mapOf("MP3" to listOf(320,192)),stream.offer.available)
            assertTrue(stream.offer.reason.orEmpty().contains("Среди доступных потоков нет FLAC"))
        }
        options.put(offer("FLAC",900).put("drm",true))
            .put(offer("FLAC",800).put("direct",false))
            .put(offer("AAC",256).put("preview",true))
        val restricted = requireNotNull(streamChoice(options,QualityMode.AUTO))
        assertEquals(mapOf("MP3" to listOf(320,192)),restricted.offer.available)
        assertTrue(restricted.offer.reason.orEmpty().contains("нет доступного прямого потока"))
    }

    @Test fun flacWithoutBitrateBeatsMp3AndRemainsSelectable() {
        val flac = offer("flac",0).apply { remove("bitrateInKbps") }
        val options = JSONArray().put(flac).put(offer("mp3",320))
        for (mode in listOf(QualityMode.AUTO, QualityMode.FLAC)) {
            val stream = requireNotNull(streamChoice(options,mode))
            assertEquals("FLAC",stream.codec)
            assertNull(stream.offer.reason)
            assertEquals(emptyList<Int>(),stream.offer.available["FLAC"])
        }
        val mp3 = requireNotNull(streamChoice(options,QualityMode.MP3))
        assertEquals("MP3",mp3.codec)
        assertTrue("FLAC" in mp3.offer.available)
        assertNull(mp3.offer.reason)
    }

    @Test fun tenSkipsAndOneCompletion() {
        val calls=mutableListOf<WaveEvent>()
        val wave=WaveSession(calls::add)
        for(i in 0..10) {
            fun tick(playing:Boolean,offset:Long) = wave.playing("$i","user:onyourwave","batch","$i",playing,offset)
            tick(true,0)
            tick(true,250)
            tick(false,500)
            tick(true,3500)
            wave.reaction("$i",i!=1,3600)
            wave.reaction("$i",i!=1,3700)
            wave.finish(i==10,4000)
            wave.finish(false,5000)
        }
        assertEquals(mapOf("trackStarted" to 11,"skip" to 10,"trackFinished" to 1,"like" to 10,"dislike" to 1),
            calls.groupingBy { it.type }.eachCount())
        assertEquals(1.0,calls.last().json().getDouble("totalPlayedSeconds"),0.001)
    }

    @Test fun onlyBatchBackedTracksReport() {
        val wave=WaveSession { fail("Unexpected event") }
        wave.playing("id","track:123",null,"123",true,1)
        wave.finish(true,100)
    }

    @Test fun pausedRecommendationAllowsOneReactionWithoutInventingPlayback() {
        val calls = mutableListOf<WaveEvent>()
        val wave = WaveSession(calls::add)
        wave.playing("id","user:onyourwave","batch","23",false,0)
        wave.reaction("other",false,5)
        wave.reaction("id",false,20)
        wave.reaction("id",false,25)
        wave.finish(false,30)
        assertEquals("dislike",calls.single().type)
        assertEquals(0.0,calls.single().seconds,0.0)
    }

    @Test fun overlappingPagesWithThousandsOfTracks() {
        val tracks=List(5000) { Song("$it","Трек $it","Тест") }
        val page=freshSongs(tracks.takeLast(105)+tracks.last(),tracks.take(4900).map { it.id })
        assertEquals(tracks.takeLast(100),page)
    }
}
