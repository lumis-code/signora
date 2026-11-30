package com.signora.app.ui.home

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.ProgressSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OverviewTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())

    /** Как в приложении сейчас: файлы уроков; уровень 1 (alphabet-01) — единственный уровень с материалом. */
    private val available = (File("src/main/assets/mock/lessons").listFiles().orEmpty().map { it.nameWithoutExtension } +
        "alphabet-01").toSet()

    /** Материал есть только для «А» (урок Акботы). */
    private val signs = setOf("letter_a")

    @Test
    fun `уровень 1 - следующий, уровни без материала - готовятся`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(todayMinutes = 5), signs)
        val alphabet = o.modules.first().lessons
        assertEquals(LessonStatus.Next, alphabet[0].status)
        assertTrue(alphabet.drop(1).all { it.status == LessonStatus.ComingSoon })
        assertEquals("alphabet-01", o.nextLesson?.id)
        // Глава 2 — настоящая, главы 3–8 — заглушки.
        assertFalse(o.modules[1].stub)
        assertTrue(o.modules.drop(2).all { it.stub })
        assertEquals(0.5f, o.dailyProgress)
    }

    @Test
    fun `урок уровня 1 пройден - уровень пройден целиком`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = setOf("alphabet-01")), signs)
        assertEquals(LessonStatus.Done, o.modules.first().lessons[0].status)
        assertEquals(1, o.modules.first().doneCount)
        assertEquals(null, o.nextLesson)
    }

    @Test
    fun `материал и тренировка - разные признаки буквы`() {
        val o = HomeViewModel.overview(
            UserProfile(), course, available,
            ProgressSummary(practisedSignIds = setOf("letter_a")), signs,
        )
        val levels = o.modules.first().lessons
        assertEquals(11, levels.size)
        assertEquals(listOf(true, false, false), levels[0].letters.map { it.ready })
        assertEquals(listOf(true, false, false), levels[0].letters.map { it.practised })
        assertEquals(1, levels[0].lettersReady)
        assertTrue(levels[0].partial)
        // Уровень не пройден, хотя «А» тренировалась: урок уровня ещё не закончен.
        assertFalse(levels[0].status == LessonStatus.Done)
        assertTrue(levels.drop(1).all { l -> l.letters.none { it.ready } })
    }

    @Test
    fun `старые уроки всех букв уровня - уровень пройден`() {
        val legacy = course.modules.first().lessons[1].letters.map { it.legacyLessonId }.toSet()
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = legacy), signs)
        assertEquals(LessonStatus.Done, o.modules.first().lessons[1].status)
        // Одна старая буква уровень не проходит.
        val one = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = setOf(legacy.first())), signs)
        assertEquals(LessonStatus.ComingSoon, one.modules.first().lessons[1].status)
    }
}
