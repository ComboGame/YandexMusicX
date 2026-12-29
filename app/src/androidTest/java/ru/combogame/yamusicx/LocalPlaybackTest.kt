package ru.combogame.yamusicx

import android.content.ComponentName
import androidx.activity.compose.setContent
import androidx.compose.ui.unit.dp
import ru.combogame.yamusicx.ui.screens.CollectionPage
import ru.combogame.yamusicx.ui.screens.LyricsSettings
import ru.combogame.yamusicx.ui.screens.LyricsView
import ru.combogame.yamusicx.data.yandex.LyricsPolicy
import ru.combogame.yamusicx.data.yandex.LyricsRepository
import ru.combogame.yamusicx.data.yandex.MusicApi
import ru.combogame.yamusicx.data.yandex.Song
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import ru.combogame.yamusicx.ui.screens.MusicUi
import ru.combogame.yamusicx.ui.theme.Appearance
import ru.combogame.yamusicx.ui.theme.Oled
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.ui.test.*
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.junit.*
import org.junit.Assert.*
import ru.combogame.yamusicx.playback.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

class LocalPlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @org.junit.Before fun enterLocalMode() {
        ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Без аккаунта").performClick()
    }

    // Zero-valued PCM only. No user media or network access.
    private fun silence(size: Int = 32000): File {
        val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(size+36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
        return File(ui.activity.cacheDir, "silence.wav").apply { writeBytes(bytes.array()) }
    }

    private fun session(silenceSeconds: Int = 2, block: (MediaController, File) -> Unit) {
        val context = ui.activity
        val file = silence(16000 * silenceSeconds)
        val future = ui.runOnUiThread {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        }
        val controller = future.get(10, TimeUnit.SECONDS)
        try {
            ui.runOnUiThread {
                // stop() preserves playWhenReady across controller connections.
                controller.pause()
                controller.repeatMode = Player.REPEAT_MODE_OFF
                controller.shuffleModeEnabled = false
            }
            block(controller,file)
        } finally {
            ui.runOnUiThread {
                controller.pause()
                controller.stop()
                controller.clearMediaItems()
                controller.release()
            }
            file.delete()
        }
    }

    @Test fun largeShelfFiltersAndScrollsWithoutArtwork() {
        val app=ui.activity.application
        val files=List(5000) { i ->
            val uri=Uri.parse("content://${app.packageName}.offline/audio/mock/$i")
            localItem(uri,"Очень длинное название аудиофайла без обложки — Track-$i.wav",i)
        }
        val shelf=LocalPlayer().apply { addFiles(files+files.take(50)) }
        assertEquals(5000,shelf.files.size)
        ui.runOnUiThread {
            val look=Appearance(app).apply { scale=135 }
            val model=androidx.lifecycle.ViewModelProvider(ui.activity)[OfflineModel::class.java]
            val music=MusicUi(LibraryModel(),shelf,look,model,{}, {})
            ui.activity.setContent {
                Oled(look) { CollectionPage(music,emptyMap(),true,32.dp,80.dp) }
            }
        }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(5000)
        ui.onNodeWithText("Track-4999.wav",substring=true).assertIsDisplayed()
        val field=ui.onNode(hasSetTextAction())
        field.performTextInput("TRACK-3265")
        ui.onNodeWithText("Track-3265.wav",substring=true).assertExists()
        ui.onNodeWithText("Track-4999.wav",substring=true).assertDoesNotExist()
        field.performTextReplacement("no-match")
        ui.onNodeWithText("Ничего не найдено").assertExists()
    }

    @Test fun batchCopiesUniqueDocumentsAndSkipsExisting() = session { _,file ->
        val context=ui.activity
        val resolver=context.contentResolver
        val store=ui.runOnUiThread { androidx.lifecycle.ViewModelProvider(context)[OfflineModel::class.java] }
        val uris=mutableListOf<Uri>()
        try {
            repeat(2) {
                val uri=requireNotNull(resolver.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    android.content.ContentValues().apply {
                        put("_display_name","YMX-batch-${System.nanoTime()}.wav")
                        put("mime_type","audio/wav")
                        put("is_pending",1)
                    }))
                uris.add(uri)
                resolver.openOutputStream(uri)!!.use { it.write(file.readBytes()) }
            }
            val prefix="Test-${System.nanoTime()}"
            val items=uris.mapIndexed { i,uri -> localItem(uri,"$prefix-$i.wav",i) }
            val keys=uris.map(::copyKey)
            ui.waitUntil(5000) { !store.busy }
            val before=store.used
            ui.runOnUiThread { store.copyAll(items+items) }
            ui.waitUntil(6000) { !store.busy }
            assertEquals(before+file.length()*2,store.used)
            assertEquals(2,store.entries.count { it.key in keys })
            ui.runOnUiThread { store.copyAll(items) }
            ui.waitUntil(6000) { !store.busy }
            assertEquals(before+file.length()*2,store.used)
            ui.onNodeWithContentDescription("Библиотека").performClick()
            ui.onNodeWithText("Офлайн").performClick()
            ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("$prefix-1")
            ui.onNodeWithContentDescription("Удалить копию · $prefix-1.wav").assertExists()
            ui.onNodeWithContentDescription("Удалить копию · $prefix-0.wav").assertDoesNotExist()
        } finally {
            uris.forEach { resolver.delete(it,null,null) }
            for(entry in store.entries.filter { it.key in uris.map(::copyKey) }) {
                ui.waitUntil(5000) { !store.busy }
                ui.runOnUiThread { store.remove(entry) }
                ui.waitUntil(5000) { !store.busy }
            }
        }
    }

    @Test fun offlineCopySurvivesSourceRemoval() = session { player,file ->
        val context=ui.activity
        val resolver=context.contentResolver
        val source=requireNotNull(resolver.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            android.content.ContentValues().apply {
                put("_display_name","YMX-test-${System.nanoTime()}.wav")
                put("mime_type","audio/wav")
                put("is_pending",1)
            }))
        var removed=false
        val store=ui.runOnUiThread { androidx.lifecycle.ViewModelProvider(context)[OfflineModel::class.java] }
        try {
            resolver.openOutputStream(source)!!.use { it.write(file.readBytes()) }
            ui.waitUntil(5000) { !store.busy }
            ui.runOnUiThread { store.copy(localItem(source,"Офлайн WAV",0)) }
            ui.waitUntil(5000) { !store.busy }
            val entry=store.entries.single { it.key==copyKey(source) }
            val uri=requireNotNull(entry.item.requestMetadata.mediaUri)
            assertEquals(1,resolver.delete(source,null,null))
            removed=true
            ui.runOnUiThread { store.clearCovers() }
            ui.waitUntil(5000) { !store.busy }
            assertArrayEquals(file.readBytes(),resolver.openInputStream(uri)!!.use { it.readBytes() })
            val restored=restoreRow(requireNotNull(queueRow(entry.item)),0)
            ui.runOnUiThread {
                player.setMediaItem(restored)
                player.prepare()
                player.play()
            }
            ui.waitUntil(8000) { ui.runOnUiThread { player.currentPosition>120 && player.playerError==null } }
            ui.onNodeWithContentDescription("Библиотека").performClick()
            ui.onNodeWithText("Офлайн").performClick()
            ui.onNodeWithContentDescription("Удалить копию · Офлайн WAV").performScrollTo().performClick()
            ui.onNodeWithText("Копия в очереди").assertExists()
            ui.onNodeWithText("Закрыть").performClick()
            ui.runOnUiThread { player.stop(); player.clearMediaItems() }
            ui.waitForIdle()
            ui.onNodeWithContentDescription("Удалить копию · Офлайн WAV").performScrollTo().performClick()
            ui.onNodeWithText("Удалить").performClick()
            ui.waitUntil(5000) { !store.busy && store.entries.none { it.key==entry.key } }
        } finally {
            if(!removed) resolver.delete(source,null,null)
        }
    }

    @Test fun originalAndManualFollowTheActiveRecording() = session { player,file ->
        val assets = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
        val flac = File(ui.activity.cacheDir,"replacement.flac").also { f ->
            assets.open("quiet.flac").use { input -> f.outputStream().use { input.copyTo(it) } }
        }
        val prefs = Originals(ui.activity).prefs
        val song = ru.combogame.yamusicx.data.yandex.Song("23","Title","Artist",203000,explicit=true)
        val a = remoteItem(song,"Моя волна","user:onyourwave")
        val b = remoteItem(song.copy(id="24",artist="Other"),"Моя волна","user:onyourwave")
        val wav = Uri.fromFile(file).toString()
        val original = Uri.fromFile(flac).toString()
        fun expect(index: Int, manual: Boolean, mime: String) {
            ui.waitUntil(10000) { ui.runOnUiThread {
                val info = AudioState.details
                player.currentMediaItemIndex == index && info?.entry == player.currentMediaItem?.mediaId &&
                    info?.recording?.manual == manual && info.type == mime && player.duration in 1..20000
            } }
        }
        try {
            prefs.edit().putStringSet("index:guest",setOf("23|$original","24|$original"))
                .putString("manual:guest:23",wav).apply()
            ui.runOnUiThread {
                player.setMediaItems(listOf(a,b) + List(4) { remoteItem(song,"Моя волна","user:onyourwave") })
                player.prepare()
            }
            expect(0,true,"audio/raw")
            ui.runOnUiThread {
                assertEquals(2000L,player.duration)
                assertEquals(song,player.currentMediaItem?.asSong())
                player.play()
            }
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && player.currentPosition > 80 } }
            ui.runOnUiThread { player.pause() }
            ui.onNodeWithContentDescription("Без цензуры · ручная замена").assertIsDisplayed()
            prefs.edit().remove("manual:guest:23").apply()
            expect(0,false,"audio/flac")
            ui.runOnUiThread {
                assertEquals("23",player.currentMediaItem?.trackId)
                assertFalse(player.playWhenReady)
                assertTrue(player.currentPosition > 0)
                // Explicit destinations avoid stale hasPreviousMediaItem while the controller catches up.
                player.seekToDefaultPosition(1)
                player.seekToDefaultPosition(0)
                player.seekToDefaultPosition(1)
            }
            expect(1,false,"audio/flac")
            ui.runOnUiThread {
                prefs.edit().putString("manual:guest:24",Uri.fromFile(File(file.parentFile,"missing.wav")).toString()).apply()
                assertNull(AudioState.details)
            }
            ui.waitUntil(10000) { ui.runOnUiThread {
                player.playerError == null && AudioState.details?.recording == Recording(original,false)
            } }
            ui.runOnUiThread {
                assertEquals("24",player.currentMediaItem?.trackId)
                player.stop()
            }
            prefs.edit().putBoolean("enabled",false).apply()
            ui.waitUntil(5000) { AudioState.details == null }
            assertNull(Originals(ui.activity).route(a).recording)
        } finally {
            ui.runOnUiThread { player.stop(); player.clearMediaItems() }
            prefs.edit().clear().apply()
            flac.delete()
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun folderMetadataSelectsTheWaveSourceAndFallsBackWithoutChangingTheEntry() {
        val store = Originals(ui.activity,"test-tags")
        val uri = Uri.fromFile(silence())
        val info = requireNotNull(readInfo(ui.activity,uri,includeCover=false))
        val file = requireNotNull(originalFile("Artist - Song.wav",uri.toString(),info.title,info.artist,
            requireNotNull(info.durationMs)))
        val song = ru.combogame.yamusicx.data.yandex.Song("37","Song","Artist",2000)
        val entry = remoteItem(song,"Моя волна","user:onyourwave")
        try {
            store.prefs.edit().putStringSet("index:test-tags",setOf(file.encode())).apply()
            val selected = store.route(entry)
            assertEquals(Recording(file.uri,false),selected.recording)
            assertEquals(uri,selected.localConfiguration?.uri)
            assertEquals(song,selected.asSong())
            assertNull(store.route(remoteItem(song.copy(artist="Other"),"Search")).recording)
            val fallback = store.route(selected,setOf(file.uri))
            assertNull(fallback.recording)
            assertEquals(entry.requestMetadata.mediaUri,fallback.localConfiguration?.uri)
            assertEquals(entry.mediaId,fallback.mediaId)
            assertEquals(entry.station,fallback.station)
            store.prefs.edit().remove("index:test-tags").apply()
            assertNull(store.route(selected).recording)
        } finally {
            store.prefs.edit().remove("index:test-tags").apply()
        }
    }

    @Test fun restoredQueueRechecksProfileAndNeverSerializesReplacement() {
        val entry = remoteItem(ru.combogame.yamusicx.data.yandex.Song("35","Same","Name",explicit=true),"Search")
        val store = Originals(ui.activity,"test-a")
        try {
            store.prefs.edit().putString("manual:test-a:35","content://tests/secret").apply()
            val row = queueRow(store.route(entry))!!
            assertFalse(row.toString().contains("secret"))
            val restored = restoreRow(row,0)
            assertTrue(Originals(ui.activity,"test-a").route(restored).recording!!.manual)
            assertNull(Originals(ui.activity,"test-b").route(restored).recording)
            val room = remoteItem(entry.asSong()!!,"Room",inRoom=true)
            assertNull(store.route(restoreRow(queueRow(room)!!,0)).recording)
            assertEquals("35",restored.trackId)
        } finally { store.prefs.edit().remove("manual:test-a:35").apply() }
    }

    @Test fun floatPlaybackAndSheet() = session(40) { player,file ->
        val prefs=ui.activity.getSharedPreferences("appearance",0)
        try {
            ui.runOnUiThread {
                player.setMediaItem(localItem(Uri.fromFile(file),"Проверка Float",0))
                player.prepare()
                player.play()
            }
            ui.waitUntil(10000) { AudioState.output?.depth==16 }
            ui.onNodeWithText("Проверка Float").performClick()
            ui.onNodeWithContentDescription("Опции").performClick()
            ui.onNodeWithContentDescription("Параметры звука").performClick()
            ui.onNodeWithText("Качество аудио").performClick()
            ui.onNodeWithText("Дополнительно").performClick()
            ui.onAllNodesWithText("Включить Float-выход").onLast().performScrollTo().performClick()
            ui.waitUntil(10000) { AudioState.output?.encoding=="Float" && AudioState.output?.depth==32 }
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && player.currentPosition>500 } }
            prefs.edit().putBoolean("floatOutput",false).apply()
            ui.waitUntil(10000) { AudioState.output?.depth==16 }
        } finally { prefs.edit().remove("floatOutput").apply() }
    }

    @Test fun silentFormatsAndProcessingProfile() = session { player,_ ->
        val assets=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
        val files=listOf("mp3","m4a","flac").map { suffix ->
            File(ui.activity.cacheDir,"quiet.$suffix").also { file ->
                assets.open(file.name).use { input -> file.outputStream().use { input.copyTo(it) } }
            }
        }
        val prefs=ui.activity.getSharedPreferences("appearance",0)
        try {
            ui.runOnUiThread {
                player.setMediaItems(files.mapIndexed { i,file -> localItem(Uri.fromFile(file),file.name,i) })
                player.prepare()
                player.play()
            }
            listOf("audio/mpeg","audio/mp4a-latm","audio/flac").forEachIndexed { index,type ->
                ui.waitUntil(10000) { ui.runOnUiThread {
                    player.currentMediaItemIndex==index && AudioState.details?.type==type && AudioState.details?.sampleRate==44100
                } }
                if(index<2) ui.runOnUiThread { player.seekToNextMediaItem() }
            }
            ui.runOnUiThread { player.setPlaybackSpeed(1.2f) }
            ui.waitUntil(3000) { ui.runOnUiThread { player.playbackParameters.speed>1f } }
            prefs.edit().putBoolean("clean",true).apply()
            ui.waitUntil(3000) { ui.runOnUiThread {
                player.playbackParameters.speed==1f && AudioState.clean && AudioState.crossfadeMs==0 && Effects.controls==0L
            } }
        } finally {
            prefs.edit().remove("clean").apply()
            files.forEach { it.delete() }
        }
    }

    @Test fun remoteQueueKeepsStableCatalogIdWithoutStreamOrSession() {
        val song = ru.combogame.yamusicx.data.yandex.Song("23","Title","Artist",203000)
        val a = remoteItem(song,"Моя волна","user:onyourwave")
        val b = remoteItem(song,"Моя волна","user:onyourwave")
        assertNotEquals(a.mediaId,b.mediaId)
        assertEquals("ymx://track/23",a.requestMetadata.mediaUri.toString())
        assertEquals("user:onyourwave",a.station)
        assertEquals(song,a.asSong())
        val restored = restoreRow(queueRow(a)!!,0)
        assertEquals(song,restored.asSong())
        assertEquals("Моя волна",restored.sourceTitle)
        assertEquals("user:onyourwave",restored.station)
    }

    @Test fun fileShelfIsIndependentFromTheOnlineQueue() {
        val shelf = LocalPlayer()
        val a = localItem(Uri.parse("content://tests/1"),"A",1)
        val b = localItem(Uri.parse("content://tests/2"),"B",2)
        val cloud = remoteItem(ru.combogame.yamusicx.data.yandex.Song("23","Title","Artist"),"Чарт")
        shelf.addFiles(listOf(a,b))
        shelf.addFiles(listOf(b,cloud))
        assertEquals(listOf("B","A"),shelf.files.map { it.mediaMetadata.title })
    }

    @Test fun coverDecodeIsBounded() {
        assertNull(decodeCover(byteArrayOf(1, 2, 3)))
        val bitmap = android.graphics.Bitmap.createBitmap(2400, 1200, android.graphics.Bitmap.Config.ARGB_8888)
        val output = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
        val cover = requireNotNull(decodeCover(output.toByteArray())).cover
        assertTrue(cover.width in 1..1024)
        assertEquals(cover.width, 2 * cover.height)
    }

    @Test fun missingThenValid() = session { player,file ->
        ui.runOnUiThread {
            player.setMediaItems(listOf(localItem(Uri.fromFile(File(file.parentFile,"missing.wav")), "Нет файла", 0),
                localItem(Uri.fromFile(file),"Тишина",1)))
            player.prepare()
            player.play()
        }
        ui.waitUntil(10000) { ui.runOnUiThread { player.currentMediaItemIndex == 1 && player.isPlaying } }
    }

    @Test fun missingStopsEvenWithRepeat() = session { player,file ->
        ui.runOnUiThread {
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.setMediaItems(List(2) { localItem(Uri.fromFile(File(file.parentFile,"absent.wav")), "Нет файла", it) })
            player.prepare()
            player.play()
        }
        ui.waitUntil(10000) { ui.runOnUiThread { player.currentMediaItemIndex == 1 && player.playerError != null && !player.playWhenReady } }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun effectPcmBypassGainAndReset() {
        val prefs = ui.activity.getSharedPreferences("appearance",0)
        val saved = FxSettings.read(prefs)
        val processor = FxProcessor()
        val previous = Effects.active
        val pcm = ByteBuffer.allocateDirect(4096).order(ByteOrder.nativeOrder())
        repeat(2048) { pcm.putShort(if (it%2 == 0) 3000 else -3000) }
        fun runBlock(): ByteArray {
            pcm.rewind()
            processor.queueInput(pcm)
            val out = processor.output
            assertEquals(4096,out.remaining())
            return ByteArray(4096).also { out.get(it) }
        }
        fun save(value: FxSettings) = ui.runOnUiThread { Effects.save(prefs,value) }
        try {
            Effects.active = processor
            Effects.visible = true
            processor.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(
                48000,2,androidx.media3.common.C.ENCODING_PCM_16BIT))
            processor.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT)
            save(FxSettings())
            val original = ByteArray(4096).also { pcm.rewind(); pcm.get(it) }
            WaveLevel.current()
            assertArrayEquals(original,runBlock())
            assertEquals(3000f/32768f,requireNotNull(WaveLevel.current()),.0001f)
            assertTrue(processor.measuredAt > 0L)
            assertEquals(48000,processor.rate)
            val raised = FxSettings(true,listOf(6,0,0,0,0,0))
            save(raised)
            assertEquals(raised,FxSettings.read(prefs))
            val amplified = ByteBuffer.wrap(runBlock()).order(ByteOrder.nativeOrder())
            assertTrue(amplified.short.toInt() in 5980..5990)
            assertTrue(amplified.short.toInt() in -5990..-5980)
            save(FxSettings(true,listOf(-4,6,3,0,0,1)))
            runBlock()
            Effects.epoch++
            pcm.clear()
            repeat(2048) { pcm.putShort(0) }
            assertArrayEquals(ByteArray(4096),runBlock())
            save(FxSettings())
            assertEquals(0L,Effects.controls)
            assertFalse(Effects.failed)
        } finally {
            Effects.visible = false
            Effects.active = previous
            processor.reset()
            save(saved)
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun effectsInPlaybackService() = session { player,file ->
        val prefs = ui.activity.getSharedPreferences("appearance",0)
        val saved = FxSettings.read(prefs)
        silence(64000)
        try {
            for (enabled in listOf(false,true)) {
                val fx = requireNotNull(Effects.active)
                val before = fx.underruns
                val previous = fx.measuredAt
                ui.runOnUiThread {
                    Effects.visible = true
                    Effects.save(prefs,FxSettings(enabled,listOf(-4,6,3,0,0,1)))
                    player.setMediaItem(localItem(Uri.fromFile(file),"PCM",0))
                    player.prepare()
                    player.play()
                }
                ui.waitUntil(8000) { ui.runOnUiThread {
                    fx.measuredAt > previous && fx.rate == 8000 && player.currentPosition >= 1500
                } }
                assertFalse(Effects.failed)
                assertEquals(enabled,Effects.controls != 0L)
                android.util.Log.i("FxTest","enabled=$enabled blockUs=${fx.micros} underruns=${fx.underruns-before}")
                ui.runOnUiThread { player.pause(); player.stop() }
            }
            prefs.edit().putBoolean("clean",true).apply()
            ui.waitUntil(3000) { Effects.controls == 0L }
        } finally {
            Effects.visible = false
            ui.runOnUiThread {
                prefs.edit().remove("clean").apply()
                Effects.save(prefs,saved)
            }
        }
    }

    @Test fun optionsOpenAndApplySpeed() = session { player,file ->
        ui.runOnUiThread {
            player.setMediaItem(localItem(Uri.fromFile(file),"Проверка опций",0))
            player.prepare()
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Проверка опций").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Проверка опций").performClick()
        ui.onNodeWithContentDescription("Опции").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Увеличить скорость").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.playbackParameters.speed > 1f } }
        ui.onNodeWithText("Сбросить").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.playbackParameters.speed == 1f } }
        ui.onNodeWithText("Эффекты").performClick()
        ui.onNodeWithText("Эквалайзер").assertIsDisplayed()
        ui.onNodeWithText("Бас").performScrollTo().performClick()
        ui.runOnUiThread { assertTrue(Effects.controls != 0L) }
        ui.onNodeWithText("Сбросить эквалайзер").performScrollTo().performClick()
        ui.runOnUiThread { assertEquals(FxSettings(),Effects.selection) }
        ui.onNodeWithContentDescription("Опции").performClick()
        ui.onNodeWithContentDescription("Текст").assertIsDisplayed().performClick()
        ui.onNodeWithText("Открыть LRC или TXT").assertIsDisplayed()
    }

    @Test fun lyricsSwitchShowsCachedTimingWithNetworkOff() = session { player,_ ->
        val context=ui.activity
        val prefs=context.getSharedPreferences("appearance",0)
        val before=prefs.all["lyricsOnline"] as? Boolean
        try {
            prefs.edit().putBoolean("lyricsOnline",true).apply()
            val song=Song(System.currentTimeMillis().toString(),"Тест кэша","Тест",30_000)
            val store=LyricsRepository(context.cacheDir,MusicApi.profile) { _,_ -> "[00:00.01]Проверка кэша" }
            runBlocking { store.load(song,LyricsPolicy()).single() }
            val item=remoteItem(song,"Тест")
            val track=Playback(player,item.requestMetadata.mediaUri,song.title,false,false,false,
                Player.REPEAT_MODE_OFF,0,listOf(item.mediaId),listOf(song.title),listOf(item),false)
            val look=Appearance(context)
            ui.runOnUiThread {
                context.setContent { Oled(look) { androidx.compose.foundation.layout.Column { LyricsSettings() } } }
            }
            ui.onNodeWithText("Искать тексты в сети").performClick()
            ui.onNodeWithText("Искать в LRCLIB").assertDoesNotExist()
            assertFalse(prefs.getBoolean("lyricsOnline",true))
            ui.runOnUiThread {
                context.setContent { Oled(look) { LyricsView(track,androidx.compose.ui.Modifier) } }
            }
            ui.waitUntil(5000) { ui.onAllNodesWithText("Проверка кэша").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Кэш · LRCLIB").assertIsDisplayed()
            ui.onNodeWithContentDescription("Выключить автопрокрутку").assertIsDisplayed()
        } finally {
            val edit=prefs.edit()
            if(before==null) edit.remove("lyricsOnline") else edit.putBoolean("lyricsOnline",before)
            edit.apply()
        }
    }

    @Test fun localLyricsFollowFileAndSeek() = session { player,file ->
        val uri = Uri.fromFile(file)
        val saved = lyricsFile(ui.activity, uri)
        try {
            saved.writeText("[00:00.00]Строка один\n[00:01.10]Строка два")
            ui.runOnUiThread {
                player.setMediaItem(localItem(uri,"Проверка текста",7))
                player.prepare()
            }
            ui.waitUntil(5000) { ui.onAllNodesWithText("Проверка текста").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Проверка текста").performClick()
            val playBounds=ui.onNodeWithContentDescription("Слушать").fetchSemanticsNode().boundsInRoot
            ui.onNodeWithContentDescription("Текст").performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithText("Строка два").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(playBounds,ui.onNodeWithContentDescription("Слушать").fetchSemanticsNode().boundsInRoot)
            ui.onNodeWithContentDescription("Выключить автопрокрутку").performClick()
            ui.onNodeWithContentDescription("Включить автопрокрутку").performClick()
            ui.onNodeWithText("Строка два").performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentPosition in 1090..1110 } }
            ui.onNodeWithContentDescription("Убрать текст").performClick()
            ui.waitUntil(5000) { !saved.exists() }
            ui.onNodeWithText("Открыть LRC или TXT").assertIsDisplayed()
        } finally {
            saved.delete()
        }
    }

    @Test fun coverSwipesSkipAndCollapseWithoutStartingPlayback() = session { player,file ->
        ui.runOnUiThread {
            player.setMediaItems(listOf(localItem(Uri.fromFile(file),"Первый",0),localItem(Uri.fromFile(file),"Второй",1)))
            player.prepare()
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Первый").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Первый").performClick()
        ui.onNodeWithContentDescription("Первый").performTouchInput { swipeLeft() }
        ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==1 } }
        ui.onNodeWithContentDescription("Второй").performTouchInput { swipeRight() }
        ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==0 } }
        ui.onNodeWithContentDescription("Текст").performClick()
        ui.onNodeWithText("Первый").performTouchInput { swipe(center,center+androidx.compose.ui.geometry.Offset(0f,350f),300) }
        ui.onNodeWithContentDescription("Свернуть").assertIsDisplayed()
        ui.onNodeWithContentDescription("Первый").performTouchInput { swipeDown() }
        ui.onNodeWithContentDescription("Свернуть").assertDoesNotExist()
        ui.runOnUiThread { assertFalse(player.playWhenReady) }
    }

    @Test fun coverTracksFingerCancelsAndRespectsQueueEdges() = session { player,file ->
        ui.runOnUiThread {
            player.setMediaItems(listOf("Начало","Конец").mapIndexed { i,name -> localItem(Uri.fromFile(file),name,i) })
            player.prepare()
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Начало").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Начало").performClick()
        val first=ui.onNodeWithContentDescription("Начало")
        val origin=first.fetchSemanticsNode().boundsInRoot
        first.performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(-width*.33f,0f),100)
        }
        ui.waitForIdle()
        assertTrue(first.fetchSemanticsNode().boundsInRoot.right < origin.right - origin.width*.2f)
        first.performTouchInput { cancel() }
        ui.waitForIdle()
        assertEquals(origin.right,first.fetchSemanticsNode().boundsInRoot.right,1f)
        first.performTouchInput { swipeRight() }
        ui.runOnIdle { assertEquals(0,player.currentMediaItemIndex) }
        ui.onNodeWithContentDescription("Следующий").performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==1 } }
        ui.onNodeWithContentDescription("Конец").performTouchInput { swipeLeft() }
        ui.runOnIdle { assertEquals(1,player.currentMediaItemIndex) }
        ui.onNodeWithContentDescription("Следующий").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Предыдущий").performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==0 } }
        ui.onNodeWithContentDescription("Начало").assertIsDisplayed()
        ui.runOnIdle { assertFalse(player.playWhenReady) }
    }

    @Test fun disabledMotionKeepsCoverStillButAllowsConsecutiveSwipes() = session { player,file ->
        val settings = ui.activity.getSharedPreferences("appearance",0)
        val original = settings.getBoolean("animations",true)
        try {
            ui.onNodeWithContentDescription("Профиль").performClick()
            ui.onNodeWithContentDescription("Настройки").performClick()
            ui.onNodeWithText("Внешний вид").performClick()
            val toggle = ui.onNodeWithText("Анимация волны и плеера").performScrollTo()
            if (original) toggle.performClick()
            toggle.assertIsOff()
            ui.onNodeWithContentDescription("Назад").performClick()
            ui.onNodeWithContentDescription("Назад").performClick()
            ui.runOnUiThread {
                player.setMediaItems(List(3) { localItem(Uri.fromFile(file),"Без движения $it",it) })
                player.prepare()
            }
            ui.waitUntil(5000) { ui.onAllNodesWithText("Без движения 0").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Без движения 0").performClick()
            val first = ui.onNodeWithContentDescription("Без движения 0")
            val before = first.fetchSemanticsNode().boundsInRoot
            first.performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(-width*.38f,0f),110)
            }
            ui.waitForIdle()
            assertEquals(before, first.fetchSemanticsNode().boundsInRoot)
            first.performTouchInput { up() }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==1 } }
            ui.onNodeWithContentDescription("Без движения 1").performTouchInput { swipeLeft() }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==2 } }
            ui.onNodeWithContentDescription("Без движения 2").assertIsDisplayed()
        } finally {
            settings.edit().putBoolean("animations",original).apply()
        }
    }

    @Test fun notificationTransportControlsTheSameSession() = session(silenceSeconds = 25) { player,file ->
        val manager = ui.activity.getSystemService(android.app.NotificationManager::class.java)
        @Suppress("DEPRECATION")
        fun token() = manager.activeNotifications.firstNotNullOfOrNull {
            it.notification.extras?.getParcelable<android.media.session.MediaSession.Token>(
                android.app.Notification.EXTRA_MEDIA_SESSION)
        }
        try {
            ui.runOnUiThread {
                player.setMediaItems(List(3) { localItem(Uri.fromFile(file),"Music $it",it) },1,6500)
                player.prepare()
                player.play()
            }
            ui.waitUntil(8000) { token()!=null && ui.runOnUiThread { player.isPlaying } }
            val platform = android.media.session.MediaController(ui.activity,requireNotNull(token()))
            val controls = platform.transportControls
            val expected = android.media.session.PlaybackState.ACTION_PAUSE or
                android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT
            ui.waitUntil(5000) { ((platform.playbackState?.actions ?: 0L) and expected)==expected }
            controls.pause()
            ui.waitUntil(5000) { ui.runOnUiThread { !player.playWhenReady } }
            controls.skipToPrevious()
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==0 && !player.playWhenReady } }
            controls.skipToNext()
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==1 } }
            controls.play()
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying } }
        } finally {
            ui.runOnUiThread { player.stop(); player.clearMediaItems() }
        }
    }

    @Test fun homeBannerTogglesOnlyTheCurrentWaveWithoutRestartingIt() = session(silenceSeconds = 30) { player,file ->
        val song = Song("542","Проверка баннера","Артист",30000)
        // Stay clear of the last four items so the station never requests a refill.
        val queue = List(6) { remoteItem(song,"Моя волна","user:onyourwave") }
        val prefs = Originals(ui.activity).prefs
        val local = LocalPlayer()
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = local.update(player as MediaController)
        }
        var tab = 0
        try {
            prefs.edit().putString("manual:guest:542",Uri.fromFile(file).toString()).apply()
            ui.runOnUiThread {
                player.addListener(listener)
                player.setMediaItems(queue,1,8000L)
                player.prepare()
                local.update(player)
                val look = Appearance(ui.activity)
                val model = androidx.lifecycle.ViewModelProvider(ui.activity)[OfflineModel::class.java]
                val library = LibraryModel()
                LibraryModel::class.java.getDeclaredMethod("setUid",String::class.java)
                    .apply { isAccessible=true }.invoke(library,"fixture")
                val music = MusicUi(library,local,look,model,{ tab=it },{})
                ui.activity.setContent {
                    Oled(look) { ru.combogame.yamusicx.ui.screens.Home(music,0,emptyMap(),true) {} }
                }
            }
            ui.waitUntil(5000) { ui.runOnUiThread { player.playbackState == Player.STATE_READY } }
            ui.onNodeWithText("Продолжить").assertIsDisplayed().performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && player.currentPosition > 8000L } }
            ui.onNodeWithText("Пауза").assertIsDisplayed().performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { !player.playWhenReady && !player.isPlaying } }
            ui.onNodeWithText("Продолжить").assertIsDisplayed()
            ui.runOnIdle {
                assertEquals(0,tab)
                assertEquals(1,player.currentMediaItemIndex)
                assertEquals(queue.map { it.mediaId },List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId })
                assertTrue(player.currentPosition >= 8000L)
                // Same track, now outside the station.
                player.setMediaItem(remoteItem(song,"Мои треки"))
                player.prepare()
                player.play()
            }
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && local.playback?.playing == true } }
            ui.onNodeWithText("Слушать").assertIsDisplayed()
            ui.onNodeWithText("Пауза").assertDoesNotExist()
        } finally {
            ui.runOnUiThread {
                player.removeListener(listener)
                player.stop()
                player.clearMediaItems()
            }
            prefs.edit().remove("manual:guest:542").apply()
        }
    }

    @Test fun waveHasOneTransportWithTitleArtistAndProgress() = session(silenceSeconds = 30) { player,file ->
        // Keep the first item playing until we pause it, even on a slow renderer.
        val song = Song("541","Проверка волны","Артист",30000,artistId="87")
        val station = "user:onyourwave"
        val prefs = Originals(ui.activity).prefs
        val local = LocalPlayer()
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = local.update(player as MediaController)
        }
        var opened = false
        lateinit var music: MusicUi
        try {
            prefs.edit().putString("manual:guest:541",Uri.fromFile(file).toString()).apply()
            ui.runOnUiThread {
                player.addListener(listener)
                player.setMediaItems(List(6) { remoteItem(song.copy(title=song.title+" $it"),"Моя волна",station) })
                player.prepare()
                local.update(player)
                val look = Appearance(ui.activity)
                val model = androidx.lifecycle.ViewModelProvider(ui.activity)[OfflineModel::class.java]
                // Bypass connect() so this fixture never starts account requests.
                val library = LibraryModel()
                LibraryModel::class.java.getDeclaredMethod("setUid",String::class.java)
                    .apply { isAccessible=true }.invoke(library,"fixture")
                music = MusicUi(library,local,look,model,{}, { opened=true })
                ui.activity.setContent {
                    Oled(look) {
                        // Verify navigation without loading the artist from the network.
                        if (music.detail == null) ru.combogame.yamusicx.ui.screens.Home(music,2,emptyMap(),true) {}
                    }
                }
            }
            ui.onNodeWithText(song.title+" 0").assertIsDisplayed().performClick()
            ui.runOnIdle { assertTrue(opened) }
            ui.onNodeWithContentDescription("Мне нравится").assertHasClickAction()
            val timeline = ui.onNodeWithContentDescription("Прогресс трека").assertIsDisplayed()
            ui.onNodeWithContentDescription("Меню трека").assertHasClickAction()
            ui.runOnIdle { assertEquals(0,player.currentMediaItemIndex) }
            ui.onNodeWithContentDescription("Слушать").performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && player.currentPosition > 0 } }
            ui.onNodeWithContentDescription("Пауза").performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { !player.playWhenReady && !player.isPlaying } }
            ui.runOnIdle {
                assertEquals(0,player.currentMediaItemIndex)
                assertTrue(player.hasNextMediaItem())
            }
            timeline.performTouchInput { click(center.copy(x=width*.515f)) }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentPosition in 15000..15999 } }
            ui.onNodeWithText("00:15").assertIsDisplayed()
            timeline.performTouchInput { swipe(center,center.copy(x=width*.78f),350) }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentPosition in 20500..26000 } }
            ui.runOnIdle { assertFalse(player.playWhenReady) }
            val previous = ui.onNodeWithContentDescription("Предыдущий")
            previous.assertIsDisplayed().performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentPosition==0L } }
            ui.runOnIdle { assertEquals(0,player.currentMediaItemIndex) }
            ui.onNodeWithContentDescription("Следующий").performClick()
            ui.waitUntil(5000) {
                ui.runOnUiThread { player.currentMediaItemIndex == 1 && local.playback?.index == 1 }
            }
            ui.runOnIdle { assertFalse(player.playWhenReady) }
            ui.onNodeWithText(song.title+" 1").assertIsDisplayed()
            previous.performClick()
            ui.waitUntil(5000) {
                ui.runOnUiThread { player.currentMediaItemIndex == 0 && local.playback?.index == 0 }
            }
            ui.runOnIdle { assertFalse(player.playWhenReady) }
            ui.onNodeWithText(song.title+" 0").assertIsDisplayed()
            ui.onNodeWithText(song.artist).performClick()
            ui.runOnIdle { assertEquals(song.artistId,music.detail?.id) }
        } finally {
            ui.runOnUiThread {
                player.removeListener(listener)
                player.stop()
                player.clearMediaItems()
            }
            prefs.edit().remove("manual:guest:541").apply()
        }
    }

    @Test fun replacementBadgeAndWaveDislikeAreBoundToThePlayingEntry() = session { player,file ->
        val prefs = Originals(ui.activity).prefs
        val song = Song("541","Проверка меню","Артист",2000,explicit=true,batch="test")
        val entries = List(6) { restoreRow(queueRow(remoteItem(song,"Моя волна","user:onyourwave"))!!,it) }
        assertEquals("test",entries.first().asSong()?.batch)
        assertNull(restoreRow(queueRow(remoteItem(song,"Очередь"))!!,0).asSong()?.batch)
        try {
            prefs.edit().putString("manual:guest:541",Uri.fromFile(file).toString()).apply()
            ui.runOnUiThread {
                player.setMediaItems(entries)
                player.prepare()
            }
            ui.waitUntil(5000) { AudioState.details?.recording != null }
            ui.onNode(hasText(song.title) and hasContentDescription("Без цензуры · ручная замена")).performClick()
            ui.onNodeWithText("✦ YAX · Без цензуры").assertIsDisplayed()
            ui.onNodeWithContentDescription("Ненормативная лексика").assertIsDisplayed()
            ui.onNodeWithContentDescription("Не нравится в Волне").assertDoesNotExist()
            ui.onNodeWithContentDescription("Меню").performClick()
            ui.onNodeWithText("Сменить ручную замену").assertDoesNotExist()
            ui.onNodeWithText("Не нравится в Волне").performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItem?.mediaId==entries[1].mediaId } }
            ui.runOnUiThread { player.stop() }
            ui.waitUntil(5000) { AudioState.details == null }
            ui.onNodeWithText("✦ YAX · Без цензуры").assertDoesNotExist()
        } finally {
            ui.runOnUiThread { player.stop(); player.clearMediaItems() }
            prefs.edit().remove("manual:guest:541").apply()
        }
    }

    @Test fun queueActions() = session { player,file ->
        ui.runOnUiThread {
            player.setMediaItem(localItem(Uri.fromFile(file),"Тишина",0))
            player.prepare()
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Тишина").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Тишина").performTouchInput { swipe(center,center - androidx.compose.ui.geometry.Offset(0f,450f),400) }
        ui.onNodeWithContentDescription("Очередь").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Действия 1").performClick()
        ui.onNodeWithText("Воспроизвести далее").performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.mediaItemCount == 2 } }
        ui.runOnUiThread { assertNotEquals(player.getMediaItemAt(0).mediaId,player.getMediaItemAt(1).mediaId) }
        ui.onNodeWithContentDescription("Действия 2").performClick()
        ui.onNodeWithText("Выше").performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex == 1 } }
        ui.onNodeWithContentDescription("Действия 1").performClick()
        ui.onNodeWithText("Удалить из очереди").performClick()
        ui.waitUntil(5000) { ui.runOnUiThread { player.mediaItemCount == 1 } }
        ui.onNodeWithText("Удалить из очереди").assertDoesNotExist()
        ui.onNodeWithText("Далее").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithContentDescription("Свернуть").assertIsDisplayed().performClick()
        ui.onNodeWithText("Моя волна").assertIsDisplayed()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun sameAlbumPreservesEveryPcmSample() {
        val context = ui.activity
        val expected = ByteBuffer.allocate(64000).order(ByteOrder.LITTLE_ENDIAN)
        val random = kotlin.random.Random(8)
        repeat(32000) { expected.putShort(random.nextInt(-32,33).toShort()) }
        val header = silence().readBytes().copyOf(44)
        val files = List(2) { i ->
            File(context.cacheDir, "part$i.wav").apply {
                outputStream().use { out ->
                    out.write(header)
                    out.write(expected.array(), i*32000, 32000)
                }
            }
        }
        val items = files.mapIndexed { i, file ->
            val item = localItem(Uri.fromFile(file), "part$i", i)
            val extras = android.os.Bundle().apply { putString("album","42") }
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
        }
        val actual = java.io.ByteArrayOutputStream()
        val tap = object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) = Unit
            override fun handleBuffer(buffer: ByteBuffer) {
                val chunk = ByteArray(buffer.remaining())
                buffer.get(chunk)
                actual.write(chunk)
            }
        }
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean) =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(TeeAudioProcessor(tap))).build()
        }
        var secondPlayer = false
        val previous = AudioState.crossfadeMs
        val player = ui.runOnUiThread {
            ExoPlayer.Builder(context,renderers).setMediaSourceFactory(AudioState.sources(context)).build()
        }
        val fade = Crossfade(android.os.Handler(player.applicationLooper), { player },
            { secondPlayer = true; error("Album must stay on the primary player") }, { error("Unexpected handoff") })
        try {
            ui.runOnUiThread {
                AudioState.crossfadeMs = 1000
                player.volume = 0f
                player.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                                Player.EVENT_MEDIA_ITEM_TRANSITION)) fade.changed()
                    }
                })
                player.setMediaItems(items)
                player.prepare()
                player.play()
            }
            ui.waitUntil(12000) { ui.runOnUiThread { player.playbackState == Player.STATE_ENDED } }
            assertFalse(secondPlayer)
            assertArrayEquals(expected.array(), actual.toByteArray())
        } finally {
            ui.runOnUiThread { fade.cancel(); player.release(); AudioState.crossfadeMs = previous }
            files.forEach { it.delete() }
        }
    }

    @Test fun automixMatchesClicksAndRestoresSpeed() = session { player,file ->
        val context = ui.activity
        val intro = File(context.cacheDir,"automix-in.wav")
        val quiet = File(context.cacheDir,"automix-quiet.wav")
        val wav = silence(160000).readBytes()
        quiet.writeBytes(wav)
        fun clicks(target: File, period: Int) {
            val bytes = ByteBuffer.wrap(wav.copyOf()).order(ByteOrder.LITTLE_ENDIAN)
            for (at in 800 until 79960 step period) {
                repeat(40) { bytes.putShort(44+2*(at+it), 1800) }
            }
            target.writeBytes(bytes.array())
        }
        clicks(file,4000)
        clicks(intro,4160)
        val a = Uri.fromFile(file)
        val b = Uri.fromFile(intro)
        try {
            kotlinx.coroutines.runBlocking {
                val engine = Automix(context)
                val result = engine.plan(a,b,10000,3000)
                assertNotNull("Expected a 120 BPM transition",result)
                assertEquals(1.04f,result!!.speed,0.005f)
                assertNull(engine.plan(a,Uri.fromFile(quiet),10000,3000))
                assertNull(engine.plan(a,Uri.parse("ymx://track/23"),10000,3000))
            }
            ui.runOnUiThread {
                AudioState.automix = true
                AudioState.crossfadeMs = 3000
                player.setMediaItems(listOf(localItem(a,"A",0),localItem(b,"B",1)))
                player.prepare()
                player.play()
            }
            ui.waitUntil(12000) { ui.runOnUiThread { AudioState.beatMatched && AudioState.mixing } }
            ui.runOnUiThread { player.pause() }
            ui.waitUntil(3000) { ui.runOnUiThread { !AudioState.beatMatched && !AudioState.mixing } }
            ui.runOnUiThread { player.seekTo(5000L); player.play() }
            ui.waitUntil(6000) { ui.runOnUiThread { AudioState.beatMatched } }
            ui.waitUntil(6000) { ui.runOnUiThread { player.currentMediaItemIndex == 1 && player.isPlaying } }
            ui.runOnUiThread {
                assertEquals(1f,player.playbackParameters.speed,0.001f)
                assertFalse(AudioState.beatMatched)
            }
        } finally {
            ui.runOnUiThread { AudioState.automix = false; AudioState.crossfadeMs = 0 }
            intro.delete()
            quiet.delete()
        }
    }

    @Test fun overlapHandsOffInsideOneSessionAndCanBeCancelled() = session { player,file ->
        silence(80000)
        try {
            ui.runOnUiThread {
                AudioState.crossfadeMs = 2000
                player.setMediaItems(List(3) { localItem(Uri.fromFile(file),"Переход $it",it) })
                player.prepare()
                player.play()
            }
            ui.waitUntil(10000) { ui.runOnUiThread { AudioState.mixing && player.currentMediaItemIndex==0 } }
            ui.runOnUiThread { player.pause() }
            ui.waitUntil(3000) { ui.runOnUiThread { !AudioState.mixing && !player.isPlaying } }
            ui.runOnUiThread { player.seekTo(0); player.play() }
            ui.waitUntil(10000) { ui.runOnUiThread { AudioState.mixing } }
            ui.runOnUiThread { player.seekTo(250) }
            ui.waitUntil(3000) { ui.runOnUiThread { !AudioState.mixing && player.currentPosition<2000 } }
            ui.waitUntil(10000) { ui.runOnUiThread { AudioState.mixing } }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentMediaItemIndex==1 && player.isPlaying && !AudioState.mixing } }
            ui.runOnUiThread {
                assertTrue(player.currentPosition in 1400L..3000L)
                assertEquals("Переход 1",player.currentMediaItem?.mediaMetadata?.title)
                assertEquals(3,player.mediaItemCount)
                assertEquals("Переход 0",player.getMediaItemAt(0).mediaMetadata.title)
                assertEquals("Переход 2",player.getMediaItemAt(2).mediaMetadata.title)
                assertEquals(1f,player.volume,.01f)
            }
        } finally { ui.runOnUiThread { AudioState.crossfadeMs = 0 } }
    }

    @Test fun fadeLengthsAndBrokenSecondSource() = session { player,file ->
        silence(256000)
        try {
            for(ms in listOf(1000,3000,5000,12000)) {
                ui.runOnUiThread {
                    AudioState.crossfadeMs=ms
                    player.setMediaItems(List(2) { localItem(Uri.fromFile(file),"Плавно $it",it) },0,16000L-ms-3200)
                    player.prepare()
                    player.play()
                }
                ui.waitUntil(8500) { ui.runOnUiThread { AudioState.mixing } }
                ui.waitUntil(ms+5000L) { ui.runOnUiThread { player.currentMediaItemIndex==1 && !AudioState.mixing } }
                ui.runOnUiThread {
                    assertTrue("Unexpected handoff at ${player.currentPosition} for $ms",player.currentPosition in (ms-600L)..(ms+800L))
                    assertTrue(player.isPlaying)
                    assertEquals(1f,player.volume,.01f)
                    player.pause()
                }
            }
            ui.runOnUiThread {
                AudioState.crossfadeMs=5000
                player.setMediaItems(listOf(localItem(Uri.fromFile(file),"Первый",0),
                    localItem(Uri.fromFile(File(file.parentFile,"missing.wav")),"Нет",1)),0,10000L)
                player.prepare()
                player.play()
            }
            ui.waitUntil(5000) { ui.runOnUiThread { player.currentPosition>12400 && player.isPlaying } }
            ui.runOnUiThread {
                assertEquals(0,player.currentMediaItemIndex)
                assertFalse(AudioState.mixing)
                assertEquals(1f,player.volume,.01f)
            }
        } finally { ui.runOnUiThread { AudioState.crossfadeMs=0 } }
    }

    @Test fun manualPauseDuringFocusLoss() = session { player,file ->
        val audio = ui.activity.getSystemService(AudioManager::class.java)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener { }.build()
        ui.runOnUiThread {
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.setMediaItem(localItem(Uri.fromFile(file),"Тишина",0))
            player.prepare()
            player.play()
        }
        ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying } }
        try {
            assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED,audio.requestAudioFocus(request))
            ui.waitUntil(5000) { ui.runOnUiThread { !player.isPlaying } }
            ui.runOnUiThread { player.pause() }
            ui.waitUntil(5000) { ui.runOnUiThread { !player.playWhenReady } }
        } finally {
            audio.abandonAudioFocusRequest(request)
        }
        Thread.sleep(500)
        ui.runOnUiThread { assertFalse(player.playWhenReady) }
    }

    @Test fun repeatedItemsSeekAndEnd() {
        val context = ui.activity
        val file = silence()
        val future = ui.runOnUiThread {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        }
        val controller = future.get(10, TimeUnit.SECONDS)
        try {
            ui.runOnUiThread {
                val items = List(2) { localItem(Uri.fromFile(file), "Тишина", it) }
                assertNotEquals(items[0].mediaId, items[1].mediaId)
                controller.repeatMode = Player.REPEAT_MODE_OFF
                controller.shuffleModeEnabled = false
                controller.setMediaItems(items)
                controller.prepare()
                controller.play()
            }
            ui.waitUntil(10000) { ui.runOnUiThread { controller.isPlaying && controller.currentPosition > 20 } }
            ui.runOnUiThread {
                controller.pause()
                controller.seekToNextMediaItem()
            }
            ui.waitUntil(5000) { ui.runOnUiThread { controller.currentMediaItemIndex == 1 && !controller.playWhenReady && controller.hasPreviousMediaItem() } }
            ui.runOnUiThread { controller.seekToPreviousMediaItem() }
            ui.waitUntil(5000) { ui.runOnUiThread { controller.currentMediaItemIndex == 0 } }
            ui.runOnUiThread { controller.seekTo(1, 1500) }
            ui.waitUntil(5000) { ui.runOnUiThread { controller.currentMediaItemIndex == 1 && controller.currentPosition == 1500L } }
            ui.runOnUiThread { controller.play() }
            ui.waitUntil(10000) { ui.runOnUiThread { controller.playbackState == Player.STATE_ENDED } }
            ui.runOnUiThread { assertEquals(1, controller.currentMediaItemIndex) }
            ui.onNodeWithText("Тишина").performClick()
            ui.onNodeWithContentDescription("Слушать").performClick()
            ui.waitUntil(5000) { ui.runOnUiThread { controller.isPlaying && controller.currentMediaItemIndex == 0 } }
            ui.runOnUiThread { controller.pause() }
        } finally {
            ui.runOnUiThread {
                controller.stop()
                controller.clearMediaItems()
                controller.release()
            }
            file.delete()
        }
    }
}
