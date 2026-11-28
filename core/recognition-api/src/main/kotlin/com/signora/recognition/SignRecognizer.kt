package com.signora.recognition

import android.graphics.Bitmap

// ОБЩИЙ КОНТРАКТ. Менять только с согласия Ассема и Алихана.
// Описание: docs/contracts/sign-recognizer.md

/** Один кадр с камеры. */
data class FrameInput(val timestampMs: Long, val bitmap: Bitmap)

/** Итог проверки жеста. score от 0 до 1, hint: подсказка ученику на русском. */
data class SignResult(val score: Float, val passed: Boolean, val hint: String? = null)

/** Проверяет, показал ли ученик нужный жест. */
interface SignRecognizer {
    /** Начать проверку жеста с этим signId (из content/signs.csv). */
    fun start(targetSignId: String)

    /** Передать очередной кадр с камеры. */
    fun submit(frame: FrameInput)

    /** Результат или null, пока решение не принято. */
    fun result(): SignResult?

    /** Закончить проверку и освободить ресурсы. */
    fun stop()
}
