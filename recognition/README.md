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
  -> TfliteClassifier      models/alphabet_v2.tflite (буквы) или models/words_v3.tflite (слова)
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
- **Засчитано**, когда `score >= threshold` (из `labels.json`, сейчас 0.5) **2 раза подряд**.
- Через **10 с** без успеха: `passed = false` и подсказка на русском:
  «Руку почти не видно…» или «Похоже на «Т». Сравните форму кисти…».
- Настройки в `SessionConfig`.

`signId` из урока связывается с классом модели через `content/signs.csv` (`gloss_ru`, язык `rsl`).
Файл только читается: при сборке он копируется в assets модуля.
Моделей две (`MediaPipeSignRecognizer.DEFAULT_MODELS`): буквы, потом слова. Жест проверяет первая
модель, у которой есть класс с таким `gloss_ru`. Буква «Я» и слово «я» различаются регистром,
поэтому `gloss_ru` у слов пишем строчными, как классы в `words_v3.labels.json`.
Если ни одна модель жест не знает или модели не загрузились, распознаватель ведёт
себя как `FakeSignRecognizer`: засчитывает после 30 кадров, и урок не ломается.

## Модели

| Файл | Откуда | В git |
|---|---|---|
| `models/alphabet_v2.tflite`, `alphabet_v2.labels.json` | `ml/runs/bukva-v2` (`--arch v2 --pose-dropout 0.3`) | да, 1.7 МБ |
| `models/words_v3.tflite`, `words_v3.labels.json` | `ml/runs/b10-final` (Б10: 13 слов главы 2 + `no_event`, Slovo, предобучение на всех словах Slovo без тестовых людей, ансамбль двух моделей в одном файле; порог 0.5) | да, 3.3 МБ |
| `models/hand_landmarker.task`, `pose_landmarker_full.task` | серверы Google MediaPipe | нет, скачиваются при сборке (~17 МБ) |

**Модель слов — прототип на Slovo (лицензия — вариант CC BY-SA 4.0 со своими условиями, до релиза проверить)**:
~20 видео на слово. На людях, которых модель не видела (207 видео, 28 человек): точность по словам 96.1%
(у прежней `words_v2` 85.3%), с `no_event` 97.6%; при пороге 0.5 засчитано своих 89.2% (у `words_v2` 74.5%),
чужих 0% (у `words_v2` 0.47%), худшая пара 0% (у `words_v2` 17%). Слабее других «почему» (77.8%) и «знать» (83.3%).
«нет» и «спасибо» в Slovo нет, поэтому в модели их нет: приложение не включает для них проверку ИИ (покрытие).
Если на телефоне 0.5 окажется строгим, порог можно опустить до 0.3 (своих 94.1%, чужих 0.20%, худшая пара 33% «почему» → «ты»). Подробно: `ml/README.md`, разделы «Б8» и «Б10».
Тест-вектор `src/test/resources/parity_words_v3.json` (делает `ios/tools/make-words-parity.py`): настоящие видео Slovo
тестовых людей (сырые точки MediaPipe, признаки, вероятности Python) и трудные окна; по нему сверяется iOS.

**Модель алфавита — прототип на датасете Bukva (вариант CC BY-SA 4.0). Не для релиза**,
пока не проверена лицензия и нет модели на своих записях носителей.

Модель v2: точность на новых людях 90.7%, при пороге 0.5 засчитывается 90.6% правильных показов.
Обучена и на примерах «камера близко» (`pose_optional: true` в `labels.json`): без плеч в кадре
точность 90.0%, поэтому распознаватель такую модель спрашивает и без позы. Модели без этого
флага без плеч не спрашиваются, и ученик видит подсказку «Отодвиньтесь от камеры».
Слабое место — похожие буквы, сильнее всего Щ/Ш (Щ отличается только движением): подробно в [`ml/README.md`](../ml/README.md).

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
