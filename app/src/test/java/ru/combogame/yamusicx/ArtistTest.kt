package ru.combogame.yamusicx

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*

class ArtistTest {
    @Test fun wavePrefersTrackCutoutThenArtistAndRejectsOtherHosts() {
        val main = JSONObject("""{"id":7,"title":"Song","cutoutCover":{"uri":"avatars.yandex.net/song/%%"},
            "artists":[{"id":8,"name":"Artist","cutoutCover":{"uri":"avatars.yandex.net/artist/%%"}}]}""")
        assertEquals("https://avatars.yandex.net/song/orig",song(main)?.cutoutCover)
        main.getJSONObject("cutoutCover").put("uri","other.example/image")
        assertEquals("https://avatars.yandex.net/artist/orig",song(JSONObject().put("track",main))?.cutoutCover)
        main.remove("artists")
        assertNull(song(main)?.cutoutCover)
    }

    @Test fun creditsKeepCommasAndDeduplicateById() {
        val track = song(JSONObject("""{"id":7,"title":"Test","artists":[
            {"id":5,"name":"Two, Together"},{"id":"6","name":"Second"},
            {"id":5,"name":"Two, Together"},{"id":"7/path","name":"Invalid"}
        ]}"""))!!
        assertEquals(listOf("5","6"),track.credits.map { it.id })
        assertEquals(listOf("Two, Together","Second"),track.credits.map { it.name })
    }

    @Test fun artistBriefKeepsReportedLikesAndValidRelatedContent() {
        val data = JSONObject("""{
            "artist":{"id":8,"name":"One","likesCount":3100000000,"cover":{"uri":"avatars.yandex.net/test/%%"}},
            "albums":[{"id":5,"title":"A"}],"lastReleases":[{"id":5,"title":"A"}],
            "alsoAlbums":[{"id":7,"title":"B"}],"popularTracks":[{"title":"Test","id":9}],
            "similarArtists":[{"id":8,"name":"One"},{"id":3,"name":"Two"}]
        }""")
        val profile = artistProfile("8",data)!!
        assertEquals(3100000000L,profile.likes)
        assertEquals("https://avatars.yandex.net/test/400x400",profile.artist.cover)
        assertEquals(listOf("5","7"),profile.albums.map { it.id })
        assertEquals("3",profile.similar.single().id)
        assertEquals("9",profile.popular.single().id)
        assertNull(artistProfile("9",data))
    }

    @Test fun absentLikesAreNeverEstimated() {
        val data = JSONObject("""{"artist":{"id":8,"name":"One","counts":{"tracks":33},"ratings":{"month":99}}}""")
        assertNull(artistProfile("8",data)!!.likes)
        data.getJSONObject("artist").put("likesCount",-1)
        assertNull(artistProfile("8",data)!!.likes)
        data.getJSONObject("artist").put("likesCount",0)
        assertEquals(0L,artistProfile("8",data)!!.likes)
    }

    @Test fun unknownLikesResponseDoesNotEnableFollowActions() {
        assertEquals(setOf("4","5"),followedArtistIds(JSONArray("""[{"id":"4"},{"artist":{"id":5}}]""")))
        assertEquals(emptySet<String>(),followedArtistIds(JSONArray()))
        assertNull(followedArtistIds(JSONArray("""[{"id":"invalid"}]""")))
    }
}
