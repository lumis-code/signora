package com.signora.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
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
import com.signora.app.domain.progress.LessonRun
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
 * Глава 2 «Первые слова» на устройстве (ТЗ «Глава 2», раздел 6):
 * до «А, Б, В» уровень закрыт; после — уровень 1 проходится целиком: «Новый жест» → вопросы
 * («Что за жест?», «Найди жест») → «Соедини пары» (с намеренной ошибкой, она возвращается позже)
 * и «Верно или нет» → камера → итог с бонусом x2 XP; повтор уровня даёт 0 XP.
 * Видео пока нет — отвечаем по подсказкам на заглушке.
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

    private fun clickTag(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), 10_000)
        val node = compose.onAllNodes(hasTestTag(tag))[0]
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    /** Текст первого узла, который содержит [part]. */
    private fun textWith(part: String): String = compose.onAllNodes(hasText(part, substring = true)).fetchSemanticsNodes()
        .firstNotNullOf { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }

    /** Слово в «ёлочках»: «Подсказка…: это «Привет»» → Привет. */
    private fun quoted(text: String) = text.substringAfterLast("«").substringBefore("»")

    private fun closeAchievementPopups() {
        repeat(5) { if (exists("Новое достижение!")) click("Отлично") }
    }

    /** Слова уровня 1 главы 2: id → слово. */
    private val level1 = mapOf("greet_privet" to "Привет", "greet_poka" to "Пока", "resp_horosho" to "Хорошо")

    private val shots = mutableSetOf<String>()
    private fun once(name: String) { if (name !in shots) { shot(name); shots += name } }

    /**
     * Пройти открытый урок до итога, отвечая по подсказкам.
     * [mistakeInMatch] — в первой «Соедини пары» сначала соединить неверную пару.
     * Возвращает, какие задания встретились (по порядку).
     */
    private fun playLesson(mistakeInMatch: Boolean): List<String> {
        val seen = mutableListOf<String>()
        var mistakeDone = !mistakeInMatch
        repeat(120) {
            compose.waitForIdle()
            Thread.sleep(300)
            when {
                exists("пройден!", substring = true) -> return seen
                // Ответ дан — экран с результатом ответа.
                exists("Верно!") || exists("Пока неверно") -> click("Продолжить")
                exists("Новый жест") -> { seen += "intro"; once("a_word"); click("Далее") }
                exists("Что означает этот жест?") -> {
                    seen += "recognize"; once("b_recognize")
                    click(quoted(textWith("Подсказка, пока нет видео")))
                }
                exists("Какой жест означает", substring = true) -> {
                    seen += "choose"; once("c_choose")
                    val n = textWith("верный — вариант").substringAfterLast(" ").trim()
                    click("Вариант $n")
                }
                exists("Соедини пары") -> {
                    seen += "match"; once("d_match")
                    if (!mistakeDone) {
                        // Намеренная ошибка: «Привет» ↔ «Пока».
                        clickTag("match_video_greet_privet")
                        clickTag("match_word_Пока")
                        mistakeDone = true
                    }
                    level1.forEach { (id, word) ->
                        clickTag("match_video_$id")
                        clickTag("match_word_$word")
                    }
                }
                exists("Это жест «", substring = true) -> {
                    seen += "true_false"; once("e_true_false")
                    val shown = quoted(textWith("Это жест «"))
                    val answer = quoted(textWith("Подсказка, пока нет видео"))
                    click(if (shown == answer) "Да" else "Нет")
                }
                exists("Проверка жеста пока недоступна") -> {
                    seen += "practice"; once("f_camera")
                    click("Дальше")
                }
                else -> error("непонятный экран")
            }
        }
        error("урок не закончился")
    }

    private fun openWordsLevel1() {
        click("Курс")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Приветствие"))
        compose.onNode(hasContentDescription("Приветствие", substring = true)).performClick()
        waitText("Уровень 1")
    }

    @Test
    fun beforeAbvChapter2IsLocked() {
        ActivityScenario.launch(MainActivity::class.java).use {
            closeAchievementPopups()
            openWordsLevel1()
            waitText("Пока закрыто")
            waitText("Откроется после уровня «А, Б, В»")
            assertFalse(exists("Начать"))
            shot("0_locked")
        }
    }

    @Test
    fun afterAbvLevel1WithMatchMistakeThenReplayGivesNoXp() {
        val t = System.currentTimeMillis()
        runBlocking { app.container.attemptLog.finishLesson(LessonRun("alphabet-01", "rsl", t - 120_000, t - 60_000, 30, 1, 1)) }
        var xpAfterFirst = 0
        ActivityScenario.launch(MainActivity::class.java).use {
            closeAchievementPopups()
            openWordsLevel1()
            waitText("Бонус x2 XP")
            click("Начать")

            val seen = playLesson(mistakeInMatch = true)
            // Этапы по ТЗ: 3 карточки, 3 «Что за жест?», 2 «Найди жест», пары (ошибка → ещё раз),
            // 2 «Верно или нет», 3 камеры.
            assertEquals(3, seen.count { it == "intro" })
            assertEquals(3, seen.count { it == "recognize" })
            assertEquals(2, seen.count { it == "choose" })
            assertEquals(2, seen.count { it == "match" })
            assertEquals(2, seen.count { it == "true_false" })
            assertEquals(3, seen.count { it == "practice" })
            // Ошибка вернулась не сразу, а через несколько заданий.
            val at = seen.indices.filter { seen[it] == "match" }
            assertTrue(at[1] - at[0] >= 3)

            waitText("Уровень 1 пройден!")
            waitText("Бонус x2 XP")
            shot("g_result")
            click("Продолжить")
            closeAchievementPopups()
            waitText("Пройти ещё раз")
            xpAfterFirst = runBlocking { app.container.attemptLog.summary("rsl").first().totalXp }
            assertTrue(xpAfterFirst > 30)

            click("Пройти ещё раз")
            playLesson(mistakeInMatch = false)
            waitText("+0 XP")
        }
        val summary = runBlocking { app.container.attemptLog.summary("rsl").first() }
        assertTrue("words-01" in summary.completedLessonIds)
        // Повтор ничего не добавил; ни один жест не засчитан без проверки.
        assertEquals(xpAfterFirst, summary.totalXp)
        assertTrue(summary.practisedSignIds.isEmpty() && summary.aiVerifiedSignIds.isEmpty())
    }
}
