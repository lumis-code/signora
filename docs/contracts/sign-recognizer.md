# Контракт 2: интерфейс распознавателя `SignRecognizer`

**Общий контракт.** Меняется только отдельным PR с одобрением Ассема и Алихана.

Код: [`core/recognition-api/src/main/kotlin/com/signora/recognition/`](../../core/recognition-api/src/main/kotlin/com/signora/recognition/)

```kotlin
data class FrameInput(val timestampMs: Long, val bitmap: Bitmap)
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
2. Каждый кадр с камеры отдаёт в `submit(frame)`.
3. Периодически спрашивает `result()`. Пока `null`, ученик продолжает показывать жест.
4. Когда пришёл результат или ученик нажал «пропустить», вызывает `stop()`.

## Договорённости

- Это **проверка** «тот ли жест?», а не распознавание любого жеста: целевой `signId` известен.
- `score` от 0 до 1. `passed` решает распознаватель. Пороги мягкие: ложный отказ
  раздражает сильнее, чем ложное принятие.
- `hint`: короткая подсказка на русском для ученика (форма кисти, положение, движение).
- Кадры не уходят с телефона.
- Распознаватель сам учитывает зеркальность фронтальной камеры и левшей.
- `FakeSignRecognizer` засчитывает жест после 30 кадров. На нём приложение
  разрабатывается, пока настоящего распознавателя нет.
- Какая реализация используется, решается в одном месте: `RecognizerProvider` в `app/`.
