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
    /** MatchPairs / QuickRound: в каких словах ученик ошибся (пусто — без ошибок). */
    data class Items(val wrongItemIds: List<String>) : Answer
    /** TrueFalse: «Да, это оно» / «Нет». */
    data class YesNo(val yes: Boolean) : Answer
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
    /** Подсказки распознавателя после неудачной попытки (на русском). */
    val hints: List<String> = emptyList(),
    /** Ответ проверил распознаватель (ИИ), а не сам ученик. */
    val aiChecked: Boolean = false,
    /**
     * Задание из нескольких слов (пары, быстрый раунд): в каких словах ошибка.
     * null — ошибка относится ко всем словам задания.
     */
    val wrongItemIds: List<String>? = null,
)

/** Проверяет ответ. Чистая функция, отдельно от экранов. */
object Grader {
    fun grade(exercise: Exercise, answer: Answer): Grade = when (exercise) {
        is Exercise.WatchLearn, is Exercise.LetterIntro, is Exercise.MaterialPending, is Exercise.WordIntro -> Grade(correct = true)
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
            is Answer.Camera -> Grade(
                correct = answer.result.recognized,
                score = answer.result.confidence,
                hints = answer.result.hints,
                aiChecked = true,
            )
            Answer.Practiced -> Grade(correct = true, unchecked = true)
            else -> Grade(correct = false, skipped = true)
        }
        is Exercise.MatchPairs -> {
            val wrong = (answer as? Answer.Items)?.wrongItemIds?.distinct() ?: exercise.itemIds
            Grade(correct = wrong.isEmpty(), wrongItemIds = wrong)
        }
        is Exercise.QuickRound -> {
            val wrong = (answer as? Answer.Items)?.wrongItemIds?.distinct() ?: exercise.itemIds
            val words = exercise.items.filter { it.itemId in wrong }.joinToString(", ") { it.answer }
            Grade(correct = wrong.isEmpty(), wrongItemIds = wrong, correctAnswer = words.ifEmpty { null })
        }
        is Exercise.TrueFalse -> {
            val yes = (answer as? Answer.YesNo)?.yes
            Grade(correct = yes != null && yes == exercise.isMatch, correctAnswer = exercise.answer)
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
        is Exercise.WatchLearn, is Exercise.LetterIntro, is Exercise.WordIntro -> 2
        is Exercise.MaterialPending -> 0
        is Exercise.Practice, is Exercise.MatchPairs, is Exercise.QuickRound -> 15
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
 * Награда за прохождение урока: XP — только за ПЕРВОЕ сохранённое прохождение.
 *
 * - урока ещё нет в журнале прохождений — полный XP;
 * - урок уже проходили (когда угодно, хоть до обновления приложения) — 0 XP;
 * - «повтор ошибок» («~review») — это повтор своего урока, 0 XP.
 *
 * Решение принимается только по журналу (база на телефоне): ни день, ни часы телефона,
 * ни перезапуск приложения на него не влияют.
 */
object ReplayXp {
    enum class Kind { First, Replay }
    data class Award(val xp: Int, val kind: Kind)
    data class PastRun(val lessonId: String, val finishedAtMs: Long, val xp: Int)

    fun key(lessonId: String): String = lessonId.removeSuffix(LessonResult.REVIEW_SUFFIX)

    /**
     * [legacyIds] — старые уроки отдельных букв этого уровня. Если за них уже давали XP,
     * первое прохождение уровня даёт только разницу: одни и те же буквы не награждаются дважды.
     */
    fun award(lessonId: String, earnedXp: Int, past: List<PastRun>, legacyIds: Set<String> = emptySet()): Award {
        val key = key(lessonId)
        val completedBefore = past.any { key(it.lessonId) == key }
        if (completedBefore) return Award(0, Kind.Replay)
        val legacyXp = past.filter { key(it.lessonId) in legacyIds }.sumOf { it.xp }
        val xp = (earnedXp - legacyXp).coerceAtLeast(0)
        return if (legacyXp > 0 && xp == 0) Award(0, Kind.Replay) else Award(xp, Kind.First)
    }
}
