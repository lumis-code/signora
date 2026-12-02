package com.signora.app.domain.plan

import com.signora.app.domain.model.Course
import com.signora.app.domain.model.CourseModule
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.UserProfile

/** Личный учебный план. */
data class LearningPlan(
    val startModule: CourseModule,
    /** Следующий урок к прохождению (null, если всё пройдено или уроков ещё нет). */
    val nextLessonId: String?,
    val lessonsPerDay: Int,
    /** Модули в порядке приоритета для цели ученика (заглушки в конце). */
    val focusModules: List<CourseModule>,
)

/**
 * Строит план из профиля, курса и прогресса. Простые понятные правила;
 * в Phase 4 сюда добавятся повторения и слабые темы.
 */
object PlanGenerator {

    fun lessonsPerDay(goal: DailyGoal): Int = when (goal) {
        DailyGoal.LIGHT -> 1
        DailyGoal.REGULAR -> 2
        DailyGoal.INTENSE -> 3
    }

    /**
     * Уровень из букв — один урок (id уровня). Для совместимости он считается пройденным и тогда,
     * когда в старой версии были пройдены уроки всех его букв по отдельности.
     * Возвращает множества с добавленными id таких уровней.
     */
    fun levelSets(course: Course, available: Set<String>, completed: Set<String>): Pair<Set<String>, Set<String>> {
        val levels = course.modules.flatMap { it.lessons }.filter { it.letters.isNotEmpty() }
        val done = levels.filter { l ->
            l.id in completed || l.letters.all { it.legacyLessonId.isNotEmpty() && it.legacyLessonId in completed }
        }.map { it.id }
        return available to (completed + done)
    }

    fun build(
        profile: UserProfile,
        course: Course,
        availableLessonIds: Set<String>,
        completedLessonIds: Set<String>,
    ): LearningPlan {
        // Уровни из букв учитываем по их буквам (см. levelSets).
        val (allAvailable, completed) = levelSets(course, availableLessonIds, completedLessonIds)
        // Закрытые уровни главы 2 (ChapterGate) в план не попадают.
        val available = allAvailable - ChapterGate.locked(course, completed)
        val modules = course.modules
        val start = profile.placement?.startModuleId?.let { id -> modules.firstOrNull { it.id == id } }
            ?: modules.first()

        val goal = profile.goal
        val focus = modules.withIndex()
            .sortedWith(
                compareBy<IndexedValue<CourseModule>> { it.value.stub }
                    .thenBy { if (goal != null && goal in it.value.goals) 0 else 1 }
                    .thenBy { it.index },
            )
            .map { it.value }

        // Следующий урок: идём по курсу от стартового модуля (и с урока из теста уровня),
        // берём первый существующий и непройденный.
        val startLesson = profile.placement?.startLessonId
        val ordered = modules.drop(modules.indexOf(start)).flatMap { it.lessons }
        // id из теста может быть старым id урока буквы: ищем уровень, в который он входит.
        val startRef = startLesson?.let { id -> ordered.firstOrNull { r -> r.id == id || r.letters.any { it.legacyLessonId == id } }?.id }
        val fromStart = startRef?.let { id -> ordered.dropWhile { it.id != id }.ifEmpty { ordered } } ?: ordered
        val next = fromStart.firstOrNull { it.id in available && it.id !in completed }
            ?: ordered.firstOrNull { it.id in available && it.id !in completed }

        return LearningPlan(
            startModule = start,
            nextLessonId = ChapterGate.interleave(course, available, completed, next?.id),
            lessonsPerDay = lessonsPerDay(profile.dailyGoal),
            focusModules = focus,
        )
    }
}
