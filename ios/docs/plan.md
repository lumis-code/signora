# Signify для iOS (SwiftUI): аудит Android и план

Статус: **утверждён Ассемом 2026-12-03.** Ход работ: [`../README.md`](../README.md).
Аудит по `main` на 2026-12-03 (последний коммит: PR #18, игры главы 2 в уровнях алфавита).

Открытые PR, которые влияют на iOS:
- #19 `recognition: модель слов главы 2 (words_v1)`: появится вторая модель (слова). iOS должна брать список
  моделей и жестов из тех же файлов, а не из кода.
- #15 `recognition: порог 0.3 для Щ`: пороги для отдельных букв. Их тоже читать из файлов/конфига Алихана.
- #12 `ml: эксперимент v3`: на приложение пока не влияет.

---

## 1. Что есть в Android (аудит)

Объём: ~12 000 строк Kotlin в `app/`, 14 файлов юнит-тестов, 10 UI-тестов. Ниже всё, что надо перенести.

### 1.1 Экраны и навигация (`ui/SignoraNavHost.kt`)

| Маршрут | Экран | Файл |
|---|---|---|
| — | Заставка бренда, первый запуск | `splash/BrandSplash.kt`, `onboarding/FirstLaunch.kt` |
| `onboarding` | Онбординг, 9 шагов: приветствие, язык интерфейса, жестовый язык, цель*, уровень*, минуты в день, напоминание*, тест уровня*, план (* можно пропустить; тест только если уровень не «новичок») | `onboarding/OnboardingScreen.kt`, `OnboardingViewModel.kt`, `domain/placement/PlacementTest.kt`, `domain/plan/PlanGenerator.kt` |
| `auth`, `sign-in` | Вход / регистрация / гость. **Заглушка**: в сеть не ходит, хранит имя и email | `auth/AuthScreen.kt`, `data/auth/AuthRepository.kt` |
| `home` (вкладка) | Главная: серия, XP, цель дня, «продолжить» | `home/HomeScreen.kt`, `HomeViewModel.kt` |
| `course` (вкладка) | Курс: путь уровней (змейка), главы, замки | `course/CourseScreens.kt`, `LearningPath.kt` |
| `chapter/{id}`, `level/{id}` | Глава, уровень | там же |
| `lesson/{id}` | Урок: этапы, задания, камера, итог со статистикой, «Новая глава открыта!» | `lesson/*` |
| `progress` (вкладка) | Прогресс, альбом стикеров букв | `progress/ProgressScreen.kt` |
| `achievements` | Достижения | `achievements/*` |
| `shop` | Магазин за XP (заморозка серии, темы, рамки, значки) | `shop/*` |
| `settings` (вкладка) | Тема (системная/светлая/тёмная), язык интерфейса, напоминание, цель | `settings/SettingsScreen.kt` |
| `demo` | Демо-уроки (для отладки) | — |

Внизу 4 вкладки (TabBar). На iOS это `TabView` + `NavigationStack` в каждой вкладке.

### 1.2 Дизайн-система (`ui/theme/Theme.kt`, `ui/designsystem/`)

- Токены цвета: коралл `#F4675B`, тёмный коралл, крем `#FBF0EA`, персик, абрикос, какао, тёмно-коричневый текст
  `#3B1F1B`, ночная палитра, «верно» `#2E9E6B`. Светлая и тёмная схемы. Магазинные темы (какао, абрикос, ночь).
- Шрифт Nunito (variable TTF, OFL).
- Компоненты (дизайн «A+C»): `PrimaryButton/SecondaryButton/QuietButton/RoundIconButton` с гранью и
  пружинкой (`chunky`, `cardEdge`), `OptionCard`, `SignifyCard`, `SectionCard`, пунктир для неактивного,
  `SignifyProgressBar` с бликом, `ProgressRing`, `StatChip`, `StatusBadge`, `SignifyDialog`,
  `LoadingView/ErrorView/EmptyView` с барсом, `Sticker`/`StickerAlbum`, эффекты: `Confetti`, `popIn`,
  `slapIn`, `shimmer`, `gentleFloat`, `AnimatedNumber`, `+XP` с отскоком.
- Маскот: 13 поз барса (где какая, записано в журнале решений 2026-12-03).
- Эталон: дизайн-система Signify (ссылка в `app/CLAUDE.md`), макеты A+C.

### 1.3 Курс, главы, уровни

- Курс `assets/mock/course-rsl.json` (генерирует `app/tools/gen_mock_content.py`): 8 модулей, живые только
  «Алфавит» и «Первые слова», остальные заглушки «скоро».
- **Глава 1 «Алфавит»**: 11 уровней по 3 буквы, уровень = один урок (`alphabet-01`, `alphabet-level-02…11`).
  Урок **собирается кодом** (`domain/model/LevelLesson.kt`, `LevelLessonBuilder` + `LetterMaterials`), 5 этапов:
  знакомство → различаем (что означает жест, найди жест ×2) → камера → повторение (пары, верно/нет ×2,
  быстрый раунд со 2-го уровня) → итог. Материал из `content/lessons/*.json` и `content/signs.csv`.
- **Глава 2 «Первые слова»**: `content/vocabulary/first-words.json`, уровни `words-01…05` по 3 слова
  (Приветствие, Да и нет, Я и ты, Вопросы, Знакомство) + `words-06` «Повторение».
  Собирается `domain/model/VocabularyLesson.kt`.
- Открытие глав (`domain/plan/ChapterGate.kt`): глава 2 открывается после `alphabet-01`, дальше главы
  чередуются; x2 XP за `words-01`.

### 1.4 Задания и проверка (`domain/model/Exercise.kt`, `domain/session/*`)

Типы: `WatchLearn`, `Recognize`, `ChooseSign`, `MatchPairs`, `TrueFalse`, `QuickRound`, `Recall`, `Practice`
(камера), `Conversation`, `LetterIntro`, `WordIntro`, `MaterialPending`. Неизвестный тип пропускается.

- `Grader`: ответы (вариант, жест, самооценка, камера, «не могу сейчас», пары, да/нет).
- `LessonSession`: ошибка возвращается через 2–3 задания, не больше 3 попыток, «с первого раза» без повторов.
- `AttemptOrder`: перемешивание по зерну (одно зерно на попытку), варианты для повтора.
- «Повтор ошибок» = урок `<id>~review`.

### 1.5 XP, серия, достижения, магазин

- XP (`XpRules`): знакомство 2, обычное 10, камера/пары/быстрый раунд 15, тренировка без ИИ 5,
  со 2-й попытки половина, пропуск 0; за урок +10, без ошибок ещё +5.
- `ReplayXp`: XP только за **первое** прохождение урока; повтор и `~review` дают 0; учёт старых
  уроков отдельных букв.
- Серия (`ProgressMath.streakDays`): дни подряд с уроком, считая сегодня или вчера; замороженные дни не рвут.
- Заморозка (`StreakFreezeRules`): 200 XP, максимум 2, нельзя «задним числом».
- Магазин (`Economy.kt`): баланс = заработано − потрачено, каталог из 16 предметов (часть «Скоро»).
- Достижения (`Achievements.kt`): 20 штук в 4 категориях, id стабильные, награды XP.

### 1.6 Хранение данных (Android)

- Room `SignoraDatabase`: `attempts`, `lesson_runs`, `xp_spends`, `inventory`, `equipped`, `freeze_uses`,
  `achievements`. **Всё считается из журналов** (XP, серия, пройденные уроки, слабые жесты).
- DataStore: профиль (`profile_json`), тема. SharedPreferences: язык интерфейса.
- WorkManager: ежедневное напоминание.

### 1.7 Ресурсы

- `res/drawable-nodpi/`: 13 PNG барса, логотип-плитка, wordmark, арт иконки.
- `res/font/nunito_variable.ttf`.
- `res/values/strings.xml` (ru, 471 строка) и `values-en/strings.xml` (en, 470).
- `content/lessons/alphabet-01.json`, `content/vocabulary/first-words.json`, `content/signs.csv` (33 буквы),
  `content/schema/lesson.schema.json`, `assets/mock/course-rsl.json` и mock-уроки.
- **Видео: нет ни одного.** Везде `placeholder` (серый блок + подсказка). Плеера в Android тоже нет.
- Иконки интерфейса: Material Icons (на iOS заменить на SF Symbols).

### 1.8 Камера и распознавание

- Приложение: `ui/camera/SignCameraView.kt` (CameraX, фронтальная, кадр → `Bitmap` + поворот).
- Контракт `core/recognition-api/SignRecognizer.kt`: `start(signId)`, `submit(frame)`, `result()`, `stop()`.
- Распознаватель Алихана (`recognition/`): MediaPipe Hand + Pose Landmarker → признаки 204 числа на кадр
  (`Features.kt`, эталон `ml/landmarks/normalize.py`) → окно 32 кадра → TFLite `alphabet_v2.tflite`
  (33 буквы, с зеркальной проверкой). Есть тест-вектор `parity_v1.json`.
- `app/recognition/RecognitionCoverage.kt`: жест вне модели = тренировка без ИИ (5 XP).

---

## 2. Архитектура iOS

Отдельная папка **`ios/`** в том же репозитории. Android не трогаем. Общее только содержимое `content/`
(читается, не копируется руками) и модели распознавания.

```
ios/
  Signify.xcodeproj            (генерирует XcodeGen из project.yml, чтобы не ссориться в git)
  project.yml
  Signify/                     приложение SwiftUI (Ассем)
    App/                       SignifyApp, корневая навигация, TabView
    DesignSystem/              токены, шрифт, кнопки, карточки, стикеры, эффекты
    Features/                  Onboarding, Home, Course, Lesson, Progress, Achievements, Shop, Settings, Auth
    Camera/                    AVFoundation-превью и кадры → SignRecognizer
    Resources/                 Assets.xcassets (барс, логотип, иконка), Nunito, Localizable.xcstrings
  Packages/
    SignifyCore/               чистый Swift без UI: модели, сборка уроков, Grader, LessonSession, XP,
                               серия, заморозка, магазин, достижения, парсеры JSON/CSV. Тесты.
    SignifyData/               хранение (JSON-файл; SwiftData отложен) и репозитории за протоколами
    RecognitionAPI/            протокол SignRecognizer + FakeSignRecognizer (общий контракт, Ассем и Алихан)
    Recognition/               MediaPipe + TFLite (зона Алихана)
  SignifyTests/, SignifyUITests/
```

Почему так:
- **SignifyCore на чистом Swift** собирается и тестируется на Linux/Windows (Swift есть и там), без Mac.
  Так тратим меньше минут macOS: вся логика уроков и XP проверяется бесплатно.
- Экраны: SwiftUI, `ObservableObject` и `@EnvironmentObject`, `NavigationStack`, `TabView`. Минимум iOS 16.2 (решение 2026-12-04: у Ассема iPhone на 16.2; `@Observable` и SwiftData из iOS 17 не используем).
- Зависимости только бесплатные: MediaPipeTasksVision и TensorFlowLite (LiteRT) для распознавания, XcodeGen
  для проекта. Остальное системное.

### 2.1 Хранение и будущая синхронизация

- **SwiftData** (системная, без зависимостей): те же журналы, что в Room, с теми же именами полей:
  `Attempt`, `LessonRun`, `XpSpend`, `InventoryItem`, `Equipped`, `FreezeUse`, `AchievementUnlock`.
  XP, серия, пройденные уроки, достижения **считаются из журналов**, как на Android. Отдельно «XP» не храним.
- Профиль и настройки (тема, язык, цель, напоминание): `UserDefaults` (профиль как JSON, как `profile_json`).
- Готовность к серверу:
  - у каждой записи журнала `id` (UUID), `createdAt`, `deviceId`, `syncedAt`;
  - записи только добавляются (не меняются) → два телефона сливаются простым объединением;
  - доступ к данным только через протоколы (`ProgressStore`, `EconomyStore`, `ProfileStore`), потом
    добавим `SupabaseSync` без правки экранов;
  - формат записи журнала стоит описать в `docs/contracts/progress-sync.md`, чтобы Android и iOS совпадали
    (это новый общий контракт: только с согласия Ассема и Алихана).
- Запасной вариант, если SwiftData будет капризничать: GRDB (SQLite, бесплатно), схема как в Room.

### 2.2 Контент

Скрипт сборки Xcode копирует в приложение `content/lessons/`, `content/vocabulary/`, `content/signs.csv`,
`app/src/main/assets/mock/course-rsl.json` (как делает Gradle). Руками JSON не дублируем.

### 2.3 Распознавание (зона Алихана, нужно согласовать)

- Протокол `SignRecognizer` на Swift = копия контракта (кадр `CVPixelBuffer` + ориентация вместо `Bitmap`).
- Реализация: MediaPipe Tasks iOS (Hand + Pose Landmarker, режим video), порт `Features.kt` на Swift,
  TFLite-модель та же `alphabet_v2.tflite` (и `words_v1` после PR #19).
- Проверка совпадения: тот же `parity_v1.json` должен давать те же числа на iOS.
- До готовности: `FakeSignRecognizer`/камера «тренировка без ИИ», как сейчас для неизвестных жестов.

---

## 3. Что переносим (по модулям)

| # | Компонент | Откуда (Android) | Куда (iOS) | Сложность |
|---|---|---|---|---|
| 1 | Модели курса, урока, словаря, парсеры JSON/CSV | `domain/model`, `data/content` | SignifyCore | средняя |
| 2 | Сборка уроков алфавита и слов | `LevelLesson.kt`, `VocabularyLesson.kt` | SignifyCore | высокая |
| 3 | Grader, LessonSession, AttemptOrder, повтор ошибок | `domain/session` | SignifyCore | высокая |
| 4 | XP, ReplayXp, ChapterGate (x2 XP) | `Grader.kt`, `ChapterGate.kt` | SignifyCore | низкая |
| 5 | Серия, минуты, заморозка | `ProgressMath`, `Economy.kt` | SignifyCore | низкая |
| 6 | Магазин, кошелёк | `Economy.kt` | SignifyCore | низкая |
| 7 | Достижения (20, id те же) | `Achievements.kt` | SignifyCore | средняя |
| 8 | Тест уровня, генератор плана | `placement`, `plan` | SignifyCore | низкая |
| 9 | Хранение журналов и настроек | Room, DataStore | SignifyData | средняя |
| 10 | Дизайн-система | `theme`, `designsystem` | DesignSystem | средняя |
| 11 | Онбординг (9 шагов), заставка | `onboarding`, `splash` | Features | средняя |
| 12 | Главная, курс (путь уровней), глава | `home`, `course` | Features | высокая (путь) |
| 13 | Урок: все 12 типов заданий, этапы, итог, стикеры | `lesson/*` | Features | высокая |
| 14 | Прогресс, альбом, достижения, магазин | `progress`, `achievements`, `shop` | Features | средняя |
| 15 | Настройки, тема, язык интерфейса | `settings`, `locale` | Features | низкая |
| 16 | Вход/гость (заглушка) | `auth` | Features | низкая |
| 17 | Напоминания | WorkManager | `UNUserNotificationCenter` | низкая |
| 18 | Камера | CameraX | AVFoundation | средняя |
| 19 | Распознавание | `recognition/` | Recognition (Алихан) | высокая |

Адаптация под iOS (без механического копирования): `TabView` и большие заголовки, свайп «назад»,
`.sheet` вместо полноэкранных диалогов, где уместно, SF Symbols, Dynamic Type, хаптика на верно/неверно,
системный запрос камеры и уведомлений. Бренд (цвета, Nunito, барс, «сочные» кнопки A+C) сохраняем.

## 4. Ресурсы, которые берём как есть

- 13 PNG барса, логотип-плитка, wordmark → `Assets.xcassets` (без изменений).
- Иконка приложения: из `ic_launcher_art.png` сделать 1024×1024 без прозрачности (iOS сам скругляет).
- `nunito_variable.ttf` → `UIAppFonts`.
- Тексты: 471 строка ru/en → `Localizable.xcstrings` скриптом (плейсхолдеры `%1$s` → `%@`, множественные формы).
- Контент: `content/*` и `course-rsl.json` (копируются при сборке).
- Модели: `alphabet_v2.tflite` + `labels.json`; `hand_landmarker.task` и `pose_landmarker_full.task`
  (качаются из Google при сборке, как на Android).
- Цветовые токены: из `Theme.kt` один в один в `Color+Signify.swift`.
- Тест-векторы: `parity_v1.json`; юнит-тесты Kotlin как образец для Swift-тестов.

## 5. Риски и проблемы

1. **Нет Mac.** Собрать iOS можно только на macOS. Бесплатно:
   - GitHub Actions `macos` раннер. Для приватного репо бесплатных ~2000 мин/мес, macOS считается ×10,
     то есть **~200 мин** (≈15–25 сборок). Поэтому логику тестируем на Linux/Windows, а Mac тратим
     только на сборку приложения и скриншоты в симуляторе.
   - Установка на iPhone: **Sideloadly** + бесплатный Apple ID. Приложение живёт **7 дней**, потом
     переподписать; максимум 3 своих приложения на телефоне.
   - Платная альтернатива: Apple Developer **$99/год** → TestFlight, App Store. Бюджет нулевой, поэтому позже.
2. **Нужен iPhone для камеры.** Симулятор не даёт камеру. Без iPhone распознавание не проверить.
3. **Две копии логики уроков** (Kotlin и Swift) могут разойтись. Защита: «золотые» тесты. Android
   выгружает собранные уроки и XP для фиксированных зёрен в JSON, iOS сверяет с ними. Любое изменение
   правил на Android = обновить файлы и iOS-тест упадёт, пока не поправим.
4. **Распознавание на iOS (Алихан).** MediaPipe для iOS ставится через CocoaPods (официального SPM нет),
   признаки надо считать бит-в-бит как в `Features.kt`; ориентация фронтальной камеры и зеркало отличаются
   от Android. Нужен его порт или его ревью. Также модели слов (#19) и пороги (#15) ещё не в `main`.
5. **Контракт `SignRecognizer`** на Swift — новый общий контракт. Меняем только с согласия Ассема и Алихана.
6. **Зоны в `CLAUDE.md`.** Нужна строка про `ios/` (кто владелец) и про `ios/Packages/Recognition` (Алихан).
   Это отдельный PR в правила.
7. **Решение не записано.** В `docs/stack.md` iOS «не сразу, KMP или Swift». Нужна запись в журнал:
   «iOS: нативный SwiftUI, отдельно от Android».
8. Мелочи: напоминания на iOS без WorkManager (локальные уведомления, до 64 штук); язык интерфейса на iOS
   обычно меняется в системных настройках, внутри приложения нужен свой переключатель; Material-иконки
   заменить на SF Symbols; тёмная тема и оба языка проверять в симуляторе.
9. Видео: на Android плеера нет, всё `placeholder`. На iOS делаем тот же серый блок, плеер (AVPlayer)
   добавим, когда появятся записи носителей.

## 6. Поэтапный план

Каждый этап = отдельная ветка и PR в `main`.

| Этап | Что делаем | Где проверяем | Готово, когда |
|---|---|---|---|
| 0. Решения | Запись в журнал решений, строка `ios/` в `CLAUDE.md`, текст контракта SignRecognizer для Swift на согласование с Алиханом | — | Ассем и Алихан «ок» |
| 1. Каркас | `ios/` с XcodeGen, пустое приложение с вкладками, GitHub Actions: сборка + тесты в симуляторе + .ipa без подписи | Actions (macOS) | .ipa ставится через Sideloadly |
| 2. Ядро | SignifyCore: модели, парсеры, сборка уроков, Grader, Session, XP, серия, заморозка, магазин, достижения + золотые файлы с Android | Linux (бесплатно) | все тесты зелёные, совпадение с Android |
| 3. Хранение | SignifyData (SwiftData), профиль/настройки, перезапуск сохраняет всё | симулятор | XP/серия/уроки живут после перезапуска |
| 4. Дизайн-система | токены, Nunito, кнопки, карточки, барс, эффекты, светлая/тёмная | скриншоты симулятора | сверка с макетами A+C |
| 5. Экраны | онбординг → главная → курс → урок (все типы заданий) → итог → прогресс, достижения, магазин, настройки, ru/en | симулятор | глава 1 и 2 проходятся целиком |
| 6. Камера | AVFoundation, разрешение, «тренировка без ИИ» (5 XP) через FakeSignRecognizer | iPhone (Sideloadly) | камера работает |
| 7. Распознавание | Алихан (или с его ревью): MediaPipe + TFLite + parity-тест | iPhone | буквы засчитываются ИИ |
| 8. Напоминания и полировка | уведомления, хаптика, доступность, иконка | iPhone | — |
| Потом | синхронизация через Supabase (общий формат журнала), TestFlight ($99/год) | — | — |

Оценка: этапы 1–5 примерно 2–3 недели работы с Claude, в основном из-за урока и пути уровней.
