# Контракт 2: интерфейс распознавателя `SignRecognizer`

**Общий контракт.** Меняется только отдельным PR с одобрением Ассема и Алихана.

Код: [`core/recognition-api/src/main/kotlin/com/signora/recognition/`](../../core/recognition-api/src/main/kotlin/com/signora/recognition/)

```kotlin
data class FrameInput(val timestampMs: Long, val bitmap: Bitmap, val rotationDegrees: Int = 0)
data class SignResult(val score: Float, val passed: Boolean, val hint: String? = null)

interface SignRecognizer {
    fun start(targetSignId: String)
    fun submit(frame: FrameInput)
    fun result(): SignResult?   // null, пока решение не принято
    fun stop()
}
```

## Как пользуется приложение

1. Экран упражнения `repeat_on_camera` вызывает `start(signId)`.
2. Каждый кадр с камеры отдаёт в `submit(frame)`. Кадр как есть, без поворота и отражения,
   плюс `rotationDegrees` из CameraX (`imageProxy.imageInfo.rotationDegrees`).
3. Периодически спрашивает `result()`. Пока `null`, ученик продолжает показывать жест.
4. Когда пришёл результат или ученик нажал «пропустить», вызывает `stop()`.

## Договорённости

- Это **проверка** «тот ли жест?», а не распознавание любого жеста: целевой `signId` известен.
- `score` от 0 до 1. `passed` решает распознаватель. Пороги мягкие: ложный отказ
  раздражает сильнее, чем ложное принятие.
- `hint`: короткая подсказка на русском для ученика (форма кисти, положение, движение).
- Кадры не уходят с телефона.
- Распознаватель сам учитывает зеркальность фронтальной камеры и левшей.
- Распознаватель сам поворачивает кадр на `rotationDegrees`. Без поворота на телефоне
  в портретном режиме человек на кадре лежит на боку, и MediaPipe находит его плохо.
  `rotationDegrees = 0` по умолчанию, поэтому старый код приложения собирается без изменений.
- `FakeSignRecognizer` засчитывает жест после 30 кадров. На нём приложение
  разрабатывается, пока настоящего распознавателя нет.
- Какая реализация используется, решается в одном месте: `RecognizerProvider` в `app/`.
