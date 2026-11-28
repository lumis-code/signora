# core/recognition-api: общий контракт распознавателя

**Владельцы: Ассем и Алихан вместе.** Это граница между приложением и распознаванием.

- Здесь только интерфейс `SignRecognizer`, классы `FrameInput`, `SignResult`
  и заглушка `FakeSignRecognizer`. Никакой логики MediaPipe, никаких экранов.
- Любое изменение `SignRecognizer.kt`, `FrameInput` или `SignResult` ломает обе стороны.
  Не меняй их в рамках обычной задачи. Если изменение нужно: опиши его текстом,
  сделай отдельную ветку `contract/...` и PR, который одобрят оба.
- Обновляй вместе с кодом описание в `docs/contracts/sign-recognizer.md`.
- Gradle-модуль: `:core:recognition-api` (Android library). Зависит только от Android SDK.
