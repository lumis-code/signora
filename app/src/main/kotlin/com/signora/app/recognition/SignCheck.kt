package com.signora.app.recognition

import android.graphics.Bitmap
import com.signora.app.domain.check.CheckResult
import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import com.signora.recognition.SignResult

/**
 * Адаптер между камерой урока и распознавателем Алихана.
 *
 * Экран урока знает только SignCheck и CheckResult. Распознаватель (SignRecognizer
 * из core/recognition-api) выбирается в [RecognizerProvider]. Если позже появится
 * оценка качества жеста (например, отдельный SignAssessor), её результат добавится
 * в [CheckResult.criteria] здесь, а экраны не изменятся.
 */
class SignCheck(
    private val recognizer: SignRecognizer,
    /** Освобождает модели распознавателя, когда экран урока закрыт (см. [RecognizerProvider.release]). */
    private val release: (SignRecognizer) -> Unit = {},
) {
    /**
     * Подключена ли настоящая проверка жеста. Пока стоит заглушка FakeSignRecognizer,
     * приложение НЕ показывает результат «верно/неверно», а честно пишет,
     * что ИИ-проверка ещё не подключена.
     */
    val aiConnected: Boolean = recognizer !is com.signora.recognition.FakeSignRecognizer

    @Volatile private var active = false
    private var closed = false

    fun start(signId: String) {
        recognizer.start(signId)
        active = true
    }

    /** Кадр с камеры (фоновый поток). Возвращает результат, когда распознаватель решил. */
    fun onFrame(bitmap: Bitmap, timestampMs: Long, rotationDegrees: Int = 0): CheckResult? {
        if (!active) return null
        recognizer.submit(FrameInput(timestampMs, bitmap, rotationDegrees))
        val result = recognizer.result() ?: return null
        stop()
        return toCheckResult(result)
    }

    fun stop() {
        if (active) recognizer.stop()
        active = false
    }

    /** Урок закрыт: останавливаем проверку и освобождаем модели. Повторный вызов ничего не делает. */
    fun close() {
        stop()
        if (closed) return
        closed = true
        release(recognizer)
    }

    companion object {
        /** SignResult (контракт) → CheckResult (логика обучения). */
        fun toCheckResult(r: SignResult) = CheckResult(
            recognized = r.passed,
            confidence = r.score.coerceIn(0f, 1f),
            hints = listOfNotNull(r.hint),
        )
    }
}
