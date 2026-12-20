# Контракт 2 (iOS): `SignRecognizer` на Swift

**Статус: одобрен Ассемом и Алиханом (2026-12-04).** Менять только отдельным PR с согласия обоих. Это Swift-копия
[контракта Android](sign-recognizer.md). Android-контракт не меняется.

Код: [`ios/Packages/RecognitionAPI/`](../../ios/Packages/RecognitionAPI/)

```swift
public struct FrameInput {
    public let timestampMs: Int64
    public let pixels: FramePixels      // на iOS: CVPixelBuffer (BGRA) с AVCaptureVideoDataOutput
    public let rotationDegrees: Int     // 0, 90, 180, 270: как повернуть кадр, чтобы человек стоял прямо
    public let mirrored: Bool           // кадр с фронтальной камеры (не отражён)
}
public struct SignResult { public let score: Float; public let passed: Bool; public let hint: String? }

public protocol SignRecognizer: AnyObject {
    func start(targetSignId: String)
    func submit(_ frame: FrameInput)
    func result() -> SignResult?        // nil, пока решение не принято
    func stop()
}
```

## Отличия от Android (только из-за платформы)

| Android | iOS | Почему |
|---|---|---|
| `Bitmap` | `FramePixels` = `CVPixelBuffer` | так камера iOS отдаёт кадры; без копирования |
| `rotationDegrees` из CameraX | `rotationDegrees` из ориентации устройства | смысл тот же |
| — | `mirrored` | на iOS фронтальная камера по умолчанию не отражает кадр; распознаватель сам решает, как с этим быть |

На Linux (тесты логики без Mac) `FramePixels` — простая структура с байтами RGBA.

## Договорённости

Те же, что у Android: проверка «тот ли жест» для известного `signId`, `score` 0..1,
`hint` по-русски, кадры не уходят с телефона, `FakeSignRecognizer` засчитывает через 30 кадров.
Какая реализация используется, решается в одном месте: `RecognizerProvider` в `ios/Signify/`.
Пока настоящего распознавателя на iOS нет, приложение не включает проверку ИИ:
камера работает как тренировка без ИИ (как на Android для жестов вне модели).

## Что нужно от Алихана

1. Одобрить этот интерфейс (или предложить правки).
2. Реализация в `ios/Packages/Recognition/`: MediaPipe Tasks iOS (Hand и Pose Landmarker,
   режим video), признаки 204 числа как в `Features.kt`, окно 32 кадра, TFLite-модель
   `alphabet_v2.tflite` (позже `words_v1`), пороги как в Android.
3. Проверка совпадения признаков: `recognition/src/test/resources/parity_v1.json`.
