package com.signora.app.recognition

import android.content.Context
import com.signora.recognition.FakeSignRecognizer
import com.signora.recognition.SignRecognizer

/**
 * ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов.
 *
 * Сейчас: FakeSignRecognizer (засчитывает жест после 30 кадров, около секунды).
 * Когда Алихан сделает модуль :recognition, здесь меняется одна строка, например:
 *     return MediaPipeSignRecognizer(context)
 * Экраны приложения при этом не меняются: они знают только интерфейс SignRecognizer.
 *
 * [context] — контекст приложения: он понадобится MediaPipe, чтобы читать модели из assets.
 */
object RecognizerProvider {
    @Suppress("UNUSED_PARAMETER")
    fun create(context: Context): SignRecognizer = FakeSignRecognizer()
}
