package com.signora.app.data.lesson

/**
 * Урок в том виде, в каком его видит приложение.
 * Формат файла: docs/contracts/lesson-format.md (общий контракт, здесь не меняем).
 */
data class Lesson(
    val id: String,
    val title: String,
    /** "rsl" — русский ЖЯ, "kzsl" — казахский ЖЯ. Разные языки. */
    val language: String,
    val exercises: List<Exercise>,
)

/** Упражнение. Новый тип = новый подкласс + ветка в [LessonParser]. */
sealed interface Exercise {
    val signId: String
    val video: String

    /** Посмотри видео и выбери ответ. */
    data class WatchAndPick(
        override val signId: String,
        override val video: String,
        val options: List<String>,
        val answer: String,
    ) : Exercise

    /** Повтори жест перед камерой. Проверяет SignRecognizer. */
    data class RepeatOnCamera(
        override val signId: String,
        override val video: String,
        val mascotHint: String?,
    ) : Exercise
}

/** "placeholder" вместо видео: показываем серый блок. */
val Exercise.hasVideo: Boolean get() = video != PLACEHOLDER_VIDEO

const val PLACEHOLDER_VIDEO = "placeholder"
