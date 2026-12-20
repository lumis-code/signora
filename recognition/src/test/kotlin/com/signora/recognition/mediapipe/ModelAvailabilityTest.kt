package com.signora.recognition.mediapipe

import android.graphics.Bitmap
import com.signora.recognition.FrameInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * «Модель не знает жест» и «модель есть, но не загрузилась» — разные случаи (решение 2026-12-20):
 * первый засчитывается заглушкой, как раньше (приложение и так показывает его тренировкой),
 * второй не засчитывается вовсе — result() = null, modelUnavailable() = true.
 */
class ModelAvailabilityTest {
    private val labels = """{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest",
        "classes":["А","Б","no_event"],"no_event":"no_event","threshold":0.3}"""
    private val signs = "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
        "letter_a,rsl,А,,alphabet,1,placeholder,\n" +
        "hello,rsl,Привет,,words,1,placeholder,\n"

    /** Подменённые модели: TFLite не загружается никогда, MediaPipe — если [detectorFails]. */
    private inner class FakeLoader(val detectorFails: Boolean) : ModelLoader {
        var detectorLoads = 0
        var classifierLoads = 0

        override fun readText(path: String) = when (path) {
            "signs.csv" -> signs
            "m.labels.json" -> labels
            else -> error("нет файла $path")
        }

        override fun detector(): FrameDetector {
            detectorLoads++
            if (detectorFails) error("MediaPipe не загрузился")
            return object : FrameDetector {
                override fun detect(bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long) = error("не должен вызываться")
                override fun close() = Unit
            }
        }

        override fun classifier(model: String, numClasses: Int): LoadedClassifier {
            classifierLoads++
            error("TFLite не загрузился")
        }
    }

    private fun recognizer(loader: ModelLoader) =
        MediaPipeSignRecognizer(loader, listOf(MediaPipeSignRecognizer.ModelFiles("m.tflite", "m.labels.json")), SessionConfig())

    /** Bitmap из android.jar на JVM не создать обычным способом: кадр без пикселей, распознаватель его не читает. */
    private val bitmap: Bitmap = run {
        val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
    }

    private fun MediaPipeSignRecognizer.frames(n: Int) = repeat(n) { submit(FrameInput(it * 33L, bitmap)) }

    @Test
    fun unknownSignPassesAsBeforeWithoutLoadingModels() {
        val loader = FakeLoader(detectorFails = true)
        val r = recognizer(loader)
        r.start("hello")
        r.frames(29)
        assertNull(r.result())
        r.frames(1)
        assertEquals(true, r.result()?.passed)
        assertFalse(r.modelUnavailable())
        assertEquals("незнакомому жесту модели не нужны", 0, loader.detectorLoads)
    }

    @Test
    fun mediaPipeFailureMeansNoResultAndUnavailable() {
        val loader = FakeLoader(detectorFails = true)
        val r = recognizer(loader)
        r.start("letter_a")
        r.frames(100)
        assertNull("жест не засчитан без проверки", r.result())
        assertTrue(r.modelUnavailable())
        assertEquals("после сбоя модель не грузим на каждом кадре", 1, loader.detectorLoads)
    }

    @Test
    fun tfliteFailureMeansNoResultAndUnavailable() {
        val loader = FakeLoader(detectorFails = false)
        val r = recognizer(loader)
        r.start("letter_a")
        r.frames(100)
        assertNull(r.result())
        assertTrue(r.modelUnavailable())
        assertEquals(1, loader.classifierLoads)
    }

    @Test
    fun startResetsFlagAndFailureIsRememberedForSameModel() {
        val loader = FakeLoader(detectorFails = true)
        val r = recognizer(loader)
        assertFalse("до кадров проверки флаг не стоит", r.modelUnavailable())
        r.start("letter_a")
        r.frames(1)
        assertTrue(r.modelUnavailable())

        r.stop()
        assertFalse(r.modelUnavailable())
        r.start("hello")
        r.frames(30)
        assertFalse(r.modelUnavailable())
        assertEquals(true, r.result()?.passed)

        r.start("letter_a")
        r.frames(1)
        assertTrue("сбой запомнен, повторно не грузим", r.modelUnavailable())
        assertEquals(1, loader.detectorLoads)
    }
}
