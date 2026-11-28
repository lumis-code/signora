package com.signora.app.domain.profile

import kotlinx.serialization.Serializable

/** Зачем человек учит язык. Влияет на приоритет модулей в плане. */
@Serializable
enum class LearningGoal(val title: String, val subtitle: String) {
    COMMUNICATION("Общение", "С глухими и слабослышащими людьми"),
    EDUCATION("Образование", "Изучение языка, учёба"),
    WORK("Работа", "Профессиональное развитие"),
    PERSONAL("Личный интерес", "Просто интересно"),
}

/** Уровень по ощущениям ученика. */
@Serializable
enum class SelfLevel(val title: String) {
    NEW("Полный новичок"),
    FEW_SIGNS("Знаю несколько жестов"),
    BASICS("Знаю основы"),
    CONVERSANT("Уже могу общаться"),
}

/** Дневная цель в минутах. */
@Serializable
enum class DailyGoal(val minutes: Int, val title: String) {
    LIGHT(5, "5 минут"),
    REGULAR(10, "10 минут"),
    INTENSE(20, "15–20 минут"),
}

/** Итог теста уровня. */
@Serializable
data class PlacementResult(
    /** С какого модуля начинать. */
    val startModuleId: String,
    /** С какого урока внутри модуля (null = с первого). */
    val startLessonId: String? = null,
    val correct: Int,
    val total: Int,
    val takenAtMs: Long,
)

/** Время напоминания (часы и минуты по местному времени). */
@Serializable
data class ReminderTime(val hour: Int, val minute: Int)

/**
 * Профиль ученика. Собирается в онбординге, хранится на телефоне
 * (позже синхронизируется с Supabase). Пустые поля = шаг пропущен.
 */
@Serializable
data class UserProfile(
    val languageCode: String = "rsl",
    val goal: LearningGoal? = null,
    val selfLevel: SelfLevel? = null,
    val dailyGoal: DailyGoal = DailyGoal.REGULAR,
    val reminder: ReminderTime? = null,
    val placement: PlacementResult? = null,
    val onboardingCompleted: Boolean = false,
)
