# Контракт 1: формат урока

**Общий контракт.** Меняется только отдельным PR с одобрением Ассема и Алихана
(и с участием Акботы, потому что она пишет уроки).

- Машинное описание: [`content/schema/lesson.schema.json`](../../content/schema/lesson.schema.json)
- Пример: [`content/lessons/alphabet-01.json`](../../content/lessons/alphabet-01.json)
- Уроки лежат в `content/lessons/`. При сборке они попадают в приложение как `assets/lessons/`.

## Пример

```json
{
  "id": "alphabet-01",
  "title": "Дактиль: первые буквы",
  "language": "rsl",
  "exercises": [
    { "type": "watch_and_pick", "signId": "letter_a", "video": "placeholder",
      "options": ["А", "Б", "В"], "answer": "А" },
    { "type": "repeat_on_camera", "signId": "letter_a", "video": "placeholder",
      "mascotHint": "Покажи букву А перед камерой" }
  ]
}
```

## Правила

- `id` урока совпадает с именем файла: `alphabet-01` → `alphabet-01.json`.
- `signId` один и тот же для урока, видео и распознавателя. Список всех `signId`
  в `content/signs.csv`.
- `language`: `rsl` (русский ЖЯ) или `kzsl` (казахский ЖЯ). Это разные языки.
- Новый тип упражнения = новое значение `type`. Неизвестный тип приложение пропускает,
  поэтому старое приложение не ломается от новых уроков.
- `video: "placeholder"` значит серый блок вместо видео.

## Типы упражнений сейчас

| `type` | Поля | Что делает |
|---|---|---|
| `watch_and_pick` | `signId`, `video`, `options`, `answer` | посмотри видео и выбери ответ |
| `repeat_on_camera` | `signId`, `video`, `mascotHint` (необязательно) | повтори жест перед камерой |
