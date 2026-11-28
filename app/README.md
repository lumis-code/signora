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
├── MainActivity, SignoraApp      запуск приложения
├── AppContainer                  все зависимости в одном месте
├── data/
│   ├── lesson/   Lesson, LessonParser, LessonRepository   уроки из assets/lessons/
│   ├── course/   Course, CourseCatalog                     язык → курс → модули → уроки
│   ├── progress/ ProgressRepository                        прогресс и очки (DataStore)
│   └── auth/     AuthRepository                            вход (пока заглушка)
├── recognition/RecognizerProvider  ЕДИНСТВЕННОЕ место выбора распознавателя
└── ui/
    ├── onboarding/  приветствие (3 страницы)
    ├── auth/        регистрация и вход
    ├── home/        главная: модули и уроки
    ├── lesson/      прохождение урока
    ├── camera/      превью камеры и кадры для распознавателя
    ├── progress/    прогресс
    └── theme/       цвета
```

**Уроки.** Файлы из `content/lessons/` (зона Акботы) при сборке копируются в
`assets/lessons/` (задача `copyLessons` в `build.gradle.kts`). Приложение их только читает.
Неизвестный тип упражнения пропускается, `video: "placeholder"` показывается серым блоком.

**Курсы.** Пока заданы в `CourseCatalog.kt`. Урок, у которого ещё нет файла, показывается
как «скоро». Новый жестовый язык = новый `Course` с другим `language` (`kzsl` и т.д.).

**Распознавание.** Экран урока знает только интерфейс `SignRecognizer`
(`core/recognition-api`). Камера отдаёт кадры в `LessonViewModel.onFrame`, тот передаёт их
распознавателю. Сейчас работает `FakeSignRecognizer`. Подключение настоящего:
одна строка в `RecognizerProvider.kt` + зависимость `implementation(project(":recognition"))`.

**Вход и прогресс.** Сейчас хранятся на телефоне. Для Supabase добавим
`SupabaseAuthRepository` и `SupabaseProgressRepository` и заменим их в `AppContainer`.
Экраны менять не придётся.

## Что дальше
- Видео жестов (когда решим, где хранить).
- Supabase: аккаунты и синхронизация прогресса.
- Маскот и подсказки.
- Серии дней (streak), напоминания.
