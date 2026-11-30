package com.signora.app.domain.model

import kotlin.random.Random

/**
 * Урок одной буквы дактиля по общему шаблону — тот же ход, что у урока «А»:
 *
 * 1. Знакомство с буквой (видео жеста — заглушка, пока носители его не записали).
 * 2. «Какая это буква?» — варианты: эта буква и две другие буквы того же уровня.
 * 3. Практика перед камерой (тот же экран камеры; пока без ИИ-проверки).
 *
 * Учебный материал не выдумываем: видео — "placeholder", объяснений жеста нет.
 * Когда Акбота добавит настоящий файл урока с тем же id (content/lessons/<id>.json),
 * он заменит шаблон автоматически: настоящий файл всегда важнее.
 */
object LetterLessonTemplate {
    const val PLACEHOLDER_VIDEO = "placeholder"

    /** [level] — уровень, в который входит буква (его буквы становятся вариантами ответа). */
    fun build(letter: LetterRef, level: LessonRef, language: String): Lesson {
        val options = level.letters.map { it.char }.distinct()
        // Порядок вариантов перемешан, но стабилен для урока: верный ответ не всегда первый.
        val choices = if (options.size >= 2 && letter.char in options) options.shuffled(Random(letter.lessonId.hashCode())) else listOf(letter.char)
        return Lesson(
            id = letter.lessonId,
            title = letter.char,
            language = language,
            mock = false,
            scaffold = true,
            exercises = buildList {
                add(Exercise.WatchLearn(letter.signId, PLACEHOLDER_VIDEO, meaning = letter.char, explanation = null))
                // Вопрос с одним вариантом бессмыслен: без других букв уровня его не задаём.
                if (choices.size >= 2) add(Exercise.Recognize(letter.signId, PLACEHOLDER_VIDEO, choices, letter.char, explanation = null))
                add(Exercise.Practice(letter.signId, PLACEHOLDER_VIDEO, hint = null, explanation = null))
            },
        )
    }

    /** Найти букву урока в курсе (вместе с её уровнем). */
    fun find(course: Course, lessonId: String): Pair<LetterRef, LessonRef>? =
        course.modules.asSequence().flatMap { it.lessons.asSequence() }
            .firstNotNullOfOrNull { level -> level.letters.firstOrNull { it.lessonId == lessonId }?.let { it to level } }

    /** id уроков всех букв курса. */
    fun lessonIds(course: Course): Set<String> =
        course.modules.flatMap { it.lessons }.flatMap { it.letters }.map { it.lessonId }.filter { it.isNotEmpty() }.toSet()
}
