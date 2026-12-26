package ru.combogame.yamusicx

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import ru.combogame.yamusicx.playback.AudioBridge
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @org.junit.Before fun enterLocalMode() {
        ui.waitUntil(16000) { ui.onAllNodesWithText("Без аккаунта").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Моя волна").assertDoesNotExist()
        ui.onNodeWithText("Без аккаунта").performClick()
    }

    @Test fun searchAndMixStayInNativeTabs() {
        ui.onNodeWithContentDescription("Поиск").performClick()
        ui.onNode(hasSetTextAction()).assertIsDisplayed()
        ui.onNodeWithContentDescription("Моя волна").performClick()
        ui.onNodeWithText("Моя волна").assertIsDisplayed()
        ui.onNodeWithContentDescription("Настроить волну").performClick()
        ui.onNodeWithText("Настроить волну").assertIsDisplayed()
    }

    @Test fun waveLaunchAndMoodPreview() {
        ui.onNodeWithText("Слушать").performClick()
        ui.onNodeWithContentDescription("Моя волна").assertIsSelected()
        ui.onNodeWithText("Энергично").performScrollTo().performClick()
        ui.onNode(hasText("Энергично") and isSelected()).assertIsDisplayed()
        ui.onNodeWithText("Спокойно").performClick()
        ui.onNode(hasText("Спокойно") and isSelected()).assertIsDisplayed()
        ui.onNodeWithText("Занятия").performClick()
        ui.onNodeWithText("Тренировка").performScrollTo().performClick()
        ui.onNode(hasText("Тренировка") and isSelected()).assertExists()
        ui.onNodeWithText("Жанры").performClick()
        ui.onNodeWithText("Рок").performScrollTo().performClick()
        ui.onNode(hasText("Рок") and isSelected()).assertExists()
        ui.onNodeWithContentDescription("Главная").performClick()
        ui.onNodeWithText("Моя волна").assertIsDisplayed()
    }

    @Test fun demoSession() {
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithText("Тестовый вход").assertDoesNotExist()
        ui.onNodeWithText("Для разработчиков").performScrollTo().performClick()
        if (ui.onAllNodesWithText("Выйти").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithText("Выйти").performScrollTo().performClick()
        }
        ui.onNodeWithText("Тестовый вход").performScrollTo().performClick()
        ui.onNodeWithText("Отмена").performClick()
        ui.onNodeWithText("Тестовый вход").performScrollTo().performClick()
        ui.onNodeWithText("Войти").performClick()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Выйти").performScrollTo().performClick()
        ui.onNodeWithText("Тестовый вход").performScrollTo().assertIsDisplayed()
    }

    @Test fun waveIsFirst() {
        ui.onNodeWithText("Моя волна").assertIsDisplayed()
        ui.onNodeWithText("Выбрать файлы").assertDoesNotExist()
        ui.onNodeWithText("Обзор").performClick()
        ui.onNodeWithText("Популярное в Яндекс Музыке").assertIsDisplayed()
        ui.onNodeWithContentDescription("Библиотека").performClick()
        ui.onNodeWithText("Выбрать файлы").assertIsDisplayed()
    }

    @Test fun settingsSearchShowsControls() {
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        val field=ui.onNode(hasSetTextAction())
        field.performTextInput("масштаб")
        ui.onNodeWithContentDescription("Масштаб текста").assertExists()
        ui.onNodeWithText("Анимация волны").assertDoesNotExist()
        field.performTextReplacement("автозапуск")
        val keep=ui.onNodeWithText("Сохранять очередь")
        keep.assertIsOn().performClick()
        ui.onNodeWithText("Автозапуск при восстановлении очереди").assertDoesNotExist()
        keep.assertIsOff().performClick()
        ui.onNodeWithText("Автозапуск при восстановлении очереди").assertIsOff()
        field.performTextReplacement("кеш обложек")
        ui.onNodeWithText("Управление файлами").assertExists()
        field.performTextReplacement("qqqqq")
        ui.onNodeWithText("Настройки не найдены").assertExists()
    }

    @Test fun tabsAndFontsSurviveRecreation() {
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        ui.onNodeWithText("Нижняя панель").performScrollTo().performClick()
        if(ui.onAllNodesWithContentDescription("Главная").fetchSemanticsNodes().isNotEmpty())
            ui.onNodeWithContentDescription("Вкладка Главная").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Главная").assertDoesNotExist()
        ui.onNodeWithContentDescription("Библиотека выше").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Внешний вид").performClick()
        ui.onNodeWithText("Системный").performClick()
        ui.onNodeWithText("Сердце").performScrollTo().performClick()
        ui.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(135f) }
        ui.activityRule.scenario.recreate()
        ui.onNodeWithContentDescription("Главная").assertDoesNotExist()
        ui.onNodeWithText("Масштаб · 135%").performScrollTo().assertExists()
        ui.onNodeWithText("Сердце").performScrollTo().assertIsSelected()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Общие").performClick()
        ui.onNodeWithText("Сбросить настройки интерфейса").performScrollTo().performClick()
        ui.onNodeWithText("Сбросить").performClick()
        ui.onNodeWithContentDescription("Главная").assertExists()
    }

    @Test fun settingsKeepTabsAndAllowReturning() {
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        ui.onNodeWithText("Нижняя панель").performClick()
        ui.onNodeWithText("Плавающая").assertIsDisplayed()
        ui.onNodeWithText("Закреплённая").performClick()
        ui.onNodeWithText("Плавающая").performClick()
        ui.onNodeWithText("Стекло").performClick()
        ui.onNodeWithText("Размытие").performClick()
        ui.onNodeWithContentDescription("Главная").performClick()
        ui.onNodeWithText("Моя волна").assertIsDisplayed()
    }

    @Test fun uncensoredDefaultsOnAndPersists() {
        val prefs = ui.activity.getSharedPreferences("originals",0)
        ui.onNodeWithContentDescription("Профиль").performClick()
        ui.onNodeWithContentDescription("Настройки").performClick()
        ui.onNodeWithText("Воспроизведение и звук").performClick()
        ui.onNodeWithText("Выбрать папку оригиналов").assertIsDisplayed()
        ui.onNode(isToggleable()).assertIsOn()
        ui.onNodeWithText("Без цензуры").performClick()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Воспроизведение и звук").performClick()
        ui.onNode(isToggleable()).assertIsOff()
        ui.onNodeWithText("Без цензуры").performClick()
        ui.onNode(isToggleable()).assertIsOn()
        assertTrue(prefs.getBoolean("enabled",false))
    }

    @Test fun nativeContract() {
        assertTrue(AudioBridge.selfTest())
    }

    @Test fun swipesOpenAndClose() {
        ui.onNodeWithContentDescription("Библиотека").performClick()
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
        ui.onNodeWithContentDescription("Библиотека").performClick()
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
