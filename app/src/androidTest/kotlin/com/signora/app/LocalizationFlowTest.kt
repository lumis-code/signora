package com.signora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.domain.locale.AppLocale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Язык интерфейса и изучаемый язык независимы:
 * смена языка интерфейса в онбординге обновляет экран и не меняет курс (РЖЯ);
 * ASL и BSL видны как «Скоро», выбрать их нельзя.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LocalizationFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp

    @Before
    fun freshStart() {
        runBlocking { app.container.resetAll() }
        app.container.appLocale.preset(AppLocale.RU)
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)

    private fun click(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    @Test
    fun switchInterfaceLanguageKeepsSignLanguage() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Начать")
            waitFor("Выбери язык приложения")
            click("English")
            // Тексты меняются на месте: экран не пересоздаётся, шаг онбординга тот же.
            waitFor("Choose your app language")
            click("Next")
            waitFor("What sign language would you like to learn?")
            waitFor("Russian Sign Language (RSL)")
            // ASL и BSL — «Скоро», нажать нельзя.
            compose.onNodeWithText("American Sign Language (ASL)").assertIsNotEnabled()
            compose.onNodeWithText("British Sign Language (BSL)").assertIsNotEnabled()
            click("Next")
            waitFor("Why are you learning sign language?")
        }
        assertEquals("rsl", runBlocking { app.container.profile.profile.first().languageCode })
        assertEquals(AppLocale.EN, app.container.appLocale.current())
        // Возвращаем русский для остальных тестов.
        app.container.appLocale.preset(AppLocale.RU)
    }
}
