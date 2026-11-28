package com.signora.app.recognition

import com.signora.recognition.FakeSignRecognizer
import com.signora.recognition.SignRecognizer

/**
 * ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов.
 *
 * Сейчас: FakeSignRecognizer (засчитывает жест примерно через секунду).
 * Когда Алихан сделает модуль :recognition, здесь меняется одна строка, например:
 *     return MediaPipeSignRecognizer(context)
 * Экраны приложения при этом не меняются: они знают только интерфейс SignRecognizer.
 */
object RecognizerProvider {
    fun create(): SignRecognizer = FakeSignRecognizer()
}
