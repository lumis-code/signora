# Signify для iOS (SwiftUI)

План: [`docs/plan.md`](docs/plan.md). Правила для Claude: [`CLAUDE.md`](CLAUDE.md).
Android-код не меняется: iOS берёт контент, строки, картинки и шрифт прямо из Android-путей.

## Устройство

| Папка | Что внутри | Проверено |
|---|---|---|
| `Packages/SignifyCore` | Модели, парсер уроков, сборка уровней, проверка ответов, сессия урока, XP, серия, заморозка, магазин, достижения, план, тест уровня, правила открытия глав, плюралы | Linux, 21 тест, совпадает с Android (золотые тесты) |
| `Packages/SignifyData` | Журнал попыток и уроков (как таблицы Room), кошелёк, покупки, заморозки, достижения, профиль и настройки, движок урока `LessonFlow` (порт LessonViewModel). Хранилище: файл JSON на всех версиях iOS (SwiftData-код оставлен на будущее, приложение его не использует) | Linux, 13 тестов; тест «после перезапуска» на симуляторе |
| `Packages/RecognitionAPI` | Swift-контракт `SignRecognizer` (одобрен Ассемом и Алиханом) и `FakeSignRecognizer` | Linux, 1 тест |
| `Packages/Recognition` | Распознаватель Алихана для iOS (зона Алихана): MediaPipe 1.2.3 + TFLite 2.17.0, только модель алфавита `alphabet_v2` (только для тестов). Модели слов `words_v1` и своих порогов букв (`class_thresholds`, Щ = 0.3) на iOS пока нет, они есть только на Android. Подробно в его `README.md` | Linux: 18 тестов логики; симулятор iOS: TFLite совпадает с Python, MediaPipe работает; буквы на iPhone проверил Ассем (2026-12-19) |
| `Signify/` | Приложение SwiftUI: дизайн-система (`DesignSystem/`) и все экраны (`Screens/`): главная, курс с картой уровней, глава, уровень, урок со всеми типами заданий и камерой, итог, магазин, достижения, прогресс, настройки, демо | собирается в Actions; экраны проверены по скриншотам симулятора |
| `SignifyTests/` | Тесты приложения: контент, строки ru/en, картинки, шрифт; сохранение XP/покупок/достижений/настроек после перезапуска (JSON-файл); открытие главы 2 | симулятор в Actions, 6 тестов |
| `SignifyUITests/` | UI-тест: нажимает вкладки, покупает заморозку в магазине, открывает достижения и урок | симулятор в Actions |
| `project.yml` | Проект Xcode через XcodeGen | Actions |
| `tools/` | `android_strings.py` (строки из Android), `make-golden.sh` (золотые файлы из Kotlin), `ci-screens.sh` (скриншоты в CI) | Linux / Actions |

## Как запускать

Тесты логики (Linux или Mac, нужен Swift 6):
```
swift test --package-path ios/Packages/SignifyCore
swift test --package-path ios/Packages/SignifyData
swift test --package-path ios/Packages/RecognitionAPI
```

Минимальная версия iOS: **16.2** (приложение и все пакеты).

Приложение (Mac с Xcode 15+): `brew install xcodegen && cd ios && xcodegen && open Signify.xcodeproj`.

Без Mac: GitHub Actions, workflow `iOS` → Run workflow. Job `app-macos` собирает,
гоняет тесты в симуляторе и выкладывает `Signify-unsigned.ipa`. Её можно поставить на
iPhone через Sideloadly с бесплатным Apple ID (работает 7 дней, потом переустановить).
Платная альтернатива: TestFlight ($99/год).

Золотые файлы (если поменялась логика в Android): `ios/tools/make-golden.sh`
(нужны `kotlinc` и jar-файлы kotlinx-serialization, см. скрипт и CI).

## Статус этапов

