package com.signora.app.domain.model

import com.signora.app.data.content.ContentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Уроки 33 букв строятся из одного шаблона и честно помечены как шаблон. */
class LetterLessonTemplateTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val levels = course.modules.first().lessons
    private val all = levels.flatMap { lv -> lv.letters.map { LetterLessonTemplate.build(it, lv, "rsl") } }

    @Test
    fun `33 урока, у каждого свой id и своя буква`() {
        assertEquals(33, all.size)
        assertEquals(33, all.map { it.id }.toSet().size)
        assertEquals(LetterLessonTemplate.lessonIds(course), all.map { it.id }.toSet())
        assertEquals("АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ".map { it.toString() }, all.map { it.title })
    }

    @Test
    fun `ход урока как у А - знакомство, вопрос, камера`() {
        all.forEach { lesson ->
            assertEquals(listOf("watch_learn", "recognize", "practice"), lesson.exercises.map { it.type })
            assertTrue(lesson.scaffold)
            assertFalse(lesson.mock)
            assertEquals("rsl", lesson.language)
        }
    }

    @Test
    fun `материал не выдуман - видео заглушка, без объяснений и подсказок`() {
        all.flatMap { it.exercises }.forEach { ex ->
            assertEquals(null, ex.explanation)
            when (ex) {
                is Exercise.WatchLearn -> assertEquals(LetterLessonTemplate.PLACEHOLDER_VIDEO, ex.video)
                is Exercise.Recognize -> assertEquals(LetterLessonTemplate.PLACEHOLDER_VIDEO, ex.video)
                is Exercise.Practice -> { assertEquals(LetterLessonTemplate.PLACEHOLDER_VIDEO, ex.video); assertEquals(null, ex.hint) }
                else -> error("неожиданное задание ${ex.type}")
            }
        }
    }

    @Test
    fun `вопрос - буквы своего уровня, ответ среди вариантов, без повторов`() {
        levels.forEach { lv ->
            lv.letters.forEach { l ->
                val q = LetterLessonTemplate.build(l, lv, "rsl").exercises.filterIsInstance<Exercise.Recognize>().single()
                assertEquals(l.char, q.answer)
                assertEquals(lv.letters.map { it.char }.toSet(), q.options.toSet())
                assertEquals(q.options.size, q.options.toSet().size)
                assertEquals(l.signId, q.signId)
            }
        }
        // Порядок перемешан: верный ответ не всегда на первом месте.
        val firstIsAnswer = all.map { it.exercises.filterIsInstance<Exercise.Recognize>().single() }.count { it.options.first() == it.answer }
        assertTrue(firstIsAnswer < all.size)
    }

    @Test
    fun `порядок вариантов стабилен между запусками`() {
        val a = levels[2].letters[1]
        assertEquals(LetterLessonTemplate.build(a, levels[2], "rsl"), LetterLessonTemplate.build(a, levels[2], "rsl"))
    }

    @Test
    fun `в уровне из одной буквы вопрос с одним вариантом не задаём`() {
        val l = LetterRef("Я", "letter_ya", "alphabet-letter_ya")
        val lesson = LetterLessonTemplate.build(l, LessonRef("x", "Я", letters = listOf(l)), "rsl")
        assertEquals(listOf("watch_learn", "practice"), lesson.exercises.map { it.type })
    }

    @Test
    fun `поиск буквы по id урока`() {
        val (letter, level) = LetterLessonTemplate.find(course, "alphabet-01")!!
        assertEquals("А", letter.char)
        assertEquals("alphabet-level-01", level.id)
        assertEquals(null, LetterLessonTemplate.find(course, "alphabet-level-01"))
        assertEquals(null, LetterLessonTemplate.find(course, "alphabet-02"))
    }
}
