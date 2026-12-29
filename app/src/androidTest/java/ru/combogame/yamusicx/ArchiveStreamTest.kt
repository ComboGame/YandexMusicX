package ru.combogame.yamusicx

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.AssetDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.data.yandex.Stream
import ru.combogame.yamusicx.data.yandex.StreamOffer
import ru.combogame.yamusicx.playback.*
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(UnstableApi::class)
class ArchiveStreamTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun availableArchivePlaysFlacAndRetainsTheOriginalId() = checkStream(available = true)
    @Test fun failedArchiveProbePlaysNativeMp3WithoutArchiveBadge() = checkStream(available = false)

    private fun checkStream(available: Boolean) {
        val original = remoteItem(Song("123", "Track", "Artist", realId = "432"), "Search")
        val item = original.buildUpon().setCustomCacheKey(original.playbackKey(true)).build()
        val checks = CopyOnWriteArrayList<Pair<String, String?>>()
        val nativeIds = CopyOnWriteArrayList<String>()
        val resolver = AudioState.TrackResolver(
            archive = { id, realId ->
                checks.add(id to realId)
                if (!available) throw IOException("Archive unavailable")
                "asset:///quiet.flac"
            },
            nativeStream = { id, mode ->
                nativeIds.add(id)
                Stream("asset:///quiet.mp3", "MP3", StreamOffer(mode, 128, emptyMap(), null))
            }
        )
        // Only test assets can be opened, even if a resolver accidentally returns a network URL.
        val assets = DataSource.Factory { AssetDataSource(instrumentation.context) }
        val sources = ResolvingDataSource.Factory(assets, resolver)
        assertNull(AudioState.recording(item))
        repeat(2) {
            play(item, sources, if (available) "audio/flac" else "audio/mpeg")
            assertEquals(if (available) "FckCensorData" else null, AudioState.recording(item)?.sourceName)
        }
        assertEquals(listOf("123" to "432"), checks)
        assertTrue(nativeIds.isNotEmpty())
        assertTrue(nativeIds.all { it == "123" })
    }

    @Test fun directFlacToFloat() {
        val original=remoteItem(Song("123","Test","Artist"),"Test")
        val item=original.buildUpon().setCustomCacheKey(original.playbackKey(true)).build()
        val resolver=AudioState.TrackResolver(
            archive={ _,_ -> error("FLAC should not be replaced") },
            nativeStream={ _,mode -> Stream("asset:///quiet.flac","FLAC",StreamOffer(mode,0,emptyMap(),null)) }
        )
        val assets=DataSource.Factory { AssetDataSource(instrumentation.context) }
        play(item,ResolvingDataSource.Factory(assets,resolver),"audio/flac",true)
    }

    private fun play(item: MediaItem, sources: DataSource.Factory, expectedMime: String, floating:Boolean=false) {
        val context = instrumentation.targetContext
        val started = CountDownLatch(1)
        val fx=FxProcessor()
        lateinit var player: ExoPlayer
        var playbackError: PlaybackException? = null
        var mime: String? = null
        var current: MediaItem? = null
        instrumentation.runOnMainSync {
            val old=AudioState.floatOutput
            val factory=try {
                AudioState.floatOutput=floating
                FxRenderers(context,fx)
            } finally { AudioState.floatOutput=old }
            player = ExoPlayer.Builder(context,factory)
                .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(sources)).build()
            player.volume = 0f
            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying) return
                    mime = player.audioFormat?.sampleMimeType
                    current = player.currentMediaItem
                    started.countDown()
                }
                override fun onPlayerError(error: PlaybackException) {
                    playbackError = error
                    started.countDown()
                }
            })
            player.setMediaItem(item)
            player.prepare()
            player.play()
        }
        try {
            assertTrue("Playback timed out", started.await(10, TimeUnit.SECONDS))
            playbackError?.let { throw it }
            assertEquals(expectedMime, mime)
            if(floating) {
                val deadline=android.os.SystemClock.elapsedRealtime()+5000
                while(fx.outputTrack?.get()==null && android.os.SystemClock.elapsedRealtime()<deadline)
                    Thread.sleep(25)
                assertEquals(android.media.AudioFormat.ENCODING_PCM_FLOAT,fx.outputTrack?.get()?.audioFormat)
            }
            assertEquals(item.mediaId, current?.mediaId)
            assertEquals("123", current?.trackId)
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }
}
