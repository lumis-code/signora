package com.signora.recognition.mediapipe

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSessionTest {
    private val classes = listOf("А", "Б", "Т", "no_event")

    /** Кадр с позой (плечи на месте) и одной кистью у правого запястья. */
    private fun frameWithHand(): RawFrame {
        val pose = FloatArray(33 * 4) { if (it % 4 == 3) 1f else 0.5f }
        pose[11 * 4] = 0.6f; pose[12 * 4] = 0.4f                     // плечи
        pose[16 * 4] = 0.35f; pose[16 * 4 + 1] = 0.6f                // правое запястье
        val hand = FloatArray(63) { i -> if (i % 3 == 0) 0.35f + (i / 3) * 0.003f else if (i % 3 == 1) 0.6f - (i / 3) * 0.004f else 0f }
        return RawFrame(listOf(RawHand(hand, "Right", 0.9f)), pose)
    }

    private val noHands = RawFrame(emptyList(), null)

    private fun run(session: RecognitionSession, frame: RawFrame, seconds: Double, fps: Int = 30) {
        val n = (seconds * fps).toInt()
        for (i in 0 until n) {
            session.onFrame(i * 1000L / fps, frame, 0.75)
            if (session.result() != null) return
        }
    }

    @Test
    fun passesWhenTargetIsConfident() {
        val s = RecognitionSession(0, classes, 0.3f, { floatArrayOf(0.8f, 0.1f, 0.05f, 0.05f) })
        run(s, frameWithHand(), 3.0)
        val r = s.result()
        assertNotNull(r)
        assertTrue(r!!.passed)
        assertEquals(0.8f, r.score, 1e-6f)
    }

    @Test
    fun oneConfidentWindowIsNotEnough() {
        var calls = 0
        // Каждая проверка = 2 вызова (кадр и зеркало). Уверенно только в первой проверке.
        val s = RecognitionSession(0, classes, 0.3f, { calls++; if (calls <= 2) floatArrayOf(0.9f, 0f, 0f, 0.1f) else floatArrayOf(0.1f, 0.8f, 0f, 0.1f) },
            SessionConfig(timeoutMs = 2_000))
        run(s, frameWithHand(), 3.0)
        assertFalse(s.result()!!.passed)
    }

    @Test
    fun mirroredInputCountsForLeftHanders() {
        // Модель узнаёт жест только в зеркальном виде: левша показывает правильно.
        var call = 0
        val s = RecognitionSession(0, classes, 0.3f, { call++; if (call % 2 == 0) floatArrayOf(0.7f, 0.1f, 0.1f, 0.1f) else floatArrayOf(0.05f, 0.85f, 0.05f, 0.05f) })
        run(s, frameWithHand(), 3.0)
        assertTrue(s.result()!!.passed)
    }

    @Test
    fun timeoutSaysWhichLetterItLooksLike() {
        val s = RecognitionSession(0, classes, 0.3f, { floatArrayOf(0.05f, 0.05f, 0.85f, 0.05f) }, SessionConfig(timeoutMs = 3_000))
        run(s, frameWithHand(), 4.0)
        val r = s.result()!!
        assertFalse(r.passed)
        assertTrue(r.hint!!, r.hint!!.contains("«Т»"))
    }

    @Test
    fun timeoutWithoutHandsAsksToRaiseHand() {
        var asked = false
        val s = RecognitionSession(0, classes, 0.3f, { asked = true; floatArrayOf(1f, 0f, 0f, 0f) }, SessionConfig(timeoutMs = 2_000))
        run(s, noHands, 3.0)
        val r = s.result()!!
        assertFalse("без рук модель не спрашиваем", asked)
        assertFalse(r.passed)
        assertTrue(r.hint!!, r.hint!!.contains("Руку"))
    }

    @Test
    fun withoutShouldersModelIsNotAskedAndHintSaysMoveBack() {
        var asked = false
        val f = frameWithHand()
        val handOnly = RawFrame(f.hands, null) // рука крупно, плеч в кадре нет
        val s = RecognitionSession(0, classes, 0.3f, { asked = true; floatArrayOf(1f, 0f, 0f, 0f) }, SessionConfig(timeoutMs = 2_000))
        run(s, handOnly, 3.0)
        val r = s.result()!!
        assertFalse("без плеч модель не спрашиваем", asked)
        assertFalse(r.passed)
        assertTrue(r.hint!!, r.hint!!.contains("Отодвиньтесь"))
    }

    @Test
    fun poseOptionalModelIsAskedWithoutShoulders() {
        val handOnly = RawFrame(frameWithHand().hands, null)
        val s = RecognitionSession(0, classes, 0.3f, { floatArrayOf(0.8f, 0.1f, 0.05f, 0.05f) },
            SessionConfig(poseOptional = true))
        run(s, handOnly, 3.0)
        assertTrue(s.result()!!.passed)
    }

    @Test
    fun staleFirstFrameDoesNotEatTheTimeout() {
        // Камера отдала первым кадр из буфера на 6 с старше остальных.
        val s = RecognitionSession(0, classes, 0.3f, { floatArrayOf(0.1f, 0.6f, 0.2f, 0.1f) })
        s.onFrame(0, frameWithHand(), 0.75)
        for (i in 0 until 5 * 30) s.onFrame(6_000L + i * 1000L / 30, frameWithHand(), 0.75)
        assertNull("прошло 5 с показа, а не 11", s.result())
        for (i in 150 until 11 * 30) s.onFrame(6_000L + i * 1000L / 30, frameWithHand(), 0.75)
        assertFalse(s.result()!!.passed)
    }

    @Test
    fun noResultBeforeDecision() {
        val s = RecognitionSession(0, classes, 0.3f, { floatArrayOf(0.1f, 0.6f, 0.2f, 0.1f) })
        run(s, frameWithHand(), 1.0)
        assertNull(s.result())
    }

    @Test
    fun fallbackPassesAfter30Frames() {
        val f = FallbackSession()
        repeat(29) { f.onFrame() }
        assertNull(f.result())
        f.onFrame()
        assertTrue(f.result()!!.passed)
    }

    @Test
    fun mirrorTwiceIsIdentityAndSwapsHands() {
        val x = FloatArray(FeatureFormat.DIM) { (it % 17) * 0.1f - 0.5f }
        x[FeatureFormat.FLAGS] = 1f; x[FeatureFormat.FLAGS + 1] = 0f; x[FeatureFormat.FLAGS + 2] = 1f
        val m = Sequences.mirror(x)
        assertEquals(0f, m[FeatureFormat.FLAGS]); assertEquals(1f, m[FeatureFormat.FLAGS + 1])
        assertEquals(-x[FeatureFormat.LEFT_HAND], m[FeatureFormat.RIGHT_HAND])            // x меняет знак
        assertEquals(x[FeatureFormat.LEFT_HAND + 1], m[FeatureFormat.RIGHT_HAND + 1])     // y тот же
        assertArrayEquals(x, Sequences.mirror(m), 0f)
    }
}
