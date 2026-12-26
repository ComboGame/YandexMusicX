package ru.combogame.yamusicx

import android.content.ComponentName
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.combogame.yamusicx.playback.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

class ColdStartTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    // For the full queue check, run this method in separate emulator processes
    // with -e coldPhase seed, paused, autoplay, empty (in that order).
    @Test fun startupAndQueue() {
        val phase=InstrumentationRegistry.getArguments().getString("coldPhase")
        val app=ui.activity.application
        val prefs=app.getSharedPreferences("appearance",0)
        val oldStart=prefs.getInt("start",0)
        val storage=app.getSharedPreferences("local_queue",0)
        val folder=File(app.filesDir,"offline/startup-test")
        val audio=File(folder,"silence.wav")
        if(phase==null) {
            prefs.edit().putInt("start",3).apply()
            ui.activityRule.scenario.recreate()
        }
        try {
            ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Без аккаунта").performClick()
            if(phase!="seed") {
                ui.onNodeWithContentDescription("Библиотека").assertIsSelected()
                ui.onNodeWithText("Выбрать файлы").assertExists()
            }
            if(phase==null) return
            val future=ui.runOnUiThread {
                MediaController.Builder(app,SessionToken(app,ComponentName(app,PlaybackService::class.java))).buildAsync()
            }
            val player=future.get(10,TimeUnit.SECONDS)
            try {
                when(phase) {
                    "seed" -> {
                        folder.mkdirs()
                        val size=480000
                        val wav=ByteBuffer.allocate(44+size).order(ByteOrder.LITTLE_ENDIAN)
                        wav.put("RIFF".toByteArray()).putInt(size+36).put("WAVEfmt ".toByteArray())
                            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
                            .putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
                        audio.writeBytes(wav.array())
                        val uri=FileProvider.getUriForFile(app,app.packageName+".offline",audio)
                        prefs.edit().putInt("start",3).putBoolean("autoplay",false).putBoolean("keepQueue",true).commit()
                        ui.runOnUiThread {
                            player.pause()
                            player.setMediaItems(List(2) { localItem(uri,"Quiet $it",it) },1,3700)
                            player.prepare()
                        }
                        ui.waitUntil(10000) { storage.getInt("index",-1)==1 && storage.getLong("position",0)==3700L }
                        storage.edit().commit()
                    }
                    "paused","autoplay" -> {
                        ui.waitUntil(10000) { ui.runOnUiThread { player.playbackState==Player.STATE_READY } }
                        ui.runOnUiThread {
                            assertEquals(2,player.mediaItemCount)
                            assertEquals(1,player.currentMediaItemIndex)
                            assertEquals(phase=="autoplay",player.playWhenReady)
                            if(phase=="paused") assertEquals(3700L,player.currentPosition)
                        }
                        if(phase=="paused") prefs.edit().putBoolean("autoplay",true).commit()
                        else {
                            ui.waitUntil(5000) { ui.runOnUiThread { player.isPlaying && player.currentPosition>3850 } }
                            prefs.edit().putBoolean("keepQueue",false).putBoolean("autoplay",false).commit()
                            ui.waitUntil(5000) { !storage.contains("items") }
                            storage.edit().commit()
                        }
                    }
                    "empty" -> {
                        ui.runOnUiThread { assertEquals(0,player.mediaItemCount) }
                        assertFalse(storage.contains("items"))
                        prefs.edit().putInt("start",0).putBoolean("keepQueue",true).commit()
                        audio.delete()
                        folder.delete()
                    }
                    else -> error("Unknown coldPhase")
                }
            } finally { ui.runOnUiThread { player.release() } }
        } finally {
            if(phase==null) prefs.edit().putInt("start",oldStart).apply()
        }
    }
}
