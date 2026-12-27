package ru.combogame.yamusicx

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class GlassNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun dragChoosesOnReleaseAndCancelsOutside() {
        ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Без аккаунта").performClick()
        val home = ui.onNodeWithContentDescription("Главная")
        val search = ui.onNodeWithContentDescription("Поиск")
        val wave = ui.onNodeWithContentDescription("Моя волна")
        val distance = wave.fetchSemanticsNode().boundsInRoot.center - search.fetchSemanticsNode().boundsInRoot.center
        fun holdAndMove() {
            search.performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                moveTo(center)
                moveBy(distance, 120)
            }
        }

        home.assertIsSelected()
        holdAndMove()
        home.assertIsSelected()
        search.performTouchInput { cancel() }
        home.assertIsSelected()
        holdAndMove()
        search.performTouchInput { moveBy(Offset(0f, -height * 1.5f), 120); up() }
        home.assertIsSelected()
        holdAndMove()
        search.performTouchInput { up() }
        wave.assertIsSelected()
        home.performTouchInput { click() }
        home.assertIsSelected()
        wave.performClick().assertIsSelected()
    }
}
