package com.signora.app.domain.placement

import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.profile.PlacementResult

/**
 * Короткий тест уровня. Берёт задания «узнай жест» из уроков курса по порядку
 * (от лёгких к сложным) и останавливается после двух ошибок подряд.
 *
 * Важно: пока контент демонстрационный, тест ничего реально не измеряет.
 * Настоящие задания для теста подберёт Акбота с носителем РЖЯ.
 */
class PlacementTest(private val course: Course, lessons: List<Lesson>, maxItems: Int = 8) {

    data class Item(val lessonId: String, val moduleId: String, val exercise: Exercise.Recognize, val mock: Boolean)

    val items: List<Item>

    /** Меньше [MIN_ITEMS] вопросов — тест ничего не скажет, честнее его не проводить. */
    val isMeaningful: Boolean get() = items.size >= MIN_ITEMS

    init {
        val byId = lessons.associateBy { it.id }
        val candidates = course.modules.filterNot { it.stub }.flatMap { module ->
            module.lessons.mapNotNull { ref ->
                // Уровень из букв: берём урок первой буквы с настоящим материалом.
                // Уроки-шаблоны (жест заглушкой) в тест не берём: по ним нельзя ничего проверить.
                val lesson = (listOf(ref.id) + ref.letters.map { it.lessonId })
                    .firstNotNullOfOrNull { id -> byId[id]?.takeIf { !it.scaffold } }
                lesson?.exercises?.filterIsInstance<Exercise.Recognize>()?.firstOrNull()
                    ?.let { Item(ref.id, module.id, it, lesson.mock) }
            }
        }
        // Равномерно по курсу, не больше maxItems.
        items = if (candidates.size <= maxItems) candidates
        else List(maxItems) { i -> candidates[i * candidates.size / maxItems] }
    }

    private var index = 0
    private var correct = 0
    private var streakWrong = 0
    private var firstFailed: Item? = null

    val current: Item? get() = if (isFinished) null else items[index]

    /** Последний заданный вопрос (чтобы показать его с ответом). */
    val lastAsked: Item? get() = items.getOrNull(index - 1)
    val position: Int get() = index
    val isFinished: Boolean get() = index >= items.size || streakWrong >= 2

    fun answer(option: String): Boolean {
        val item = current ?: return false
        val ok = option == item.exercise.answer
        if (ok) {
            correct++
            streakWrong = 0
        } else {
            streakWrong++
            if (firstFailed == null) firstFailed = item
        }
        index++
        return ok
    }

    companion object {
        const val MIN_ITEMS = 3
    }

    /** Старт: модуль и урок первого задания с ошибкой; без ошибок — последний модуль с уроками. */
    fun result(nowMs: Long): PlacementResult {
        val failed = firstFailed
        val firstModule = course.modules.first()
        val (moduleId, lessonId) = when {
            failed != null -> failed.moduleId to failed.lessonId
            items.isNotEmpty() -> items.last().moduleId to items.last().lessonId
            else -> firstModule.id to null
        }
        return PlacementResult(
            startModuleId = moduleId,
            startLessonId = lessonId,
            correct = correct,
            total = index,
            takenAtMs = nowMs,
        )
    }
}
