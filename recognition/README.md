# recognition/: распознавание жестов на телефоне

Владелец: Алихан. Правила зоны в [`CLAUDE.md`](CLAUDE.md).

Gradle-модуль `:recognition`, пакет `com.signora.recognition.mediapipe`.
Зависит только от `:core:recognition-api`.

```
кадр камеры (Bitmap + rotationDegrees)
  -> LandmarkDetector      поворот кадра, MediaPipe Hand + Pose Landmarker 1.2.3
  -> HandAssigner          какая кисть левая, какая правая (метка MediaPipe + поза)
  -> FeatureNormalizer     признаки v1: 204 числа на кадр (как в ml/)
  -> RecognitionSession    окно 1.6 с -> 32 кадра -> модель (кадр и зеркало) -> решение
  -> TfliteClassifier      models/alphabet_v1.tflite
  -> SignResult(score, passed, hint)
```

## Подключение в приложении (app/, делает Ассем)

1. `app/build.gradle.kts`: `implementation(project(":recognition"))`.
2. `RecognizerProvider.create`: `return MediaPipeSignRecognizer(context)`.
3. Передавать поворот кадра (нужен контракт с `FrameInput.rotationDegrees`):
   в `SignCameraView` отдавать `it.imageInfo.rotationDegrees` вместе с кадром,
   в `LessonViewModel.onFrame` — `FrameInput(timestampMs, bitmap, rotationDegrees)`.
   Сам кадр не поворачивать и не отражать.

## Как принимается решение

- Модель смотрит последние **1.6 с** кадров, раз в **200 мс**, если рука видна хотя бы в 6 кадрах.
- `score` = вероятность целевой буквы; берётся лучшее из кадра и его зеркала (левши).
- **Засчитано**, когда `score >= threshold` (из `labels.json`, сейчас 0.3) **2 раза подряд**.
- Через **10 с** без успеха: `passed = false` и подсказка на русском:
  «Руку почти не видно…» или «Похоже на «Т». Сравните форму кисти…».
- Настройки в `SessionConfig`.

`signId` из урока связывается с буквой модели через `content/signs.csv` (`gloss_ru`, язык `rsl`).
Файл только читается: при сборке он копируется в assets модуля.
Если модель жест не знает (например, слово) или модели не загрузились, распознаватель ведёт
себя как `FakeSignRecognizer`: засчитывает после 30 кадров, и урок не ломается.

## Модели

| Файл | Откуда | В git |
|---|---|---|
| `models/alphabet_v1.tflite`, `alphabet_v1.labels.json` | `ml/runs/bukva-v1` (ноутбук 03) | да, 1.5 МБ |
| `models/hand_landmarker.task`, `pose_landmarker_full.task` | серверы Google MediaPipe | нет, скачиваются при сборке (~17 МБ) |

**Модель алфавита — прототип на датасете Bukva (вариант CC BY-SA 4.0). Не для релиза**,
пока не проверена лицензия и нет модели на своих записях носителей.

Точность на новых людях 86.8%, при пороге 0.3 засчитывается 89.5% правильных показов.
Слабое место — похожие буквы (М/Т, Ш/Щ, Л/П): подробно в [`ml/README.md`](../ml/README.md).

## Совпадение с обучением

Признаки на телефоне обязаны считаться ровно как в `ml/`, иначе модель ошибается.
`ParityTest` сверяет Kotlin с Python на эталоне `src/test/resources/parity_v1.json`
(настоящие кадры Bukva и трудные случаи). Если меняется `ml/landmarks/`, пересоздать эталон:

```powershell
python -m ml.landmarks.make_parity_fixture --in ml/data/raw/bukva/trimmed --out recognition/src/test/resources/parity_v1.json
```

## Проверка

```powershell
.\gradlew.bat :recognition:testDebugUnitTest
```
