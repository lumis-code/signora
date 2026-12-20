package com.signora.app.recognition

import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import com.signora.recognition.SignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Итоги проверки; урок закрыт: распознаватель останавливается, а его модели освобождаются ровно один раз. */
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

    /** Распознаватель, у которого модель может «не загрузиться» или жест решён. */
    private class ScriptedRecognizer(var unavailable: Boolean = false, var answer: SignResult? = null) : SignRecognizer {
        var stops = 0
        override fun start(targetSignId: String) = Unit
        override fun submit(frame: FrameInput) = Unit
        override fun result(): SignResult? = answer
        override fun stop() { stops++ }
    }

    private val bitmap = emptyTestBitmap()

    @Test
    fun modelUnavailableGivesSeparateOutcomeEvenIfRecognizerHasResult() {
        val recognizer = ScriptedRecognizer(unavailable = true, answer = SignResult(1f, passed = true))
        val check = SignCheck(recognizer, modelUnavailable = { (it as ScriptedRecognizer).unavailable })
        check.start("letter_a")

        assertEquals(SignCheck.Outcome.AiUnavailable, check.onFrame(bitmap, 0))
        assertEquals("проверка остановлена", 1, recognizer.stops)
        assertNull("после итога кадры не нужны", check.onFrame(bitmap, 33))
    }

    @Test
    fun decidedGestureGivesResult() {
        val recognizer = ScriptedRecognizer(answer = SignResult(0.8f, passed = true, hint = "ладонь"))
        val check = SignCheck(recognizer, modelUnavailable = { (it as ScriptedRecognizer).unavailable })
        check.start("letter_a")

        val outcome = check.onFrame(bitmap, 0) as SignCheck.Outcome.Result
        assertEquals(true, outcome.check.recognized)
        assertEquals(listOf("ладонь"), outcome.check.hints)
    }

    @Test
    fun noDecisionYetGivesNothing() {
        val check = SignCheck(ScriptedRecognizer())
        check.start("letter_a")
        assertNull(check.onFrame(bitmap, 0))
    }
}
