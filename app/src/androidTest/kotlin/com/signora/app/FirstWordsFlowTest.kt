package com.signora.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.domain.locale.AppLocale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Глава 2 «Первые слова» на устройстве: карта курса → уровень 1 → для каждого слова
 * «Новый жест» → «Покажите жест» (камера, проверка пока недоступна) → итог;
 * повтор уровня даёт 0 XP. Вопросов с вариантами ответа в главе нет.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FirstWordsFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp

    @Before
    fun fresh() {
        runBlocking {
            app.container.resetAll()
            app.container.appLocale.preset(AppLocale.RU)
            app.container.profile.update { it.copy(onboardingCompleted = true) }
        }
    }

    /** Снимок экрана для просмотра глазами (если передан аргумент screenshots=<префикс>). */
    private fun shot(name: String) {
        val prefix = InstrumentationRegistry.getArguments().getString("screenshots") ?: return
        compose.waitForIdle()
        Thread.sleep(400)
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/Download/${prefix}_$name.png").close()
        Thread.sleep(600)
    }

    private fun exists(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String, substring: Boolean = false) =
        compose.waitUntilAtLeastOneExists(hasText(text, substring = substring), 10_000)

    private fun click(text: String) {
        waitText(text)
        Thread.sleep(250)
        val node = compose.onAllNodesWithText(text)[0]
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private val shots = mutableSetOf<String>()

    /** Пройти открытый урок до итога. Возвращает слова с экранов камеры, по порядку. */
    private fun playLesson(): List<String> {
        val practised = mutableListOf<String>()
        repeat(80) {
            compose.waitForIdle()
            Thread.sleep(300)
            // Никаких вопросов с вариантами в главе.
            assertFalse(exists("Выбери слово") || exists("Какое слово подходит?") || exists("Соедини пары"))
            when {
                exists("пройден!", substring = true) -> return practised
                exists("Проверка жеста пока недоступна") -> {
                    val title = compose.onAllNodes(hasText("Покажите жест: ", substring = true)).fetchSemanticsNodes()
                        .firstNotNullOf { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
                    practised += title.removePrefix("Покажите жест: ")
                    if ("camera" !in shots) { shot("b_camera"); shots += "camera" }
                    click("Дальше")
                }
                exists("Далее") -> {
                    if ("word" !in shots) { shot("a_word"); shots += "word" }
                    click("Далее")
                }
                else -> error("непонятный экран")
            }
        }
        error("урок не закончился")
    }

    @Test
    fun level1OfFirstWordsLearnThenPractiseEachSignThenReplayGivesNoXp() {
        var xpAfterFirst = 0
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Курс")
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Местоимения"))
            compose.onNode(hasContentDescription("Местоимения", substring = true)).performClick()
            waitText("Уровень 1")
            click("Начать")

            // «Новый жест»: слово крупно, пустое место для видео, «Далее». Без объяснений.
            waitText("Новый жест")
            waitText("Я")
            waitText("Далее")
            assertFalse(exists("Обучающее видео скоро появится") || exists("Так человек говорит о самом себе."))

            val practised = playLesson()
            // Каждое новое слово вело к практике жеста.
            assertEquals(listOf("Я", "Ты", "Он", "Она"), practised)
            waitText("Уровень 1 пройден!")
            waitText("Новых жестов")
            waitText("Проверка жестов пока недоступна", substring = true)
            shot("c_result")
            click("Продолжить")
            waitText("Пройти ещё раз")
            xpAfterFirst = runBlocking { app.container.attemptLog.summary("rsl").first().totalXp }
            assertTrue(xpAfterFirst > 0)

            click("Пройти ещё раз")
            playLesson()
            waitText("+0 XP")
        }
        val summary = runBlocking { app.container.attemptLog.summary("rsl").first() }
        assertTrue("words-01" in summary.completedLessonIds)
        // Повтор ничего не добавил; ни один жест не засчитан без проверки.
        assertEquals(xpAfterFirst, summary.totalXp)
        assertTrue(summary.practisedSignIds.isEmpty() && summary.aiVerifiedSignIds.isEmpty())
        // Глава 1 не тронута.
        assertTrue(summary.completedLessonIds.none { it.startsWith("alphabet") })
    }
}
