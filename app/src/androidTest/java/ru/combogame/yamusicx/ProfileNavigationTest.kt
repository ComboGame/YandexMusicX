package ru.combogame.yamusicx

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.AccountCard
import ru.combogame.yamusicx.ui.screens.AccountPanel
import ru.combogame.yamusicx.ui.theme.*

class ProfileNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun accountOpensRetriesAndRequiresLogoutConfirmation() {
        var calls = 0
        var exits = 0
        ui.runOnUiThread {
            val look = Appearance(ui.activity)
            ui.activity.setContent {
                Oled(look) {
                    AccountPanel("123",signIn={ fail("Unexpected login") },load={ uid ->
                        assertEquals("123",uid)
                        if (++calls == 1) null else AccountCard("Алиса",null,true)
                    }) { exits++ }
                }
            }
        }
        ui.onNodeWithText("Не удалось обновить профиль").performClick()
        ui.onNodeWithText("Обновить профиль").performClick()
        ui.onNode(hasText("Алиса") and hasText("Яндекс Плюс") and hasClickAction()).assertExists()
        ui.onNodeWithText("Выйти на этом устройстве").performScrollTo().performClick()
        ui.onNodeWithText("Отмена").performClick()
        ui.runOnIdle { assertEquals(0,exits) }
        ui.onNodeWithText("Алиса").performClick()
        ui.onNodeWithText("Выйти на этом устройстве").performScrollTo().performClick()
        ui.onNodeWithText("Выйти").performClick()
        ui.runOnIdle {
            assertEquals(1,exits)
            assertEquals(2,calls)
        }
    }

    @Test fun storageHasQuotaCoverCacheAndFiles() {
        ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Без аккаунта").performClick()
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        ui.onNodeWithText("Хранилище").performScrollTo().performClick()
        ui.onNodeWithText("128 МБ").assertHasClickAction()
        ui.onNodeWithText("Кэш обложек",substring=true).assertExists()
        ui.onNodeWithText("Управление файлами").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Библиотека").assertIsSelected()
        ui.onNodeWithText("Офлайн Яндекс Музыки недоступен",substring=true).assertExists()
    }
}