| Этап | Статус |
|---|---|
| 0. Решения и документы | готово; Swift-контракт `SignRecognizer` одобрен Ассемом и Алиханом (2026-12-04) |
| 1. Каркас | собирается в Actions (Xcode; симулятор iPhone 16 Pro и симулятор iOS 16), минимум iOS 16.2; не проверено на iPhone |
| 2. Ядро SignifyCore | готово, совпадает с Android |
| 3. Хранение SignifyData | готово: JSON-файл, проверен на Linux и на симуляторе |
| 4. Дизайн-система | готово: цвета, Nunito (вес через ось шрифта), барс в пропорциях Android, кнопки с гранью, карточки, прогресс, диалоги, стикеры, конфетти; светлая и тёмная тема |
| 5. Экраны | готово, заглушек «Экран переносится с Android» больше нет. Не перенесены: онбординг и тест уровня (задача А5 в `docs/mvp-plan.md`), напоминания (задача В1) |
| 6. Камера | есть в уроке; буквы с камерой на iPhone работают (проверил Ассем 2026-12-19) |
| 7. Распознавание | включено: `RecognizerProvider.useRealRecognizer = true`, `MediaPipeSignRecognizer` с моделью алфавита. Слова главы 2 (`words_v1`) и свой порог для Щ пока только на Android. Не проверено на iPhone |
| 8. Полировка | не начато |

## Известные проблемы

- Иконка `AppIcon-1024.png` растянута из Android-иконки 252 px: будет мыльной. Нужна иконка 1024 px от художника.
- Распознавание букв на iOS включено и на iPhone работает (проверил Ассем 2026-12-19). Слова на iPhone ещё не проверялись.
  Откат одной строкой: `RecognizerProvider.useRealRecognizer = false` (камера снова «Я потренировался», 5 XP).
- На iOS только модель алфавита. Модель слов `words_v1` и камера для 15 слов главы 2 есть только
  на Android: на iOS `RecognizerProvider.coverage` читает лишь `alphabet_v2.labels.json`, поэтому
  слова главы 2 остаются тренировкой без проверки ИИ.
- Свой порог для отдельных букв (`class_thresholds` в `alphabet_v2.labels.json`, Щ = 0.3) на iOS
  не читается: `SignCatalog.swift` берёт только общий порог, и Щ засчитывается реже, чем на Android.
- Регистрации и входа нет (так решено): в настройках «Гость», кнопки «Создать аккаунт» нет.
- Онбординг (первый запуск, выбор цели, тест уровня) не перенесён: приложение сразу открывает
  главную (задача А5 в `docs/mvp-plan.md`).
- Ежедневных напоминаний на iOS нет, на Android есть (задача В1 в `docs/mvp-plan.md`).

## Скриншоты

Сборка `[mac]` в Actions снимает экраны скриптом `tools/ci-screens.sh` и печатает их в лог; перед каждой
картинкой строка «устройство · экран · тема · язык». По умолчанию режим full (105 снимков, ≈ 15 мин при замеренных
~7,5 с на снимок): все экраны и каждый тип задания урока на iPhone SE 3 (375 pt), SE с крупным шрифтом
(Dynamic Type AX2), iPhone 16 (393 pt), 16 Pro (402 pt) и 16 Pro Max (440 pt), плюс тёмная тема и английский на 16 Pro.
Режим basic (`ci-screens.sh <app> basic`, 52 снимка, 7,5 мин на прогоне 50519712280): все экраны на 16 Pro,
главные на остальных размерах. Патч `tools/pending/ios-yml-A1.patch` добавляет шагу лимит 25 минут
(нужен токен GitHub с правом `workflow`).

Запуск вручную: приложение с аргументами `-uiPreview YES -route shop -theme dark -locale en -seedLevels 3`.
Маршруты: `home`, `course`, `chapter`, `level`, `shop`, `achievements`, `progress`, `settings`, `demo`,
`lesson:<id>`, `exercise:<тип>` (первое задание этого типа: `letter_intro`, `recognize`, `choose_sign`,
`practice`, `match_pairs`, `true_false`, `quick_round`, `word_intro`), `feedback:<тип>` (то же задание
с неверным ответом), `result` (итог урока). Крупный шрифт:
`-UIPreferredContentSizeCategoryName UICTContentSizeCategoryAccessibilityL`
(данные только в памяти, настоящие данные ученика не трогаются).

## Что нужно от Mac / iPhone / Алихана

1. Сборка идёт в Actions сама при пуше в `ios/development` (macOS только с `[mac]` в коммите).
2. Поставить `.ipa` через Sideloadly на iPhone, проверить запуск, тему, язык.
3. Алихан: посмотреть `docs/contracts/sign-recognizer-swift.md` и дать «ок» или правки;
   потом распознаватель в `Packages/Recognition`.
