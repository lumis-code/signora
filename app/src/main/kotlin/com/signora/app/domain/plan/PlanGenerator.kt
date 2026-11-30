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
     * Уровни из букв (дактиль) проходятся по буквам: у каждой буквы свой урок.
     * Уровень доступен, если можно пройти хоть одну его букву, и пройден, когда пройдены все.
     * Возвращает множества с добавленными id таких уровней.
     */
    fun levelSets(course: Course, available: Set<String>, completed: Set<String>): Pair<Set<String>, Set<String>> {
        val levels = course.modules.flatMap { it.lessons }.filter { it.letters.isNotEmpty() }
        val avail = levels.filter { l -> l.letters.any { it.lessonId in available } }.map { it.id }
        val done = levels.filter { l -> l.letters.all { it.lessonId in completed } }.map { it.id }
        return (available + avail) to (completed + done)
    }

    fun build(
        profile: UserProfile,
        course: Course,
        availableLessonIds: Set<String>,
        completedLessonIds: Set<String>,
    ): LearningPlan {
        // Уровни из букв учитываем по их буквам (см. levelSets).
        val (available, completed) = levelSets(course, availableLessonIds, completedLessonIds)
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
        // id из теста может быть id урока буквы (или старым id уровня): ищем уровень, в который он входит.
        val startRef = startLesson?.let { id -> ordered.firstOrNull { r -> r.id == id || r.letters.any { it.lessonId == id } }?.id }
        val fromStart = startRef?.let { id -> ordered.dropWhile { it.id != id }.ifEmpty { ordered } } ?: ordered
        val next = fromStart.firstOrNull { it.id in available && it.id !in completed }
            ?: ordered.firstOrNull { it.id in available && it.id !in completed }

        return LearningPlan(
            startModule = start,
            nextLessonId = next?.id,
            lessonsPerDay = lessonsPerDay(profile.dailyGoal),
            focusModules = focus,
        )
    }
}
