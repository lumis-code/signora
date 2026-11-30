package com.signora.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.content.ContentParser
import com.signora.app.recognition.RecognizerProvider
import com.signora.recognition.FrameInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Каждая из 33 букв курса на настоящем распознавателе (MediaPipe + модель Алихана), через
 * RecognizerProvider, как в уроке. Кадры — пустые (руки нет).
 *
 * Как отличить настоящую проверку от заглушки: заглушка засчитывает ЛЮБОЙ жест через 30 кадров
 * (passed = true). Настоящая проверка без руки в кадре через 10 секунд отвечает passed = false
 * с подсказкой. Контроль: незнакомый жест действительно уходит в заглушку.
 */
@RunWith(AndroidJUnit4::class)
class RecognizerAllLettersTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val letters = ContentParser.parseCourse(ctx.assets.open("mock/course-rsl.json").bufferedReader().use { it.readText() })
        .modules.first().lessons.flatMap { it.letters }
    private val blank = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }

    /** 36 кадров по 300 мс ≈ 10.8 с (дольше таймаута, больше 30 кадров заглушки). */
    private fun run(signId: String) = RecognizerProvider.create(ctx).run {
        start(signId)
        for (i in 0 until 36) {
            submit(FrameInput(i * 300L, blank, 0))
            result()?.let { return@run it }
        }
        result().also { stop() }
    }

    @Test
    fun allLettersAreCoveredByTheModel() {
        val coverage = RecognizerProvider.coverage(ctx)
        assertEquals(33, letters.size)
        letters.forEach { assertEquals(it.signId, it.char, coverage[it.signId]) }
    }

    @Test
    fun everyLetterIsCheckedByTheRealModelNotTheStub() {
        letters.forEach { l ->
            val r = run(l.signId)
            assertNotNull("${l.char}: нет решения", r)
            assertFalse("${l.char}: засчитано без руки — это заглушка", r!!.passed)
            assertTrue("${l.char}: нет подсказки", !r.hint.isNullOrBlank())
        }
    }

    @Test
    fun unknownSignFallsBackToStub_controlForTheTestAbove() {
        val r = run("word_not_in_model")
        assertNotNull(r)
        assertTrue("заглушка засчитывает через 30 кадров", r!!.passed)
    }

    @Test
    fun allElevenLevelsAreAvailableAndBuildWithoutVideos() = kotlinx.coroutines.runBlocking {
        val app = ctx.applicationContext as SignoraApp
        val course = app.container.content.course("rsl")!!
        val levels = course.modules.first().lessons
        val available = app.container.content.availableLessonIds("rsl")
        assertEquals(11, levels.size)
        levels.forEach { lv ->
            assertTrue(lv.id, lv.id in available)
            val lesson = app.container.content.lesson(lv.id)
            assertNotNull(lv.id, lesson)
            // Камера для каждой буквы уровня; видео нет — заглушка, урок не блокируется.
            val practice = lesson!!.exercises.filterIsInstance<com.signora.app.domain.model.Exercise.Practice>()
            assertEquals(lv.letters.map { it.char }, practice.map { it.target })
            assertTrue(lesson.level!!.letters.all { it.recognizable })
        }
    }
}
