# Recognition (iOS): зона Алихана

Распознавание жестов на iPhone: перенос Android `recognition/.../mediapipe/` один к одному.
Кадр камеры → MediaPipe (кисти + поза) → признаки v1 (204 числа) → окно 32 кадра → модель TFLite → `SignResult`.
Видео с камеры не уходит с телефона.

> **Модели `alphabet_v2` и `words_v3` только для тестов.** Они обучены на открытых датасетах Bukva и Slovo и в релиз не идут
> (лицензии обоих — вариант CC BY-SA 4.0 со своими условиями, до релиза проверить).
> Для релиза нужна модель, обученная на данных с подходящей лицензией (решение в `docs/decisions.md`).

## Что где

| Цель | Что внутри | Где проверяется |
|---|---|---|
| `RecognitionCore` | признаки (`Features.swift`), окно и решение (`RecognitionSession.swift`), `labels.json`, `signs.csv` и список моделей `SignModels` (`SignCatalog.swift`), подсказки камеры по кадру (`FrameAdvice.swift`) | `swift test` на Linux: сверка с `parity_v1.json` и `parity_words_v3.json`, тесты из Android |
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

Модели жестов (`alphabet_v2`, `words_v3`) и их `labels.json` скрипт копирует из `recognition/src/main/assets/models/`: в git они лежат один раз.
MediaPipe Tasks iOS работает только на arm64 (iPhone и симулятор на Mac с Apple Silicon).

## Подключение в приложении

Одна строка в `ios/Signify/App/RecognizerProvider.swift`: `MediaPipeSignRecognizer(signsCsv:)`.
Кадры: `FrameInput` с `CVPixelBuffer` в формате BGRA, прямой (portrait), без зеркала.
Модели по порядку (`SignModels.all`): буквы, потом слова главы 2, как `DEFAULT_MODELS` на Android. Жест проверяет
первая модель, у которой есть его класс; жесты, которых модели не знают, засчитываются как тренировка (как `FakeSignRecognizer`).

## Что читается из `labels.json`

| Поле | Что делает | Android |
|---|---|---|
| `threshold`, `class_thresholds` | порог модели и свой порог класса (Щ = 0.3) | так же (`thresholdFor`) |
| `pose_optional` | модели не нужны плечи в кадре | так же |
| `pass_votes`, `vote_window` | сглаживание: засчитать, когда из последних `vote_window` проверок не меньше `pass_votes` выше порога. Нет полей — 2 проверки подряд | пока не читает: перед тем как вписать поля в `labels.json`, нужна та же правка в `recognition/` |

## Тест-векторы

- `recognition/src/test/resources/parity_v1.json` — признаки букв (делает `ml/landmarks/make_parity_fixture.py`).
- `recognition/src/test/resources/parity_words_v3.json` — окна для модели слов `words_v3`: сырые точки MediaPipe,
  признаки, вероятности Python (кадр и зеркало) и ответ. Делает `ios/tools/make-words-parity.py`. Пять окон — настоящие
  видео Slovo людей, которых модель не видела («привет», «да», «ты», «что» засчитаны, пустой ролик — нет; признаки
  совпадают с точками обучения), четыре — трудные окна из кадра Bukva (две руки, рука пропадает, кисть за краем, нет позы).
