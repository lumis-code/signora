# ios/: правила для Claude

iOS-версия Signify на SwiftUI. Отдельное приложение, Android-код (`app/`) не трогаем.
План: [`docs/plan.md`](docs/plan.md). Статус и как запускать: [`README.md`](README.md).

## Зоны
- `ios/` кроме `Packages/Recognition/`: Ассем (с Claude).
- `Packages/Recognition/`: Алихан. Не пиши туда ML-код без него.
- `Packages/RecognitionAPI/`: общий контракт (Ассем **и** Алихан), одобрен,
  описание в `docs/contracts/sign-recognizer-swift.md`.

## Правила
1. Логика (уроки, XP, серия, магазин, достижения, открытие глав) живёт в `SignifyCore`
   и обязана совпадать с Android. Проверка: золотые тесты (`Tests/.../Golden/*.json`),
   их делает настоящий Kotlin-код из `app/` скриптом `tools/make-golden.sh`.
   Поменялась логика в Android: перегенерируй золотые файлы и поправь Swift.
2. Контент, строки, картинки, шрифт берём **из Android-путей** (см. `project.yml`), не копируем.
   Строки: `tools/android_strings.py` делает `Localizable.strings` из `strings.xml` при сборке.
3. Не придумывай уроки, жесты и правила открытия глав.
4. Код, который не проверен на Mac/симуляторе, помечай в README как «не проверено».
5. Временные экраны помечай явно (`InDevelopmentView`).
