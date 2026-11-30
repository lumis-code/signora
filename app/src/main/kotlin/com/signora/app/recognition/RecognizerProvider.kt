package com.signora.app.recognition

import android.content.Context
import com.signora.recognition.mediapipe.MediaPipeSignRecognizer
import com.signora.recognition.SignRecognizer

/**
 * ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов.
 *
 * Сейчас: MediaPipeSignRecognizer Алихана (модуль :recognition, модель алфавита v2 — прототип).
 * Вернуть заглушку: `FakeSignRecognizer()` — тогда камера снова станет тренировкой без проверки.
 * Экраны приложения знают только интерфейс SignRecognizer.
 *
 * [context] — контекст приложения: MediaPipe читает модели из assets.
 */
object RecognizerProvider {
    /** Файлы, по которым распознаватель связывает signId с моделью (копируются в assets при сборке). */
    private const val SIGNS_ASSET = "signs.csv"
    private const val LABELS_ASSET = "models/alphabet_v2.labels.json"

    fun create(context: Context): SignRecognizer = MediaPipeSignRecognizer(context, labelsAsset = LABELS_ASSET)

    /**
     * Жесты, которые распознаватель реально проверяет (signId → буква модели).
     * Для остальных проверку ИИ не включаем: распознаватель засчитал бы их без проверки.
     */
    fun coverage(context: Context): Map<String, String> {
        fun read(path: String) = runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()
        val csv = read(SIGNS_ASSET) ?: return emptyMap()
        val labels = read(LABELS_ASSET) ?: return emptyMap()
        return RecognitionCoverage.compute(csv, labels)
    }
}
