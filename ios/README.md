# Signify для iOS (SwiftUI)

План: [`docs/plan.md`](docs/plan.md). Правила для Claude: [`CLAUDE.md`](CLAUDE.md).
Android-код не меняется: iOS берёт контент, строки, картинки и шрифт прямо из Android-путей.

## Устройство

| Папка | Что внутри | Проверено |
|---|---|---|
| `Packages/SignifyCore` | Модели, парсер уроков, сборка уровней, проверка ответов, сессия урока, XP, серия, заморозка, магазин, достижения, план, тест уровня, правила открытия глав, плюралы | Linux, 21 тест, совпадает с Android (золотые тесты) |
| `Packages/SignifyData` | Журнал попыток и уроков (как таблицы Room), кошелёк, покупки, заморозки, достижения, профиль и настройки. Хранилище: файл JSON (проверено) и SwiftData (компилируется, в работе не проверен) | Linux, 8 тестов (кроме SwiftData) |
| `Packages/RecognitionAPI` | Swift-контракт `SignRecognizer` (черновик, ждёт Алихана) и `FakeSignRecognizer` | Linux, 1 тест |
| `Packages/Recognition` | Место для распознавателя Алихана, пока пусто | — |
| `Signify/` | Приложение SwiftUI: вкладки, тема (цвета 1:1 с Android), маскот, локализация | собирается в Actions; экран глазами не смотрели |
| `SignifyTests/` | Тесты сборки приложения: контент, строки ru/en, картинки, шрифт | симулятор в Actions, 4 теста |
| `project.yml` | Проект Xcode через XcodeGen | Actions |
| `tools/` | `android_strings.py` (строки из Android), `make-golden.sh` (золотые файлы из Kotlin) | Linux |

## Как запускать

Тесты логики (Linux или Mac, нужен Swift 6):
```
swift test --package-path ios/Packages/SignifyCore
swift test --package-path ios/Packages/SignifyData
swift test --package-path ios/Packages/RecognitionAPI
```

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
| 0. Решения и документы | готово; контракт Swift ждёт «ок» Алихана |
| 1. Каркас | собирается в Actions (Xcode, симулятор iPhone 16 Pro, iOS 18.5), 4 теста приложения проходят; на iPhone не запускали |
| 2. Ядро SignifyCore | готово, совпадает с Android |
| 3. Хранение SignifyData | готово на файле JSON; SwiftData не проверен |
| 4. Дизайн-система | токены цвета, отступы, шрифт, маскот; компоненты (кнопки, карточки) впереди |
| 5. Экраны | не начато, во вкладках временная заглушка «Экран переносится с Android» |
| 6–8. Камера, распознавание, полировка | не начато (iPhone, Алихан) |

## Известные проблемы

- Иконка `AppIcon-1024.png` растянута из Android-иконки 252 px: будет мыльной. Нужна иконка 1024 px от художника.
- Распознавателя на iOS пока нет. По решению Ассема уроки собираются по модели алфавита, как
  на Android: все 11 уровней открыты, задания с камерой на месте, но проверка ИИ выключена
  (`RecognizerProvider.aiCheckEnabled` = false, камера = «Я потренировался», 5 XP). Алихан
  подключает распознаватель в `RecognizerProvider.create()`, больше ничего менять не нужно.
- `SwiftDataJournalStore` компилируется, но тестами не покрыт. Если он сломается,
  приложение работает на файловом хранилище (оно проверено).

## Что нужно от Mac / iPhone / Алихана

1. Сборка идёт в Actions сама при пуше в `ios/development` (macOS только с `[mac]` в коммите).
2. Поставить `.ipa` через Sideloadly на iPhone, проверить запуск, тему, язык.
3. Алихан: посмотреть `docs/contracts/sign-recognizer-swift.md` и дать «ок» или правки;
   потом распознаватель в `Packages/Recognition`.
