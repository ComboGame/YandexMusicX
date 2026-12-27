package ru.combogame.yamusicx

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.screens.*
import ru.combogame.yamusicx.ui.theme.*

class ArtistNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun restoredQueueOpensSelectedArtistAndReturnsFromAlbum() {
        val first = Section("artist","30","Two, Together","Исполнитель",null)
        val second = first.copy(id="31",name="Guest")
        val song = Song("19","Test","Two, Together, Guest",artistId=first.id,credits=listOf(first,second))
        val row = queueRow(remoteItem(song,"Test"))!!
        val restored = restoreRow(row,0).asSong()!!
        assertEquals(song,restored)
        ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Без аккаунта").performClick()
        lateinit var music: MusicUi
        ui.runOnUiThread {
            val look = Appearance(ui.activity).apply { scale=135 }
            music = MusicUi(LibraryModel(),LocalPlayer(),look,ViewModelProvider(ui.activity)[OfflineModel::class.java],{}, {})
            music.openArtist(restored)
            ui.activity.setContent {
                Oled(look) {
                    ArtistPicker(music)
                    music.detail?.let { artist ->
                        Column { ArtistHero(music,artist,321L,listOf(song),rememberLazyListState()) }
                    }
                }
            }
        }
        ui.onNodeWithText(first.name).assertIsDisplayed()
        ui.onNodeWithText(second.name).performClick()
        ui.onNodeWithText("Выберите исполнителя").assertDoesNotExist()
        ui.onNodeWithText("321").assertIsDisplayed()
        ui.onNodeWithText("Слушать").assertHasClickAction()
        ui.onNodeWithContentDescription("Волна по исполнителю").assertHasClickAction()
        ui.onNodeWithText("Подписаться").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(second,music.detail)
            music.detail = Section("album","12","A","Guest",null)
            music.backDetail()
            assertEquals(second,music.detail)
            music.openArtist(song.copy(credits=listOf(first)))
            assertEquals(first,music.detail)
            assertNull(music.pendingArtists)
        }
    }
}
