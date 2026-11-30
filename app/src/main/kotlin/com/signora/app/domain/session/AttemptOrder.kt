package com.signora.app.domain.session

import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LessonStage
import kotlin.random.Random

/**
 * Случайный порядок для одной попытки урока. Всё решается ОДИН раз в начале попытки
 * по зерну [seed] (зерно хранится в SavedStateHandle экрана, поэтому при повороте экрана
 * или возврате в приложение порядок не меняется). В тестах зерно задаётся явно.
 *
 * - Порядок вопросов перемешивается внутри этапов «Различаем» и «Повторение».
 *   Знакомство и камера идут по порядку букв (А, Б, В).
 * - Варианты ответа перемешиваются у каждого вопроса. Если та же буква спрашивается
 *   второй раз, верный ответ ставится на другое место, а порядок букв в повторении
 *   отличается от первого этапа (когда вопросов больше одного).
 */
object AttemptOrder {
    fun prepare(lesson: Lesson, seed: Long): Lesson {
        val rng = Random(seed)
        val indices = lesson.exercises.indices.toMutableList()
        if (lesson.stages.size == lesson.exercises.size) {
            val recognize = shuffleBlock(indices, lesson, LessonStage.RECOGNIZE, rng, avoid = null)
            shuffleBlock(indices, lesson, LessonStage.REVIEW, rng, avoid = recognize)
            LessonStage.entries.filter { it.shuffled && it != LessonStage.RECOGNIZE && it != LessonStage.REVIEW }
                .forEach { shuffleBlock(indices, lesson, it, rng, avoid = null) }
        }
        val answerPos = mutableMapOf<String, Int>()
        val exercises = indices.map { i -> shuffleOptions(lesson.exercises[i], rng, answerPos) }
        val stages = if (lesson.stages.size == lesson.exercises.size) indices.map { lesson.stages[it] } else lesson.stages
        return lesson.copy(exercises = exercises, stages = stages)
    }

    /** Перемешать индексы одного этапа на месте. Возвращает порядок жестов этапа. */
    private fun shuffleBlock(
        indices: MutableList<Int>,
        lesson: Lesson,
        stage: LessonStage,
        rng: Random,
        avoid: List<String?>?,
    ): List<String?> {
        val positions = indices.indices.filter { lesson.stages[indices[it]] == stage }
        if (positions.isEmpty()) return emptyList()
        var block = positions.map { indices[it] }.shuffled(rng)
        fun signs(b: List<Int>) = b.map { lesson.exercises[it].itemIds.firstOrNull() }
        // Повторение не должно идти тем же порядком, что первый этап.
        if (avoid != null && block.size > 1 && signs(block) == avoid) block = block.drop(1) + block.first()
        positions.forEachIndexed { k, pos -> indices[pos] = block[k] }
        return signs(block)
    }

    private fun shuffleOptions(e: Exercise, rng: Random, answerPos: MutableMap<String, Int>): Exercise = when (e) {
        is Exercise.Recognize -> {
            var options = e.options.distinct().shuffled(rng)
            val previous = answerPos[e.signId]
            // Тот же вопрос второй раз: верный ответ — на другом месте.
            if (previous != null && options.size > 1 && options.indexOf(e.answer) == previous) {
                options = options.drop(1) + options.first()
            }
            answerPos[e.signId] = options.indexOf(e.answer)
            e.copy(options = options)
        }
        is Exercise.ChooseSign -> e.copy(options = e.options.distinctBy { it.signId }.shuffled(rng))
        else -> e
    }
}
