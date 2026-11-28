package com.signora.app.domain.session

import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.progress.Attempt

/**
 * Движок урока. Чистый Kotlin, без Android: ведёт очередь заданий, проверяет ответы,
 * начисляет XP, отправляет ошибки в конец очереди и собирает итог.
 *
 * Правила:
 * - неверный ответ не наказывается: задание повторится в конце урока;
 * - урок закончен, когда все проверяемые задания решены верно (или пропущены);
 * - каждая попытка уходит в [onAttempt] (журнал → прогресс, повторение, аналитика).
 */
class LessonSession(
    val lesson: Lesson,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onAttempt: (Attempt) -> Unit = {},
) {
    private data class Item(val index: Int, val attempt: Int)

    private val queue = ArrayDeque(lesson.exercises.indices.map { Item(it, 1) })
    private val wrongOnce = linkedSetOf<Int>()
    /** Задания, которые реально проверялись (для точности). */
    private val checked = linkedSetOf<Int>()
    private var correctFirstTry = 0
    private var xp = 0
    private val startedAt = clock()

    /** Ответ на текущее задание (null, пока ученик не ответил). */
    var lastGrade: Grade? = null
        private set

    val current: Exercise? get() = queue.firstOrNull()?.let { lesson.exercises[it.index] }
    val currentAttempt: Int get() = queue.firstOrNull()?.attempt ?: 0
    val isFinished: Boolean get() = queue.isEmpty()
    val earnedXp: Int get() = xp

    /** Сколько заданий решено (для полосы прогресса): 0..total. */
    val done: Int get() = lesson.exercises.size - queue.count { it.attempt == 1 }
    val total: Int get() = lesson.exercises.size
    val isRetryRound: Boolean get() = queue.firstOrNull()?.let { it.attempt > 1 } == true

    /** Проверить ответ на текущее задание. Повторный вызов до [next] ничего не меняет. */
    fun answer(answer: Answer): Grade {
        lastGrade?.let { return it }
        val item = queue.first()
        val exercise = lesson.exercises[item.index]
        val grade = Grader.grade(exercise, answer)
        lastGrade = grade
        xp += XpRules.forAnswer(exercise, grade, item.attempt)
        if (exercise.graded && !grade.skipped && !grade.unchecked) {
            checked += item.index
            val clean = grade.correct && grade.fixedMistakes == 0
            if (clean && item.attempt == 1) correctFirstTry++
            // Ошибки, исправленные внутри диалога, тоже попадают в «Повторить ошибки».
            if (!clean) wrongOnce += item.index
        }
        onAttempt(
            Attempt(
                timestampMs = clock(),
                language = lesson.language,
                lessonId = lesson.id,
                exerciseType = exercise.type,
                signId = exercise.signIds.firstOrNull(),
                correct = grade.correct,
                score = grade.score,
                attemptNumber = item.attempt,
            ),
        )
        return grade
    }

    /** Перейти к следующему заданию. Ошибка уходит в конец очереди. */
    fun next() {
        val grade = lastGrade ?: return
        val item = queue.removeFirst()
        if (!grade.correct && !grade.skipped) queue.addLast(item.copy(attempt = item.attempt + 1))
        lastGrade = null
    }

    /** Итог. Бонусы начисляются один раз, когда урок закончен. */
    fun result(): LessonResult {
        check(isFinished) { "Урок ещё не закончен" }
        // Точность считаем только по проверенным заданиям (без пропусков и тренировок без ИИ).
        val graded = checked.size
        val perfect = wrongOnce.isEmpty()
        val bonus = XpRules.LESSON_BONUS + if (perfect) XpRules.PERFECT_BONUS else 0
        return LessonResult(
            lessonId = lesson.id,
            language = lesson.language,
            xp = xp + bonus,
            correctFirstTry = correctFirstTry,
            graded = graded,
            mistakes = wrongOnce.map { lesson.exercises[it] },
            newSignIds = lesson.exercises.filterIsInstance<Exercise.WatchLearn>().map { it.signId },
            startedAtMs = startedAt,
            finishedAtMs = clock(),
        )
    }
}

data class LessonResult(
    val lessonId: String,
    val language: String,
    val xp: Int,
    val correctFirstTry: Int,
    val graded: Int,
    /** Задания, в которых была хотя бы одна ошибка. */
    val mistakes: List<Exercise>,
    val newSignIds: List<String>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
) {
    val accuracy: Float get() = if (graded == 0) 1f else correctFirstTry.toFloat() / graded

    /** Короткий урок «Повторить ошибки». */
    fun mistakesLesson(base: Lesson): Lesson? =
        if (mistakes.isEmpty()) null
        else base.copy(id = "${base.id}$REVIEW_SUFFIX", title = "Повторение ошибок", exercises = mistakes)

    companion object {
        const val REVIEW_SUFFIX = "~review"
    }
}
