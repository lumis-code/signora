package com.signora.app.ui.home

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.model.LetterLessonTemplate
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.ProgressSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OverviewTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())

    /** Как в приложении: файлы уроков + уроки всех 33 букв по шаблону. */
    private val available = (File("src/main/assets/mock/lessons").listFiles().orEmpty().map { it.nameWithoutExtension } +
        "alphabet-01").toSet() + LetterLessonTemplate.lessonIds(course)
    private val letterIds = LetterLessonTemplate.lessonIds(course)

    /** В настоящем файле урока «А» есть только жест «А». */
    private val signs = mapOf("alphabet-01" to setOf("letter_a"))

    @Test
    fun `все 11 уровней открыты, первый - следующий`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(todayMinutes = 5))
        val alphabet = o.modules.first().lessons
        assertEquals(LessonStatus.Next, alphabet[0].status)
        assertTrue(alphabet.drop(1).all { it.status == LessonStatus.Available })
        assertEquals("alphabet-level-01", o.nextLesson?.id)
        assertTrue(o.modules.drop(1).all { it.stub })
        assertEquals(0.5f, o.dailyProgress)
    }

    @Test
    fun `после буквы А уровень 1 не пройден, 1 из 3`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = setOf("alphabet-01")))
        val l1 = o.modules.first().lessons[0]
        assertEquals(LessonStatus.Next, l1.status)
        assertEquals(1, l1.lettersDone)
        assertEquals(listOf(true, false, false), l1.letters.map { it.completed })
        assertEquals("Б", l1.nextLetter?.char)
        assertEquals(0, o.modules.first().doneCount)
    }

    @Test
    fun `уровень пройден, когда пройдены все три буквы`() {
        val l1ids = course.modules.first().lessons[0].letters.map { it.lessonId }.toSet()
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = l1ids))
        assertEquals(LessonStatus.Done, o.modules.first().lessons[0].status)
        assertEquals(LessonStatus.Next, o.modules.first().lessons[1].status)
        assertEquals(1, o.modules.first().doneCount)
    }

    @Test
    fun `пройденность и наличие материала - разные признаки`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(), signs)
        val levels = o.modules.first().lessons
        assertEquals(11, levels.size)
        // Материал (видео носителя) есть только у «А»; ничего ещё не пройдено.
        assertEquals(listOf(true, false, false), levels[0].letters.map { it.ready })
        assertTrue(levels[0].letters.none { it.completed })
        assertTrue(levels[0].partial)
        assertTrue(levels.drop(1).all { l -> l.letters.none { it.ready } })
        // У каждой буквы свой урок.
        assertEquals(33, levels.flatMap { it.letters }.map { it.lessonId }.toSet().size)
    }

    @Test
    fun `буква по шаблону пройдена, но материал всё ещё не готов`() {
        val b = course.modules.first().lessons[0].letters[1].lessonId
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = setOf(b)), signs)
        val letter = o.modules.first().lessons[0].letters[1]
        assertTrue(letter.completed)
        assertFalse(letter.ready)
    }

    @Test
    fun `всё пройдено - следующего урока нет`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = letterIds))
        assertEquals(null, o.nextLesson)
        assertEquals(11, o.modules.first().doneCount)
    }
}
