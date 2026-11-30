package com.signora.app.data.content

import com.signora.app.domain.model.ConversationTurn
import com.signora.app.domain.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContentParserTest {

    @Test
    fun `урок v1 из content читается как новые типы`() {
        val lesson = ContentParser.parseLesson(File("../content/lessons/alphabet-01.json").readText())
        assertEquals("alphabet-01", lesson.id)
        assertFalse(lesson.mock)
        assertTrue(lesson.exercises[0] is Exercise.Recognize)
        assertTrue(lesson.exercises[1] is Exercise.Practice)
        assertEquals("Покажи букву А перед камерой", (lesson.exercises[1] as Exercise.Practice).hint)
    }

    @Test
    fun `все демо-уроки читаются, помечены mock и без потерь заданий`() {
        val dir = File("src/main/assets/mock/lessons")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue("нет демо-уроков", files.isNotEmpty())
        files.forEach { f ->
            val raw = f.readText()
            val lesson = ContentParser.parseLesson(raw)
            assertTrue("${f.name}: нет пометки mock", lesson.mock)
            val expected = Regex("\"type\"").findAll(raw).count()
            assertEquals("${f.name}: пропущены задания", expected, lesson.exercises.size)
        }
    }

    @Test
    fun `в демо есть все шесть типов заданий`() {
        val types = File("src/main/assets/mock/lessons").listFiles().orEmpty()
            .flatMap { ContentParser.parseLesson(it.readText()).exercises.map { e -> e.type } }.toSet()
        assertEquals(setOf("watch_learn", "recognize", "choose_sign", "recall", "practice", "conversation"), types)
    }

    @Test
    fun `курс читается, 8 модулей, алфавит не заглушка`() {
        val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
        assertEquals(8, course.modules.size)
        assertTrue(course.mock)
        assertFalse(course.modules.first().stub)
        // Глава 2 «Первые слова» — настоящая (текстовая), главы 3–8 — заглушки.
        assertFalse(course.modules[1].stub)
        assertTrue(course.modules.drop(2).all { it.stub })
        // Уровень = один урок; уровень 1 сохранил id alphabet-01.
        assertEquals("alphabet-01", course.modules.first().lessons.first().id)
        assertEquals("alphabet-level-02", course.modules.first().lessons[1].id)
        // Старые id уроков отдельных букв сохранены для совместимости.
        assertEquals(listOf("alphabet-01", "alphabet-letter_b", "alphabet-letter_v"), course.modules.first().lessons.first().letters.map { it.legacyLessonId })
    }

    @Test
    fun `неизвестный тип и битые задания пропускаются`() {
        val lesson = ContentParser.parseLesson(
            """{"id":"x","title":"t","language":"rsl","exercises":[
              {"type":"future_type","signId":"a"},
              {"type":"recognize","signId":"a","options":["А","Б"],"answer":"В"},
              {"type":"conversation","turns":[{"speaker":"partner","signIds":["a"]}]},
              {"type":"recall","signId":"letter_a","prompt":"А"}
            ]}""",
        )
        assertEquals(1, lesson.exercises.size)
        assertTrue(lesson.exercises[0] is Exercise.Recall)
    }

    @Test
    fun `диалог разбирается по ходам`() {
        val lesson = ContentParser.parseLesson(File("src/main/assets/mock/lessons/alphabet-09.json").readText())
        val dialog = lesson.exercises.filterIsInstance<Exercise.Conversation>().single()
        assertEquals(4, dialog.turns.size)
        assertTrue(dialog.turns[1] is ConversationTurn.LearnerChoice)
        assertTrue(dialog.signIds.contains("letter_ya"))
    }
}
