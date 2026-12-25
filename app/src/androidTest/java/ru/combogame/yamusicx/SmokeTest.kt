package ru.combogame.yamusicx

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import ru.combogame.yamusicx.playback.AudioBridge
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun nativeContract() {
        assertTrue(AudioBridge.selfTest())
    }

    @Test fun swipesOpenAndClose() {
        ui.onNodeWithText("Красная орбита").performTouchInput {
            swipe(center, center - androidx.compose.ui.geometry.Offset(0f, 450f), 400)
        }
        ui.onNodeWithContentDescription("Свернуть").assertIsDisplayed()
        ui.onNodeWithText("Тестовая подборка").performTouchInput {
            swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 450f), 400)
        }
        ui.onNodeWithContentDescription("Свернуть").assertDoesNotExist()
    }

    @Test fun keepsCoverAcrossBackAndRecreation() {
        ui.onNodeWithText("Красная орбита").performClick()
        ui.onNodeWithContentDescription("Следующий пример").performClick()
        ui.onNodeWithText("Северный склон").assertIsDisplayed()
        ui.onNodeWithContentDescription("Свернуть").performClick()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Северный склон").performClick()
        ui.onNodeWithText("До рассвета").assertIsDisplayed()
        ui.onNodeWithContentDescription("Предыдущий пример").performClick()
        ui.onNodeWithText("Затмение").assertIsDisplayed()
    }
}

