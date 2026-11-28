# app/: Android-приложение

**Владелец: Ассем (Ерали).** Claude пишет здесь код вместе с ним.

## Что здесь
Экраны, уроки, прогресс, маскот, позже бэкенд (Supabase). Gradle-модуль `:app`.

## Можно
- Менять всё внутри `app/`.
- Читать уроки из `assets/lessons/` (их источник: `content/lessons/`, подключаются при сборке).
- Пользоваться `SignRecognizer` только через интерфейс из `core/recognition-api`.

## Нельзя
- Менять `recognition/`, `ml/`, `content/lessons/` (чужие зоны). Нужна правка: напиши владельцу.
- Менять `core/recognition-api/` и `content/schema/` без отдельного PR, одобренного Ассемом и Алиханом.
- Обращаться к MediaPipe или к классам из `recognition/` напрямую. Только `SignRecognizer`.

## Устройство
- Kotlin, Jetpack Compose, CameraX, kotlinx-serialization. Пакет `com.signora.app`.
- Выбор распознавателя в одном месте: `RecognizerProvider`. Пока там `FakeSignRecognizer`.
- Неизвестный `type` упражнения пропускать, не падать.
- `video: "placeholder"` показывать серым блоком.
- Тексты для ученика на русском, простые.

## Ветки
`app/<задача>`, например `app/lesson-screen`. PR в `main`. См. `docs/workflow.md`.
