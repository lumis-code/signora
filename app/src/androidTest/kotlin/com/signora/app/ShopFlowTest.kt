package com.signora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.domain.progress.LessonRun
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Магазин на устройстве: покупка заморозки, лимит 2, покупка и надевание рамки,
 * сохранение после перезапуска. XP начисляем записью в журнал (как после уроков).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ShopFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp

    @Before
    fun seed(): Unit = runBlocking {
        app.container.resetAll()
        app.container.profile.update { it.copy(onboardingCompleted = true) }
        val t = System.currentTimeMillis()
        app.container.attemptLog.finishLesson(LessonRun("alphabet-01", "rsl", t - 120_000, t - 60_000, 520, 2, 2))
        Unit
    }

    private fun waitText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
        compose.waitForIdle()
    }

    private fun click(text: String) {
        waitText(text)
        val node = compose.onAllNodesWithText(text, substring = true).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    @Test
    fun buyFreezesUpToLimitAndEquipFrame() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntilAtLeastOneExists(hasContentDescription("Открыть магазин", substring = true), 10_000)
            compose.onNodeWithContentDescription("Открыть магазин", substring = true).performClick()
            waitText("можно потратить")
            waitText("В запасе нет ни одной")

            click("Купить за 200 XP")
            waitText("Купить «Заморозка серии»?")
            click("Да, купить")
            click("Хорошо")
            waitText("В запасе: 1 из 2")

            click("Купить за 200 XP")
            click("Да, купить")
            click("Хорошо")
            waitText("Запас полный")

            // Осталось 120 XP: рамка за 100 доступна, золотая за 200 — нет.
            scrollTo("Золотая рамка")
            waitText("не хватает 80")
            scrollTo("Коралловая рамка")
            click("Купить за 100 XP")
            click("Да, купить")
            click("Хорошо")
            click("Надеть")
            waitText("Надето")
        }
        val w = runBlocking { app.container.economy.wallet.first() }
        assertEquals(500, w.spentXp)
        assertEquals(20, w.balance)
        assertEquals(2, w.freezes)

        // Перезапуск: всё на месте.
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntilAtLeastOneExists(hasContentDescription("Открыть магазин", substring = true), 10_000)
            compose.onNodeWithContentDescription("Открыть магазин", substring = true).performClick()
            waitText("Запас полный")
            scrollTo("Коралловая рамка")
            waitText("Надето")
        }
    }
}
