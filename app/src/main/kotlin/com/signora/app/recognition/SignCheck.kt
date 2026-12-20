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
    /** Модель жеста не загрузилась (см. [RecognizerProvider.modelUnavailable]). */
    private val modelUnavailable: (SignRecognizer) -> Boolean = { false },
    /** Освобождает модели распознавателя, когда экран урока закрыт (см. [RecognizerProvider.release]). */
    private val release: (SignRecognizer) -> Unit = {},
) {
    /** Чем закончилась проверка. */
    sealed interface Outcome {
        /** Распознаватель решил: засчитан жест или нет. */
        data class Result(val check: CheckResult) : Outcome

        /** Модель жеста не загрузилась: проверить нечем, задание идёт тренировкой без ИИ. */
        data object AiUnavailable : Outcome
    }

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

    /**
     * Кадр с камеры (фоновый поток). Возвращает итог, когда распознаватель решил
     * или когда проверить нечем (модель не загрузилась).
     */
    fun onFrame(bitmap: Bitmap, timestampMs: Long, rotationDegrees: Int = 0): Outcome? {
        if (!active) return null
        recognizer.submit(FrameInput(timestampMs, bitmap, rotationDegrees))
        if (modelUnavailable(recognizer)) {
            stop()
            return Outcome.AiUnavailable
        }
        val result = recognizer.result() ?: return null
        stop()
        return Outcome.Result(toCheckResult(result))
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
