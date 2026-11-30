package com.signora.app.domain

import com.signora.app.data.content.ContentParser
import com.signora.app.data.reminder.Reminders
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LetterLessonTemplate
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
    /** Как в приложении: файлы уроков + уроки всех 33 букв по шаблону. */
    private val available = lessons.map { it.id }.toSet() + LetterLessonTemplate.lessonIds(course)
    private val alphabet get() = course.modules.first()

    @Test
    fun `новичок начинает с первого урока алфавита`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, emptySet())
        assertEquals("alphabet", plan.startModule.id)
        assertEquals("alphabet-level-01", plan.nextLessonId)
        assertEquals(2, plan.lessonsPerDay)
    }

    @Test
    fun `после буквы А уровень 1 ещё не пройден`() {
        val plan = PlanGenerator.build(UserProfile(), course, available, setOf("alphabet-01"))
        assertEquals("alphabet-level-01", plan.nextLessonId)
    }

    @Test
    fun `уровень пройден только после всех трёх букв`() {
        val l1 = alphabet.lessons[0].letters.map { it.lessonId }
        val two = PlanGenerator.levelSets(course, available, l1.take(2).toSet()).second
        assertTrue("alphabet-level-01" !in two)
        val three = PlanGenerator.levelSets(course, available, l1.toSet()).second
        assertTrue("alphabet-level-01" in three)
        assertEquals("alphabet-level-02", PlanGenerator.build(UserProfile(), course, available, l1.toSet()).nextLessonId)
    }

    @Test
    fun `все 11 уровней доступны, в любом можно начать любую букву`() {
        val avail = PlanGenerator.levelSets(course, available, emptySet()).first
        assertTrue(alphabet.lessons.all { it.id in avail })
        // Буква из середины уровня 5 пройдена отдельно — уровень 1 по-прежнему следующий.
        val mid = alphabet.lessons[4].letters[1].lessonId
        assertEquals("alphabet-level-01", PlanGenerator.build(UserProfile(), course, available, setOf(mid)).nextLessonId)
    }

    @Test
    fun `всё пройдено - следующего уровня нет`() {
        assertEquals(null, PlanGenerator.build(UserProfile(), course, available, LetterLessonTemplate.lessonIds(course)).nextLessonId)
    }

    @Test
    fun `глава Алфавит - 11 уровней по 3 буквы, все 33 буквы по порядку`() {
        assertEquals("Алфавит", alphabet.title)
        assertEquals(11, alphabet.lessons.size)
        assertTrue(alphabet.lessons.all { it.letters.size == 3 })
        val letters = alphabet.lessons.flatMap { it.letters.map { l -> l.char } }
        assertEquals("АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ".map { it.toString() }, letters)
        assertEquals(33, alphabet.lessons.flatMap { it.letters.map { l -> l.signId } }.toSet().size)
        // У уровней свои id; урок буквы «А» сохраняет id настоящего урока — прогресс не теряется.
        assertEquals((1..11).map { "alphabet-level-%02d".format(it) }, alphabet.lessons.map { it.id })
        assertEquals("alphabet-01", alphabet.lessons.first().letters.first().lessonId)
        val ids = alphabet.lessons.flatMap { it.letters.map { l -> l.lessonId } }
        assertEquals(33, ids.toSet().size)
        assertTrue(ids.all { it.isNotEmpty() })
        // id уроков букв не совпадают ни с уровнями, ни с демо-уроками.
        assertTrue(ids.none { id -> id in alphabet.lessons.map { it.id } || id in course.demoLessonIds })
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
        assertEquals("alphabet-level-01", plan.nextLessonId)
    }

    @Test
    fun `старт теста уровня по id урока буквы ставит на её уровень`() {
        val letter = alphabet.lessons[3].letters[2].lessonId
        val plan = PlanGenerator.build(UserProfile(placement = PlacementResult("alphabet", letter, 4, 5, 0)), course, available, emptySet())
        assertEquals("alphabet-level-04", plan.nextLessonId)
    }

    @Test
    fun `тест уровня не берёт уроки-шаблоны`() {
        // Как в приложении: настоящий файл важнее шаблона, поэтому для «А» шаблон не строим.
        val files = lessons.map { it.id }.toSet()
        val withTemplates = lessons + alphabet.lessons.flatMap { lv ->
            lv.letters.filter { it.lessonId !in files }.map { LetterLessonTemplate.build(it, lv, "rsl") }
        }
        val test = PlacementTest(course, withTemplates)
        // Вопрос есть только из настоящего урока «А» (уровень 1); 32 шаблона не добавили ни одного.
        assertEquals(listOf("alphabet-level-01"), test.items.map { it.lessonId })
        assertTrue(!test.isMeaningful)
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
