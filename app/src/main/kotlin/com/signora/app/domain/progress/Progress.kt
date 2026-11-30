package com.signora.app.domain.progress

/**
 * Одна попытка ответа. Из этих событий считается всё остальное:
 * XP, пройденные уроки, слабые жесты, интервальное повторение (Phase 4), аналитика.
 */
data class Attempt(
    val timestampMs: Long,
    val language: String,
    val lessonId: String,
    val exerciseType: String,
    /** Основной жест задания (null, если задание не про один жест). */
    val signId: String?,
    val correct: Boolean,
    /** Оценка 0..1, если её дал распознаватель или самооценка. */
    val score: Float?,
    /** 1 = с первого раза, 2 = после ошибки и т.д. */
    val attemptNumber: Int,
)

/** Итог одного прохождения урока. */
data class LessonRun(
    val lessonId: String,
    val language: String,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val xp: Int,
    val correctFirstTry: Int,
    val graded: Int,
    /**
     * Старые уроки отдельных букв этого уровня (не сохраняется): нужен, чтобы не дать XP
     * второй раз за те же буквы.
     */
    val legacyIds: Set<String> = emptySet(),
)

/** Сводка прогресса для экранов. */
data class ProgressSummary(
    val totalXp: Int = 0,
    val completedLessonIds: Set<String> = emptySet(),
    val todayMinutes: Int = 0,
    val streakDays: Int = 0,
    /** Жесты, в которых ученик чаще ошибается (для повторения). */
    val weakSignIds: List<String> = emptyList(),
    /** Жесты, которые ученик тренировал перед камерой (без ИИ-проверки). Не «выучены», не «проверены». */
    val practisedSignIds: Set<String> = emptySet(),
    /** Жесты, которые засчитал распознаватель (ИИ). Не «освоение». */
    val aiVerifiedSignIds: Set<String> = emptySet(),
)
