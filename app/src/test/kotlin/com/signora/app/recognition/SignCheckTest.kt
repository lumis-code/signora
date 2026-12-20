package com.signora.app.recognition

import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import com.signora.recognition.SignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Урок закрыт: распознаватель останавливается, а его модели освобождаются ровно один раз. */
class SignCheckTest {
    private class CountingRecognizer : SignRecognizer {
        var stops = 0
        override fun start(targetSignId: String) = Unit
        override fun submit(frame: FrameInput) = Unit
        override fun result(): SignResult? = null
        override fun stop() { stops++ }
    }

    @Test
    fun closeStopsActiveCheckAndReleasesModels() {
        val recognizer = CountingRecognizer()
        val released = mutableListOf<SignRecognizer>()
        val check = SignCheck(recognizer) { released += it }
        check.start("rsl_a")

        check.close()

        assertEquals(1, recognizer.stops)
        assertEquals(1, released.size)
        assertSame(recognizer, released.single())
    }

    @Test
    fun secondCloseDoesNothing() {
        val recognizer = CountingRecognizer()
        var releases = 0
        val check = SignCheck(recognizer) { releases++ }

        check.close()
        check.close()

        assertEquals("проверка не шла: stop распознавателя не нужен", 0, recognizer.stops)
        assertEquals(1, releases)
    }
}
