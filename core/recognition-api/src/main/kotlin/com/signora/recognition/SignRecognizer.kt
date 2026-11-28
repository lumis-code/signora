package com.signora.recognition

import android.graphics.Bitmap

// ОБЩИЙ КОНТРАКТ. Менять только с согласия Ассема и Алихана.
// Описание: docs/contracts/sign-recognizer.md

/**
 * Один кадр с камеры.
 *
 * [rotationDegrees]: на сколько градусов по часовой стрелке повернуть [bitmap],
 * чтобы человек стоял прямо (0, 90, 180 или 270). Для CameraX это
 * `imageProxy.imageInfo.rotationDegrees`. Сам [bitmap] приложение не поворачивает.
 */
data class FrameInput(val timestampMs: Long, val bitmap: Bitmap, val rotationDegrees: Int = 0)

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
