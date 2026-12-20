package com.signora.recognition.mediapipe

import android.graphics.Bitmap
import com.signora.recognition.FrameInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * start/stop/close вызываются из главного потока и не должны ждать submit, который в потоке камеры
 * грузит модели (сотни мс). close() во время submit откладывает освобождение моделей до конца кадра.
 */
class RecognizerThreadingTest {
    private val labels = """{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest",
        "classes":["А","Б","no_event"],"no_event":"no_event","threshold":0.3}"""
    private val signs = "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
        "letter_a,rsl,А,,alphabet,1,placeholder,\n" +
        "hello,rsl,Привет,,words,1,placeholder,\n"

    /** MediaPipe грузится, пока тест не отпустит [release]; TFLite не грузится никогда. */
    private inner class SlowLoader : ModelLoader {
        val loading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val detectorCloses = AtomicInteger()
        val detectorLoads = AtomicInteger()

        override fun readText(path: String) = when (path) {
            "signs.csv" -> signs
            "m.labels.json" -> labels
            else -> error("нет файла $path")
        }

        override fun detector(): FrameDetector {
            detectorLoads.incrementAndGet()
            loading.countDown()
            release.await(5, TimeUnit.SECONDS)
            return object : FrameDetector {
                override fun detect(bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long) = error("не должен вызываться")
                override fun close() { detectorCloses.incrementAndGet() }
            }
        }

        override fun classifier(model: String, numClasses: Int): LoadedClassifier = error("TFLite не загрузился")
    }

    private val bitmap: Bitmap = run {
        val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
    }

    private fun recognizer(loader: ModelLoader) =
        MediaPipeSignRecognizer(loader, listOf(MediaPipeSignRecognizer.ModelFiles("m.tflite", "m.labels.json")), SessionConfig())

    /** submit в «потоке камеры», который застрял на загрузке MediaPipe. */
    private fun blockedSubmit(r: MediaPipeSignRecognizer, loader: SlowLoader): Thread {
        val camera = thread { r.submit(FrameInput(0, bitmap)) }
        assertTrue("submit начал грузить модели", loader.loading.await(5, TimeUnit.SECONDS))
        return camera
    }

    /** Вызов из «главного потока» должен вернуться сразу, а не после загрузки моделей. */
    private fun returnsQuickly(block: () -> Unit) {
        val done = CountDownLatch(1)
        thread { block(); done.countDown() }
        assertTrue("главный поток не ждёт submit", done.await(1, TimeUnit.SECONDS))
    }

    @Test
    fun startAndStopDoNotWaitForLoadingSubmit() {
        val loader = SlowLoader()
        val r = recognizer(loader)
        r.start("letter_a")
        val camera = blockedSubmit(r, loader)

        returnsQuickly { r.stop() }
        returnsQuickly { r.start("hello") }
        returnsQuickly { r.modelUnavailable() }

        loader.release.countDown()
        camera.join(5_000)
        assertFalse("сбой TFLite относится к старой цели, не к «hello»", r.modelUnavailable())
        assertNull("для новой цели кадров ещё не было", r.result())

        repeat(30) { r.submit(FrameInput(33L * (it + 1), bitmap)) }
        assertEquals("новая цель проверяется своим путём (заглушка)", true, r.result()?.passed)
    }

    @Test
    fun closeDuringSubmitReleasesModelsWhenFrameEnds() {
        val loader = SlowLoader()
        val r = recognizer(loader)
        r.start("letter_a")
        val camera = blockedSubmit(r, loader)

        returnsQuickly { r.close() }
        assertEquals("модели ещё в работе — не закрываем их под submit", 0, loader.detectorCloses.get())

        loader.release.countDown()
        camera.join(5_000)
        assertEquals("submit закончил кадр и освободил модели", 1, loader.detectorCloses.get())
        assertFalse(r.modelUnavailable())
        assertNull(r.result())
    }

    @Test
    fun closeWhenIdleReleasesAtOnceAndRecognizerCanStartAgain() {
        val loader = SlowLoader().apply { release.countDown() }
        val r = recognizer(loader)
        r.start("letter_a")
        r.submit(FrameInput(0, bitmap))
        assertTrue(r.modelUnavailable())

        r.close()
        assertEquals(1, loader.detectorCloses.get())
        assertFalse("после close цели нет", r.modelUnavailable())

        r.close()
        assertEquals("повторный close ничего не закрывает дважды", 1, loader.detectorCloses.get())

        r.start("hello")
        repeat(30) { r.submit(FrameInput(33L * it, bitmap)) }
        assertEquals(true, r.result()?.passed)
    }
}
