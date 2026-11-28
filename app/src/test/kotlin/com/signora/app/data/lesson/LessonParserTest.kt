package com.signora.app.data.lesson

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LessonParserTest {

    @Test
    fun `читает пример урока из content`() {
        // Тесты запускаются из папки app/, урок лежит в ../content/lessons/
        val text = File("../content/lessons/alphabet-01.json").readText()
        val lesson = LessonParser.parse(text)

        assertEquals("alphabet-01", lesson.id)
        assertEquals("rsl", lesson.language)
        assertEquals(2, lesson.exercises.size)
        assertTrue(lesson.exercises[0] is Exercise.WatchAndPick)
        assertTrue(lesson.exercises[1] is Exercise.RepeatOnCamera)
    }

    @Test
    fun `неизвестный тип упражнения пропускается`() {
        val lesson = LessonParser.parse(
            """
            {"id":"x","title":"t","language":"rsl","exercises":[
              {"type":"future_type","signId":"a","video":"placeholder"},
              {"type":"repeat_on_camera","signId":"letter_a","video":"placeholder"}
            ]}
            """.trimIndent(),
        )
        assertEquals(1, lesson.exercises.size)
        assertTrue(lesson.exercises[0] is Exercise.RepeatOnCamera)
    }
}
