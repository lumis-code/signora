package com.signora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.domain.achievements.AchievementCatalog
import com.signora.app.domain.locale.AppLocale
import com.signora.app.domain.progress.LessonRun
import com.signora.app.ui.achievements.AchievementBadge
import com.signora.app.ui.achievements.AchievementUnlockedDialog
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Медали и уведомление рисуются в светлой и тёмной теме. */
@RunWith(AndroidJUnit4::class)
class AchievementThemeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun unlockedDialogInLightAndDark() {
        var mode by androidx.compose.runtime.mutableStateOf(ThemeMode.LIGHT)
        val def = AchievementCatalog.byId("first_steps")!!
        compose.setContent {
            SignifyTheme(mode) {
                AchievementBadge(def, unlocked = false, progress = 0.4f)
                AchievementUnlockedDialog(def) {}
            }
        }
        compose.onNodeWithText("+25 XP").assertExists()
        mode = ThemeMode.DARK
        compose.waitForIdle()
        compose.onNodeWithText("+25 XP").assertExists()
    }
}

/**
 * Путь ученика на устройстве: после первого урока — уведомление о достижениях на главной
 * (очередью), затем экран «Достижения» с прогрессом.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AchievementsFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp

    private fun waitText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    private fun click(text: String) { waitText(text); compose.onNodeWithText(text, substring = true).performClick(); compose.waitForIdle() }

    @Test
    fun queuedNotificationsThenAchievementsScreen() {
        runBlocking {
            app.container.resetAll()
            app.container.appLocale.preset(AppLocale.RU)
            app.container.profile.update { it.copy(onboardingCompleted = true) }
            val t = System.currentTimeMillis()
            // Первое прохождение уровня 1: по новым правилам открывается только «Первые шаги»
            // (одно проверенное задание — не «идеальный урок», дневная цель не выполнена).
            app.container.attemptLog.finishLesson(LessonRun("alphabet-01", "rsl", t - 120_000, t - 60_000, 30, 1, 1))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            // Три уведомления по очереди (открываются при запуске).
            waitText("Новое достижение!")
            waitText("Первые шаги")
            click("Отлично")
            assertTrue(runBlocking { app.container.achievements.unnoticed.first().isEmpty() })
            click("Прогресс")
            click("Достижения")
            waitText("1 из 20")
            waitText("+25 XP за достижения")
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Первые пять"))
            waitText("1 из 5")
        }
        // Награда пришла в баланс: 30 за урок + 25 за достижение.
        assertEquals(55, runBlocking { app.container.economy.wallet.first().balance })
    }
}
