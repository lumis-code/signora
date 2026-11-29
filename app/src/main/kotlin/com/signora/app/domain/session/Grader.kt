package com.signora.app.domain.session

import com.signora.app.domain.check.CheckResult
import com.signora.app.domain.model.Exercise

/** Ответ ученика на задание. Каждый тип задания принимает свой вид ответа. */
sealed interface Answer {
    /** Watch and Learn: «Понятно». */
    data object Acknowledge : Answer
    /** Recognize: выбранное значение. */
    data class Option(val text: String) : Answer
    /** ChooseSign: выбранный жест. */
    data class Sign(val signId: String) : Answer
    /** Recall: самооценка «получилось / нет». */
    data class SelfReport(val success: Boolean) : Answer
    /** Practice: результат проверки камерой. */
    data class Camera(val result: CheckResult) : Answer
    /** Practice: «Не могу сейчас» (нет камеры и т.п.). Не ошибка, без XP. */
    data object Skip : Answer
    /**
     * Practice без ИИ-проверки: ученик потренировался перед камерой, но жест никто
     * не проверял. Засчитываем как тренировку, не как «верно».
     */
    data object Practiced : Answer
    /** Conversation: сколько ходов ученик ответил неверно. */
    data class Dialog(val mistakes: Int) : Answer
}

data class Grade(
    val correct: Boolean,
    val skipped: Boolean = false,
    val score: Float? = null,
    /** Правильный ответ словами (для экрана «неверно»). */
    val correctAnswer: String? = null,
    /** Ответ не проверялся (тренировка без ИИ): не влияет на точность. */
    val unchecked: Boolean = false,
    /** Сколько ошибок ученик исправил по ходу задания (диалог). */
    val fixedMistakes: Int = 0,
)

/** Проверяет ответ. Чистая функция, отдельно от экранов. */
object Grader {
    fun grade(exercise: Exercise, answer: Answer): Grade = when (exercise) {
        is Exercise.WatchLearn -> Grade(correct = true)
        is Exercise.Recognize -> {
            val picked = (answer as? Answer.Option)?.text
            Grade(correct = picked == exercise.answer, correctAnswer = exercise.answer)
        }
        is Exercise.ChooseSign -> {
            val picked = (answer as? Answer.Sign)?.signId
            Grade(correct = picked == exercise.answerSignId, correctAnswer = exercise.prompt)
        }
        is Exercise.Recall -> {
            val ok = (answer as? Answer.SelfReport)?.success == true
            Grade(correct = ok, score = if (ok) 1f else 0f, correctAnswer = exercise.prompt)
        }
        is Exercise.Practice -> when (answer) {
            is Answer.Camera -> Grade(correct = answer.result.recognized, score = answer.result.confidence)
            Answer.Practiced -> Grade(correct = true, unchecked = true)
            else -> Grade(correct = false, skipped = true)
        }
        is Exercise.Conversation -> {
            // Диалог доведён до конца = засчитан. Исправленные по ходу ошибки
            // уменьшают XP и точность, но диалог не повторяется заново.
            val mistakes = (answer as? Answer.Dialog)?.mistakes
            if (mistakes == null) Grade(correct = false) else Grade(correct = true, fixedMistakes = mistakes)
        }
    }
}

/** Правила начисления XP. */
object XpRules {
    const val LESSON_BONUS = 10
    const val PERFECT_BONUS = 5
    /** Тренировка перед камерой без ИИ-проверки. */
    const val PRACTICE_UNCHECKED = 5

    fun base(exercise: Exercise): Int = when (exercise) {
        is Exercise.WatchLearn -> 2
        is Exercise.Practice -> 15
        else -> 10
    }

    /** Со второй попытки — половина XP. Пропуск — 0. */
    fun forAnswer(exercise: Exercise, grade: Grade, attemptNumber: Int): Int = when {
        grade.skipped || !grade.correct -> 0
        grade.unchecked -> PRACTICE_UNCHECKED
        attemptNumber == 1 && grade.fixedMistakes == 0 -> base(exercise)
        else -> (base(exercise) / 2).coerceAtLeast(1)
    }
}

/**
 * Награда за прохождение урока с учётом повторов (защита от «фарма» XP).
 *
 * - первое прохождение урока — 100% XP;
 * - первый повтор за календарный день — 50%;
 * - дальнейшие повторы этого урока в тот же день — 0 XP.
 * Повторение ошибок («~review») считается повтором своего урока.
 *
 * Считается только из журнала прохождений (база на телефоне), поэтому перезапуск
 * приложения ничего не даёт. Если часы телефона перевели назад, «сегодня» берётся
 * не раньше дня последнего прохождения.
 */
object ReplayXp {
    enum class Kind { First, Replay, NoReward }
    data class Award(val xp: Int, val kind: Kind)
    data class PastRun(val lessonId: String, val finishedAtMs: Long, val xp: Int)

    fun key(lessonId: String): String = lessonId.removeSuffix(LessonResult.REVIEW_SUFFIX)

    fun award(
        lessonId: String,
        earnedXp: Int,
        past: List<PastRun>,
        nowMs: Long,
        zone: java.time.ZoneId,
    ): Award {
        val key = key(lessonId)
        val mine = past.filter { key(it.lessonId) == key }.sortedBy { it.finishedAtMs }
        if (mine.isEmpty()) return Award(earnedXp, Kind.First)
        val effectiveNow = maxOf(nowMs, past.maxOf { it.finishedAtMs })
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = day(effectiveNow)
        // Повторы (всё после самого первого прохождения), уже наградившие сегодня.
        val rewardedReplaysToday = mine.drop(1).count { it.xp > 0 && day(it.finishedAtMs) == today }
        return if (rewardedReplaysToday == 0) Award(earnedXp / 2, Kind.Replay) else Award(0, Kind.NoReward)
    }
}
