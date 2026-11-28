package com.signora.app.domain.model

import com.signora.app.domain.profile.LearningGoal

/**
 * Программа обучения одного языка: курс → модули → уроки.
 * Порядок и состав модулей задаёт файл курса, а не код.
 */
data class Course(
    val id: String,
    val language: String,
    val title: String,
    val modules: List<CourseModule>,
    /** MOCK DATA: структура курса демонстрационная, её утвердит Акбота. */
    val mock: Boolean,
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

data class LessonRef(val id: String, val title: String)

/** Урок, готовый к прохождению. */
data class Lesson(
    val id: String,
    val title: String,
    val language: String,
    val exercises: List<Exercise>,
    /** MOCK DATA: жесты демонстрационные, не эталон. */
    val mock: Boolean,
)
