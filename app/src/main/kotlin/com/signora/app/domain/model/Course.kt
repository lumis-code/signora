package com.signora.app.domain.model

import com.signora.app.domain.profile.LearningGoal

/**
 * Программа обучения одного языка: курс → главы (modules) → уровни (lessons).
 * Пример: Глава 1 «Алфавит» → Уровень 1 «Буква А» → урок с заданиями.
 * Порядок и состав глав задаёт файл курса, а не код.
 */
data class Course(
    val id: String,
    val language: String,
    val title: String,
    val modules: List<CourseModule>,
    /** MOCK DATA: структура курса демонстрационная, её утвердит Акбота. */
    val mock: Boolean,
    /** Демо-уроки (MOCK DATA) вне курса: показываем только в Настройках. */
    val demoLessonIds: List<String> = emptyList(),
)

data class CourseModule(
    val id: String,
    val title: String,
    val description: String,
    /** «После модуля ты сможешь…». */
    val outcomes: List<String>,
    /** Для каких целей ученика модуль в приоритете. */
    val goals: Set<LearningGoal>,
    val lessons: List<LessonRef>,
    /** Заглушка: уроков ещё нет, показываем «скоро». */
    val stub: Boolean,
)

/** Уровень главы. Файла урока может ещё не быть: тогда уровень «В разработке». */
data class LessonRef(
    val id: String,
    val title: String,
    val goal: String? = null,
    /** Буквы, которые этот уровень учит (для глав с дактилем), в порядке курса. */
    val letters: List<LetterRef> = emptyList(),
)

/**
 * Буква дактиля: символ, id жеста (как в уроках и content/signs.csv) и id её урока.
 * У каждой буквы свой урок и свой прогресс.
 */
data class LetterRef(val char: String, val signId: String, val lessonId: String = "")

/**
 * Какие буквы уровня реально можно выучить: жест буквы есть в настоящем (не демо) файле урока.
 * Остальные — заглушки «скоро»: материал для них ещё не записан носителями.
 */
fun LessonRef.readyLetters(realLessonSignIds: Set<String>): List<LetterRef> =
    letters.filter { it.signId in realLessonSignIds }

/** Урок, готовый к прохождению. */
data class Lesson(
    val id: String,
    val title: String,
    val language: String,
    val exercises: List<Exercise>,
    /** MOCK DATA: жесты демонстрационные, не эталон. */
    val mock: Boolean,
    /**
     * Урок собран по шаблону (LetterLessonTemplate): ход урока настоящий, а учебного
     * материала (видео, описания жеста) ещё нет. Это не демо и не проверенный урок.
     */
    val scaffold: Boolean = false,
)
