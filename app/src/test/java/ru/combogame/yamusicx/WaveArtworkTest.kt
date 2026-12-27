package ru.combogame.yamusicx

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.combogame.yamusicx.data.yandex.Section
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.ui.screens.Portrait
import ru.combogame.yamusicx.ui.screens.WavePortraits
import java.io.IOException

class WaveArtworkTest {
    @get:Rule val folder = TemporaryFolder()
    private val photo = "https://avatars.yandex.net/photo/400x400"
    private val cutout = "https://avatars.yandex.net/portrait/orig"
    private val song = Song("41","Трек","Артист",artistId="2",
        credits=listOf(Section("artist","2","Артист","",photo)))

    @Test fun oldQueueResolvesOnceAndNeverDecodesTheTemporaryPhoto() = runBlocking {
        val requests = mutableListOf<String>()
        val decoded = mutableListOf<String>()
        fun source(profile: String) = WavePortraits(folder.root,profile,track = {
            requests += it
            song.copy(id=it,cutoutCover=cutout)
        },artist = { fail("Unexpected artist request"); null })
        repeat(2) {
            assertEquals(Portrait(cutout,true),source("a").load(song) { decoded += it; it })
        }
        assertEquals(listOf("41"),requests)
        assertEquals(listOf(cutout,cutout),decoded)
        source("b").load(song) { it }
        source("a").load(song.copy(id="42")) { it }
        assertEquals(listOf("41","41","42"),requests)
    }

    @Test fun queuedCutoutAndGuestFixtureNeedNoAccountRequests() = runBlocking {
        fun source(profile: String?) = WavePortraits(folder.root,profile,
            track = { fail("Unexpected track request"); null },
            artist = { fail("Unexpected artist request"); null })
        assertEquals(Portrait(cutout,true),source("a").load(song.copy(cutoutCover=cutout)) { it })
        assertEquals(Portrait(photo,false),source(null).load(song) { it })
    }

    @Test fun aTransientFailureDoesNotPinTheFallback() = runBlocking {
        var online = false
        val source = WavePortraits(folder.root,"a",track = {
            if (!online) throw IOException()
            song.copy(cutoutCover=cutout)
        },artist = { null })
        assertEquals(Portrait(photo,false),source.load(song) { it })
        online = true
        assertEquals(Portrait(cutout,true),source.load(song) { it })
    }

    @Test fun badLinksTryArtistOnlyOnceThenAllowAlbumOnly() = runBlocking {
        val source = WavePortraits(folder.root,"a",track = { song.copy(cutoutCover=cutout) },
            artist = { "alternate" })
        val attempts = mutableListOf<String>()
        assertEquals(Portrait("alternate",false),source.load(song) {
            attempts += it
            if (it == cutout) throw IOException()
            it.takeIf { url -> url=="alternate" }
        })
        assertEquals(listOf(cutout,photo,"alternate"),attempts)
        assertNull(source.load<String>(song) { null })
    }

    @Test(expected = CancellationException::class)
    fun cancellationStopsBeforeTheFallback() = runBlocking {
        val source = WavePortraits(folder.root,"a",track = { throw CancellationException() },
            artist = { fail("Unexpected artist request"); null })
        source.load<String>(song) { fail("Unexpected image request"); null }
        Unit
    }
}
