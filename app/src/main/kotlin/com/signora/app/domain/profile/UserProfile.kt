package com.signora.app.domain.profile

import kotlinx.serialization.Serializable

/** Зачем человек учит язык. Влияет на приоритет модулей в плане. */
@Serializable
enum class LearningGoal { COMMUNICATION, EDUCATION, WORK, PERSONAL }

/** Уровень по ощущениям ученика. */
@Serializable
enum class SelfLevel { NEW, FEW_SIGNS, BASICS, CONVERSANT }

/** Дневная цель в минутах. */
@Serializable
enum class DailyGoal(val minutes: Int) {
    LIGHT(5),
    REGULAR(10),
    INTENSE(20),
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
    /**
     * Изучаемый ЖЕСТОВЫЙ язык (id из SignLanguages: "rsl", "asl", "bsl").
     * Имя поля оставлено прежним, чтобы старые профили читались без миграции.
     * Язык интерфейса хранится отдельно (AppLocaleStore) и сюда не попадает.
     */
    val languageCode: String = "rsl",
    val goal: LearningGoal? = null,
    val selfLevel: SelfLevel? = null,
    val dailyGoal: DailyGoal = DailyGoal.REGULAR,
    val reminder: ReminderTime? = null,
    val placement: PlacementResult? = null,
    val onboardingCompleted: Boolean = false,
)

/** Изучаемый жестовый язык (понятное имя для [UserProfile.languageCode]). */
val UserProfile.signLanguageId: String get() = languageCode
