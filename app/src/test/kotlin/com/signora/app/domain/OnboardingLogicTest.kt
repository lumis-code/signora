package com.signora.app.domain

import com.signora.app.data.content.ContentParser
import com.signora.app.data.reminder.Reminders
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.model.LevelLessonBuilder
import com.signora.app.domain.model.readyLetters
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
    /** Как в приложении: файлы уроков; уровни алфавита без материала недоступны (alphabet-01 — файл). */
    private val available = lessons.map { it.id }.toSet()
    private val alphabet get() = course.modules.first()

    @Test
    fun `новичок начинает с первого урока алфавита`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, emptySet())
        assertEquals("alphabet", plan.startModule.id)
        assertEquals("alphabet-01", plan.nextLessonId)
        assertEquals(2, plan.lessonsPerDay)
    }

    @Test
    fun `после урока уровня 1 других доступных уровней пока нет`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, setOf("alphabet-01"))
        assertEquals(null, plan.nextLessonId)
    }

    @Test
    fun `уровень пройден и по старым урокам всех его букв`() {
        val l2 = alphabet.lessons[1]
        val legacy = l2.letters.map { it.legacyLessonId }
        assertTrue(l2.id !in PlanGenerator.levelSets(course, available, legacy.take(2).toSet()).second)
        assertTrue(l2.id in PlanGenerator.levelSets(course, available, legacy.toSet()).second)
    }

    @Test
    fun `глава Алфавит - 11 уровней по 3 буквы, все 33 буквы по порядку`() {
        assertEquals("Алфавит", alphabet.title)
        assertEquals(11, alphabet.lessons.size)
        assertTrue(alphabet.lessons.all { it.letters.size == 3 })
        val letters = alphabet.lessons.flatMap { it.letters.map { l -> l.char } }
        assertEquals("АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ".map { it.toString() }, letters)
        assertEquals(33, alphabet.lessons.flatMap { it.letters.map { l -> l.signId } }.toSet().size)
        // Уровень = один урок. Уровень 1 сохраняет id alphabet-01 — прогресс учеников не теряется.
        assertEquals(listOf("alphabet-01") + (2..11).map { "alphabet-level-%02d".format(it) }, alphabet.lessons.map { it.id })
        // Старые id уроков отдельных букв — уникальны и не совпадают с уровнями (кроме «А» = уровень 1) и демо.
        val legacy = alphabet.lessons.flatMap { it.letters.map { l -> l.legacyLessonId } }
        assertEquals(33, legacy.toSet().size)
        assertTrue(legacy.drop(1).none { id -> id in alphabet.lessons.map { it.id } || id in course.demoLessonIds })
        assertEquals(listOf("А", "Б", "В"), alphabet.lessons.first().letters.map { it.char })
        assertEquals(listOf("Э", "Ю", "Я"), alphabet.lessons.last().letters.map { it.char })
        // Демо-уроки не входят в курс.
        assertTrue(course.demoLessonIds.none { id -> alphabet.lessons.any { it.id == id } })
    }

    @Test
    fun `в настоящем уроке 1 готова только буква А, Б и В - заглушки`() {
        val real = lessons.first { it.id == "alphabet-01" }
        val signs = real.exercises.flatMap { it.signIds }.toSet()
        val ready = alphabet.lessons.first().readyLetters(signs).map { it.char }
        assertEquals(listOf("А"), ready)
    }

    @Test
    fun `урок старта из старого теста уровня без файла не ломает план`() {
        val profile = UserProfile(placement = PlacementResult("alphabet", "alphabet-05", 4, 5, 0))
        val plan = PlanGenerator.build(profile, course, available, emptySet())
        assertEquals("alphabet-01", plan.nextLessonId)
    }

    @Test
    fun `старт теста уровня по старому id урока буквы ставит на её уровень`() {
        val plan = PlanGenerator.build(UserProfile(placement = PlacementResult("alphabet", "alphabet-letter_v", 4, 5, 0)), course, available, emptySet())
        assertEquals("alphabet-01", plan.nextLessonId)
    }

    @Test
    fun `тест уровня берёт только настоящий вопрос из урока уровня`() {
        val materials = LetterMaterials.index(lessons)
        val levelLessons = alphabet.lessons.mapIndexedNotNull { i, lv -> LevelLessonBuilder.build(lv, i + 1, "rsl", materials) }
        // Собрался только уровень 1: у остальных уровней нет материала.
        assertEquals(listOf("alphabet-01"), levelLessons.map { it.id })
        val test = PlacementTest(course, levelLessons)
        assertEquals(listOf("alphabet-01"), test.items.map { it.lessonId })
        assertEquals("А", test.items.single().exercise.answer)
        assertTrue(!test.isMeaningful)
    }

    @Test
    fun `цель поднимает свои модули, заглушки в конце`() {
        val plan = PlanGenerator.build(UserProfile(goal = LearningGoal.WORK), course, available, emptySet())
        assertEquals("alphabet", plan.focusModules.first().id)
        // Глава 2 «Первые слова» (не заглушка, подходит под цель), потом заглушки.
        assertEquals("first-words", plan.focusModules[1].id)
        assertEquals("numbers", plan.focusModules[2].id)
        assertTrue(plan.focusModules.drop(2).all { it.stub })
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
