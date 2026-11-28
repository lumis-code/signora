package com.signora.app.domain

import com.signora.app.data.content.ContentParser
import com.signora.app.data.reminder.Reminders
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.placement.PlacementTest
import com.signora.app.domain.plan.PlanGenerator
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.domain.profile.PlacementResult
import com.signora.app.domain.profile.ReminderTime
import com.signora.app.domain.profile.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

class OnboardingLogicTest {
    private val course: Course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val lessons: List<Lesson> =
        (File("src/main/assets/mock/lessons").listFiles().orEmpty().toList() + File("../content/lessons/alphabet-01.json"))
            .map { ContentParser.parseLesson(it.readText()) }
    private val available = lessons.map { it.id }.toSet()

    @Test
    fun `новичок начинает с первого урока алфавита`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, emptySet())
        assertEquals("alphabet", plan.startModule.id)
        assertEquals("alphabet-01", plan.nextLessonId)
        assertEquals(2, plan.lessonsPerDay)
    }

    @Test
    fun `после буквы А доступных уровней пока нет`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, setOf("alphabet-01"))
        assertEquals(null, plan.nextLessonId)
    }

    @Test
    fun `глава Алфавит это 33 уровня по одной букве`() {
        val alphabet = course.modules.first()
        assertEquals("Алфавит", alphabet.title)
        assertEquals(33, alphabet.lessons.size)
        assertEquals("Буква А", alphabet.lessons.first().title)
        assertEquals("Буква Я", alphabet.lessons.last().title)
        // Демо-уроки не входят в курс.
        assertTrue(course.demoLessonIds.none { id -> alphabet.lessons.any { it.id == id } })
    }

    @Test
    fun `урок старта из старого теста уровня без файла не ломает план`() {
        val profile = UserProfile(placement = PlacementResult("alphabet", "alphabet-05", 4, 5, 0))
        val plan = PlanGenerator.build(profile, course, available, emptySet())
        assertEquals("alphabet-01", plan.nextLessonId)
    }

    @Test
    fun `цель поднимает свои модули, заглушки в конце`() {
        val plan = PlanGenerator.build(UserProfile(goal = LearningGoal.WORK), course, available, emptySet())
        assertEquals("alphabet", plan.focusModules.first().id)
        assertEquals("numbers", plan.focusModules[1].id)
        assertTrue(plan.focusModules.drop(1).all { it.stub })
    }

    @Test
    fun `дневная цель задаёт число уроков`() {
        assertEquals(1, PlanGenerator.lessonsPerDay(DailyGoal.LIGHT))
        assertEquals(3, PlanGenerator.lessonsPerDay(DailyGoal.INTENSE))
    }

    @Test
    fun `с одним настоящим уровнем тест уровня не проводится`() {
        assertTrue(!PlacementTest(course, lessons).isMeaningful)
    }

    /** Курс, где все демо-уроки стоят уровнями: для проверки логики самого теста. */
    private val demoCourse = course.copy(
        modules = listOf(course.modules.first().copy(lessons = lessons.map { com.signora.app.domain.model.LessonRef(it.id, it.title) })),
    )

    @Test
    fun `тест уровня останавливается после двух ошибок подряд`() {
        val test = PlacementTest(demoCourse, lessons)
        assertTrue(test.items.size in 3..8)
        test.answer("нет такого")
        test.answer("и такого")
        assertTrue(test.isFinished)
        val result = test.result(0)
        assertEquals(test.items.first().lessonId, result.startLessonId)
        assertEquals(0, result.correct)
    }

    @Test
    fun `тест уровня без ошибок ставит в конец доступного`() {
        val test = PlacementTest(demoCourse, lessons)
        while (!test.isFinished) test.answer(test.current!!.exercise.answer)
        assertEquals(test.items.size, test.result(0).correct)
        assertEquals(test.items.last().lessonId, test.result(0).startLessonId)
    }

    @Test
    fun `напоминание на сегодня или завтра`() {
        val now = LocalDateTime.of(2026, 11, 28, 18, 30)
        assertEquals(Duration.ofMinutes(30), Reminders.delayUntil(ReminderTime(19, 0), now))
        assertEquals(Duration.ofHours(13).plusMinutes(30), Reminders.delayUntil(ReminderTime(8, 0), now))
    }
}
