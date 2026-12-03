# Recognition (iOS): зона Алихана

Здесь будет настоящий распознаватель жестов для iOS. **Пока пусто: распознавания на iOS нет.**
Приложение работает без него: камера — тренировка без проверки ИИ (как на Android для жестов вне модели).

Что нужно сделать (по `docs/contracts/sign-recognizer-swift.md`):

1. Swift-пакет `Recognition` с классом `MediaPipeSignRecognizer: SignRecognizer` (из `RecognitionAPI`).
2. MediaPipe Tasks iOS: Hand Landmarker и Pose Landmarker в режиме video.
   Официально ставится через CocoaPods (`MediaPipeTasksVision`); как подключать (CocoaPods, xcframework
   или SPM-обёртка) решает Алихан.
3. Признаки 204 числа на кадр, как в `recognition/.../Features.kt` и `ml/landmarks/normalize.py`.
   Сверка: `recognition/src/test/resources/parity_v1.json`.
4. Окно 32 кадра, модель `recognition/src/main/assets/models/alphabet_v2.tflite` (позже `words_v1`),
   TensorFlowLiteSwift / LiteRT, пороги как на Android.
5. Подключение в приложении — одна строка в `ios/Signify/App/RecognizerProvider.swift`.

Модели берём из `recognition/src/main/assets/models/` (не копируем руками: сборка iOS кладёт их в бандл).
