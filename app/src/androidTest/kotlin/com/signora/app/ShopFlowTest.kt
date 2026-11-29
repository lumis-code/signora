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
        app.container.appLocale.preset(com.signora.app.domain.locale.AppLocale.RU)
        app.container.profile.update { it.copy(onboardingCompleted = true) }
        val t = System.currentTimeMillis()
        // 520 XP за демо-урок: из достижений откроются только «Первая награда» (+25) и «Собиратель опыта» (+75).
        app.container.attemptLog.finishLesson(LessonRun("alphabet-02", "rsl", t - 120_000, t - 60_000, 520, 0, 0))
        val unlocked = app.container.achievements.evaluate()
        assertEquals(setOf("xp_100", "xp_500"), unlocked.map { it.id }.toSet())
        // Уведомления уже «показаны», чтобы диалог не закрывал магазин в этом тесте.
        app.container.achievements.markNoticed(unlocked.map { it.id })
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

            // Баланс 620 (520 за урок + 100 за достижения), после двух заморозок — 220:
            // тема «Ночь» за 500 недоступна, рамка за 100 — доступна.
            scrollTo("Ночь")
            waitText("не хватает 280")
            scrollTo("Коралловая рамка")
            click("Купить за 100 XP")
            click("Да, купить")
            click("Хорошо")
            click("Надеть")
            waitText("Надето")
        }
        val w = runBlocking { app.container.economy.wallet.first() }
        assertEquals(500, w.spentXp)
        assertEquals(620, w.earnedXp)
        assertEquals(120, w.balance)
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
