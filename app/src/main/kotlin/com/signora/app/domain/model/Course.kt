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
 * Буква дактиля: символ и id жеста (как в уроках и content/signs.csv).
 * Уровень из букв — один урок на все свои буквы (id уровня = id урока).
 * [legacyLessonId] — id старого урока одной буквы (версия, где у каждой буквы был свой урок):
 * по нему старые прохождения засчитываются уровню, а XP не начисляется дважды.
 */
data class LetterRef(val char: String, val signId: String, val legacyLessonId: String = "")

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
     * Этап каждого задания (тот же размер, что [exercises]) — у урока уровня из букв.
     * Пусто у обычных уроков.
     */
    val stages: List<LessonStage> = emptyList(),
    /** Уровень из букв: номер и буквы с отметкой, есть ли для них учебный материал. */
    val level: LevelInfo? = null,
    /** Уровень главы из слов: номер и слова (новые и повторяемые). */
    val vocabulary: VocabularyInfo? = null,
) {
    fun stageAt(index: Int): LessonStage? = stages.getOrNull(index)
}
