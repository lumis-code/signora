package com.signora.app.recognition

import android.content.Context
import com.signora.recognition.mediapipe.MediaPipeSignRecognizer
import com.signora.recognition.mediapipe.ModelAvailabilityReporting
import com.signora.recognition.SignRecognizer

/**
 * ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов.
 *
 * Сейчас: MediaPipeSignRecognizer Алихана (модуль :recognition, модели букв и слов главы 2 — прототип).
 * Вернуть заглушку: `FakeSignRecognizer()` — тогда камера снова станет тренировкой без проверки.
 * Экраны приложения знают только интерфейс SignRecognizer.
 *
 * [context] — контекст приложения: MediaPipe читает модели из assets.
 */
object RecognizerProvider {
    /** Файл, по которому распознаватель связывает signId с моделью (копируется в assets при сборке). */
    private const val SIGNS_ASSET = "signs.csv"

    fun create(context: Context): SignRecognizer = MediaPipeSignRecognizer(context)

    /**
     * Освободить модели распознавателя (MediaPipe и TFLite держат нативную память).
     * Вызывается, когда экран урока закрыт: иначе каждый открытый урок оставлял модели в памяти.
     */
    fun release(recognizer: SignRecognizer) {
        (recognizer as? MediaPipeSignRecognizer)?.close()
    }

    /**
     * Модель текущего жеста есть, но не загрузилась (MediaPipe или TFLite): проверить жест нечем.
     * Это не часть контракта SignRecognizer, поэтому спрашиваем здесь, а не в экранах.
     */
    fun modelUnavailable(recognizer: SignRecognizer): Boolean =
        (recognizer as? ModelAvailabilityReporting)?.modelUnavailable() == true

    /**
     * Жесты, которые распознаватель реально проверяет (signId → класс модели: буква или слово).
     * Моделей несколько; если класс есть у двух, жест проверяет первая (как в распознавателе).
     * Для остальных проверку ИИ не включаем: распознаватель засчитал бы их без проверки.
     */
    fun coverage(context: Context): Map<String, String> {
        fun read(path: String) = runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()
        val csv = read(SIGNS_ASSET) ?: return emptyMap()
        return RecognitionCoverage.computeAll(csv, MediaPipeSignRecognizer.DEFAULT_MODELS.mapNotNull { read(it.labels) })
    }
}
