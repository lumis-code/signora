# app/: Android-приложение Signora

Kotlin + Jetpack Compose. Пакет `com.signora.app`. Владелец: Ассем (Ерали).

## Как запустить

### Что нужно один раз
1. **Android Studio** (бесплатно): https://developer.android.com/studio
   При первом запуске выбери **Standard** и нажимай **Next**: он сам скачает Android SDK.
   Java отдельно ставить не нужно, она внутри Android Studio.
2. Открой в Android Studio папку репозитория (`signora`, корень, не `app/`).
   Подожди, пока внизу закончится **Gradle sync** (первый раз долго: качает библиотеки).

### Запуск на телефоне
1. На телефоне: **Настройки → О телефоне → 7 раз нажать «Номер сборки»**.
   Появится раздел «Для разработчиков».
2. **Настройки → Для разработчиков → Отладка по USB**: включить.
3. Подключи телефон кабелем, на телефоне нажми «Разрешить отладку».
4. В Android Studio сверху выбери свой телефон и нажми зелёную кнопку **▶ Run**.

### Запуск в эмуляторе
**Device Manager → + → Create Virtual Device → Pixel → Next → Finish**, затем ▶ Run.

### Из терминала (без Android Studio)
```powershell
.\gradlew.bat assembleDebug      # собрать APK: app\build\outputs\apk\debug\
.\gradlew.bat installDebug       # поставить на подключённый телефон
.\gradlew.bat testDebugUnitTest  # тесты
```
Для терминала нужны `JAVA_HOME` (можно Java из Android Studio: `...\Android Studio\jbr`)
и `ANDROID_HOME` (обычно `%LOCALAPPDATA%\Android\Sdk`).

## Как устроено

```
com.signora.app
├── MainActivity, SignoraApp       запуск приложения
├── AppContainer                   все зависимости в одном месте (+ resetAll)
├── domain/        ЧИСТЫЙ Kotlin, без Android, покрыт unit-тестами
│   ├── model/     LanguageProfile, Course → CourseModule → Lesson, 6 типов Exercise
│   ├── profile/   UserProfile: цель, уровень, дневная цель, напоминание, тест уровня
│   ├── session/   LessonSession (движок урока), Grader (проверка), XpRules
│   ├── plan/      PlanGenerator (личный план)
│   ├── placement/ PlacementTest (тест уровня)
│   ├── check/     CheckResult: распознан ли жест + оценка по параметрам (на будущее)
│   └── progress/  Attempt, LessonRun, ProgressSummary, ProgressMath
├── data/
│   ├── content/   ContentParser (формат урока v1 и v2), AssetContentRepository
│   ├── db/        Room: журнал попыток и пройденных уроков
│   ├── progress/  RoomAttemptLog: запись попыток, сводка прогресса
│   ├── profile/   профиль в DataStore
│   ├── reminder/  ежедневное напоминание (WorkManager)
│   └── auth/      вход (пока заглушка на телефоне)
├── recognition/
│   ├── RecognizerProvider   ЕДИНСТВЕННОЕ место выбора распознавателя
│   └── SignCheck            адаптер SignRecognizer → CheckResult
└── ui/
    ├── designsystem/  кнопки, карточки, состояния загрузки/ошибки, плашка ДЕМО, видео
    ├── theme/         цвета, шрифты, отступы
    ├── onboarding/    7 шагов: приветствие → цель → уровень → время → напоминание → тест → план
    ├── home/          главная: цель на сегодня, «Продолжить», модули
    ├── lesson/        урок, панель ответа, итог, повтор ошибок; exercise/ — 6 типов заданий
    ├── camera/        превью камеры и кадры для распознавателя
    ├── progress/      прогресс и профиль
    └── auth/          регистрация и вход
```

**Уроки.** Настоящие уроки из `content/lessons/` (зона Акботы) при сборке копируются в
`assets/lessons/`. Демо-уроки (MOCK DATA) лежат в `app/src/main/assets/mock/` и
генерируются скриптом `python app/tools/gen_mock_content.py`. Настоящий урок с тем же id
всегда важнее демо. Неизвестный тип задания пропускается, `video: "placeholder"` — серый блок.

**MOCK DATA.** В демо только буквы дактиля, видео-заглушки и никаких описаний формы руки.
Всё помечено `"mock": true` и плашкой «ДЕМО» в приложении. Модули 2–8 — заглушки «скоро».

**Курс.** `assets/mock/course-rsl.json`: модули, их порядок и цели. Новый жестовый язык =
новая запись в `Languages` + свой файл курса. Языки независимы: общей грамматики код не предполагает.

**Шесть типов заданий.** `watch_learn`, `recognize`, `choose_sign`, `recall`, `practice`,
`conversation`. Старые типы контракта читаются как новые: `watch_and_pick` → `recognize`,
`repeat_on_camera` → `practice`. Новый формат (v2) пока только в демо, в общий контракт
его добавим отдельным PR с согласия Алихана.

**Распознавание.** Экран урока знает только `SignCheck` и `CheckResult`. Цепочка кадров:
`SignCameraView → LessonViewModel.onFrame → SignCheck → SignRecognizer`. Сейчас работает
`FakeSignRecognizer`. Подключить настоящий: одна строка в `RecognizerProvider.kt` +
`implementation(project(":recognition"))`.

**Прогресс.** Каждая попытка пишется в Room. XP, пройденные уроки, серия дней, минуты за день
и слабые жесты считаются из журнала. Для Supabase добавим синхронизацию, экраны не изменятся.

## Тесты
```powershell
.\gradlew.bat testDebugUnitTest          # 27 быстрых тестов логики
.\gradlew.bat connectedDebugAndroidTest  # UI-тест главного пути (нужен эмулятор или телефон)
```

## Что дальше
- Интервальное повторение и урок «Трудные жесты» (журнал уже собирается).
- Видео жестов от носителей (когда решим, где хранить).
- Supabase: аккаунты и синхронизация прогресса.
- Оценка качества жеста по параметрам (вместе с Алиханом).
