# Recognition (iOS): зона Алихана

Распознавание жестов на iPhone: перенос Android `recognition/.../mediapipe/` один к одному.
Кадр камеры → MediaPipe (кисти + поза) → признаки v1 (204 числа) → окно 32 кадра → модель TFLite → `SignResult`.
Видео с камеры не уходит с телефона.

> **Модель `alphabet_v2` только для тестов.** Она обучена на открытом датасете Bukva и в релиз не идёт.
> Для релиза нужна модель, обученная на данных с подходящей лицензией (решение в `docs/decisions.md`).

## Что где

| Цель | Что внутри | Где проверяется |
|---|---|---|
| `RecognitionCore` | признаки (`Features.swift`), окно и решение (`RecognitionSession.swift`), `labels.json` и `signs.csv` (`SignCatalog.swift`) | `swift test` на Linux: сверка с `parity_v1.json` и тесты из Android |
| `Recognition` | `MediaPipeSignRecognizer: SignRecognizer`, `LandmarkDetector` (MediaPipe), `TfliteClassifier` | симулятор iOS в Actions (`[rec]` в коммите или Run workflow → build_recognition) |

Цель `Recognition` есть только при сборке на Mac (в `Package.swift` под `#if os(macOS)`), на Linux её нет.

## Версии (закреплены точно)

| Что | Версия | Как проверяется |
|---|---|---|
| MediaPipe Tasks iOS (SPM) | 1.2.3, как `mediapipeTasks` на Android; ревизия тега `v1.2.3` | checksum в манифесте MediaPipe (SPM) |
| TensorFlowLiteC (xcframework) | 2.17.0 (тот же архив, что pod `TensorFlowLiteC`) | SHA-256 в `ios/tools/fetch-recognition-deps.sh` |
| `hand_landmarker.task` | float16 / 1 (то же, что `latest`) | SHA-256 в скрипте |
| `pose_landmarker_full.task` | float16 / 1 (те же модели, что `latest`, отличается только дата в zip) | SHA-256 в скрипте |

На Android TFLite — LiteRT 2.4.1. Стабильной сборки LiteRT для iOS нет (только nightly), поэтому на iOS
TensorFlowLiteC 2.17.0. Модель требует рантайм не ниже 2.9.0 (записано в самом `.tflite`), так что подходит.
Выходы TFLite на iOS сверяются с LiteRT в Python: `ios/tools/make-model-golden.py` → `Tests/RecognitionTests/model_golden_alphabet_v2.json`.

## Сборка на Mac

```sh
bash ios/tools/fetch-recognition-deps.sh   # TFLite + модели в Vendor/ и Sources/Recognition/Models/ (в .gitignore)
```

Модель жестов и `labels.json` скрипт копирует из `recognition/src/main/assets/models/`: в git они лежат один раз.
MediaPipe Tasks iOS работает только на arm64 (iPhone и симулятор на Mac с Apple Silicon).

## Подключение в приложении

Одна строка в `ios/Signify/App/RecognizerProvider.swift`: `MediaPipeSignRecognizer(signsCsv:)`.
Кадры: `FrameInput` с `CVPixelBuffer` в формате BGRA, прямой (portrait), без зеркала.
Жесты, которых модель не знает, засчитываются как тренировка (как `FakeSignRecognizer`).
