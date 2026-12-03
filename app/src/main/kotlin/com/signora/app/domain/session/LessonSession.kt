package com.signora.app.domain.session

import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LessonStage
import com.signora.app.domain.progress.Attempt
import kotlin.random.Random

/**
 * Движок урока. Чистый Kotlin, без Android: ведёт очередь заданий, проверяет ответы,
 * начисляет XP, планирует повтор ошибок и собирает итог.
 *
 * Повтор ошибок — ОТЛОЖЕННЫЙ:
 * - после неверного ответа сразу показываем верный и идём дальше;
 * - вопрос вернётся через несколько других заданий ([MIN_GAP]..[MIN_GAP]+1), а не сразу;
 *   если тот же жест и так спросят позже (этап «Повторение»), повтором считается этот вопрос,
 *   копию не добавляем;
 * - верно со второй попытки — ошибка исправлена; снова неверно — ещё один повтор позже;
 * - не больше [MAX_ATTEMPTS] попыток на вопрос: потом вопрос остаётся «неисправленным»
 *   и попадает в итог (бесконечных повторов нет).
 *
 * Точность с первого раза считается только по первым показам вопросов: повторы её не завышают.
 * Порядок заданий и вариантов задаёт [AttemptOrder] по зерну [seed]: в пределах попытки
 * всё детерминировано (одинаковое зерно — одинаковый урок).
 */
class LessonSession(
    source: Lesson,
    private val seed: Long = 0L,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onAttempt: (Attempt) -> Unit = {},
) {
    val lesson: Lesson = AttemptOrder.prepare(source, seed)

    /**
     * [index] — задание в [lesson]; [attempt] — номер попытки этого вопроса;
     * [retryOf] — вопрос, ошибку в котором исправляет этот показ (null — первый показ);
     * [copy] — добавленная копия вопроса (не входит в счёт прогресса урока).
     */
    private data class Item(val index: Int, val attempt: Int, val retryOf: Int? = null, val copy: Boolean = false)

    private val queue = lesson.exercises.indices.map { Item(it, 1) }.toMutableList()
    private val rng = Random(seed xor 0x5EED)
    private val asked = linkedSetOf<Int>()
    private val wrongOnce = linkedSetOf<Int>()
    private val open = linkedSetOf<Int>()
    private val corrected = linkedSetOf<Int>()
    private val unresolved = linkedSetOf<Int>()
    private val solved = linkedSetOf<Int>()
    private val tries = mutableMapOf<Int, Int>()
    private val practised = linkedSetOf<String>()
    private val aiVerified = linkedSetOf<String>()
    private val aiAttempted = linkedSetOf<String>()
    private val itemAsked = mutableMapOf<String, Int>()
    private val itemFirstTry = mutableMapOf<String, Int>()
    private val itemWrong = linkedSetOf<String>()
    private var correctFirstTry = 0
    private var originalsDone = 0
    private var xp = 0
    private val startedAt = clock()

    /** Ответ на текущее задание (null, пока ученик не ответил). */
    var lastGrade: Grade? = null
        private set

    private val head: Item? get() = queue.firstOrNull()
    val current: Exercise? get() = head?.let(::shown)

    /** Задание, которое видел ученик при последней попытке (ключ — первый показ вопроса). */
    private val lastShown = mutableMapOf<Int, Exercise>()
    /** Слова с ошибкой в задании из нескольких слов (быстрый раунд): повтор — только по ним. */
    private val wrongItems = mutableMapOf<Int, List<String>>()
    /** Вариант задания для показа [item]: повтор после ошибки перемешан заново ([AttemptOrder.retryVariant]). */
    private val variants = mutableMapOf<Item, Exercise>()

    private fun shown(item: Item): Exercise {
        val base = lesson.exercises[item.index]
        val key = item.retryOf ?: return base
        val previous = lastShown[key] ?: return base
        return variants.getOrPut(item) {
            AttemptOrder.retryVariant(base, previous, Random(seed * 31 + key * 7919L + item.attempt), wrongItems[key])
        }
    }
    val currentStage: LessonStage? get() = head?.let { lesson.stageAt(it.index) }
    val currentAttempt: Int get() = head?.attempt ?: 0
    val isFinished: Boolean get() = queue.isEmpty()
    val earnedXp: Int get() = xp

    /** Сколько заданий пройдено (для полосы прогресса): 0..total. Повторы не считаются. */
    val done: Int get() = originalsDone
    val total: Int get() = lesson.exercises.size
    /** Сейчас идёт повтор вопроса, где была ошибка. */
    val isRetryRound: Boolean get() = head?.let { it.retryOf != null } == true

    /** Проверить ответ на текущее задание. Повторный вызов до [next] ничего не меняет. */
    fun answer(answer: Answer): Grade {
        lastGrade?.let { return it }
        val item = queue.first()
        val exercise = shown(item)
        val grade = Grader.grade(exercise, answer)
        lastGrade = grade
        xp += XpRules.forAnswer(exercise, grade, item.attempt)
        val key = item.retryOf ?: item.index
        lastShown[key] = exercise
        grade.wrongItemIds?.let { wrongItems[key] = it }
        if (counts(exercise, grade)) {
            tries[key] = (tries[key] ?: 0) + 1
            val clean = grade.correct && grade.fixedMistakes == 0
            if (item.retryOf == null) {
                asked += item.index
                if (clean) correctFirstTry++
            }
            if (grade.correct) solved += key
            if (!clean) { wrongOnce += key; open += key }
            else if (key in open) { open -= key; corrected += key }
            // Ошибки исправлены внутри самого задания (диалог) — тоже «исправлено».
            if (grade.correct && grade.fixedMistakes > 0 && key in open) { open -= key; corrected += key }
            // По словам: первый показ вопроса о слове — вопрос; ошибка — по слову.
            if (item.retryOf == null) exercise.itemIds.forEach { id ->
                itemAsked[id] = (itemAsked[id] ?: 0) + 1
                val wrongHere = grade.wrongItemIds?.contains(id) ?: (!grade.correct || grade.fixedMistakes > 0)
                if (!wrongHere) itemFirstTry[id] = (itemFirstTry[id] ?: 0) + 1 else itemWrong += id
            }
        }
        // Буква тренировалась у камеры: сама (без ИИ) или с проверкой ИИ. Засчитано ИИ — отдельно.
        if (grade.unchecked || grade.aiChecked) exercise.signIds.firstOrNull()?.let { practised += it }
        if (grade.aiChecked && grade.correct) exercise.signIds.firstOrNull()?.let { aiVerified += it }
        if (grade.aiChecked) exercise.signIds.firstOrNull()?.let { aiAttempted += it }
        // В журнал попыток — только настоящие попытки: не знакомство, не «материал готовится»
        // и не пропуск камеры (пропуск — не ошибка и не делает жест «слабым»).
        if (exercise !is Exercise.LetterIntro && exercise !is Exercise.MaterialPending && exercise !is Exercise.WordIntro && !grade.skipped) {
            onAttempt(
                Attempt(
                    timestampMs = clock(),
                    language = lesson.language,
                    lessonId = lesson.id,
                    // Тренировка без ИИ хранится отдельно от проверки ИИ.
                    exerciseType = if (grade.unchecked) PRACTICE_SELF else exercise.type,
                    signId = exercise.signIds.firstOrNull(),
                    correct = grade.correct,
                    score = grade.score,
                    attemptNumber = item.attempt,
                ),
            )
        }
        return grade
    }

    /** Можно ли сразу повторить текущую попытку у камеры (после неудачи, пока не кончились попытки). */
    val canRetryNow: Boolean get() {
        val g = lastGrade ?: return false
        val item = head ?: return false
        if (lesson.exercises[item.index] !is Exercise.Practice || g.correct || g.skipped || g.unchecked) return false
        return (tries[item.retryOf ?: item.index] ?: 0) < MAX_ATTEMPTS
    }

    /**
     * Камера не засчитала жест — ученик хочет попробовать сразу ещё раз. Это следующая попытка
     * того же задания (не новый вопрос): точность с первого раза не меняется, лимит попыток общий.
     */
    fun retryNow(): Boolean {
        if (!canRetryNow) return false
        val item = queue.first()
        queue[0] = item.copy(attempt = item.attempt + 1, retryOf = item.retryOf ?: item.index)
        lastGrade = null
        return true
    }

    /** Перейти к следующему заданию. Ошибка планируется на повтор через несколько заданий. */
    fun next() {
        val grade = lastGrade ?: return
        val item = queue.removeAt(0)
        lastGrade = null
        if (!item.copy) originalsDone++
        val exercise = lesson.exercises[item.index]
        val key = item.retryOf ?: item.index
        if (!counts(exercise, grade) || grade.correct) return
        if ((tries[key] ?: 0) >= MAX_ATTEMPTS) {
            unresolved += key
            return
        }
        scheduleRetry(key, attempt = item.attempt + 1)
    }

    private fun scheduleRetry(key: Int, attempt: Int) {
        val original = lesson.exercises[key]
        val sign = original.itemIds.firstOrNull()
        // Тот же жест и так спросят позже (не сразу) — этот вопрос и станет повтором.
        val later = queue.indexOfFirst { it.retryOf == null && it.index !in asked && sameQuestion(lesson.exercises[it.index], original) }
        if (later >= MIN_GAP - 1) {
            queue[later] = queue[later].copy(attempt = attempt, retryOf = key)
            return
        }
        // Иначе — копия вопроса через 2–3 задания, на место перед другим вопросом (или в конец),
        // и не вплотную к заданию с тем же жестом.
        val gap = MIN_GAP + rng.nextInt(2)
        var p = gap.coerceAtMost(queue.size)
        while (p < queue.size && !lesson.exercises[queue[p].index].graded) p++
        while (p in 1 until queue.size && lesson.exercises[queue[p - 1].index].itemIds.firstOrNull() == sign) p++
        queue.add(p.coerceAtMost(queue.size), Item(key, attempt, retryOf = key, copy = true))
    }

    private fun sameQuestion(a: Exercise, b: Exercise) =
        a.graded && a.itemIds.size == 1 && a.itemIds == b.itemIds && a.type == b.type

    private fun counts(e: Exercise, g: Grade) = e.graded && !g.skipped && !g.unchecked

    /** Итог. Бонусы начисляются один раз, когда урок закончен. */
    fun result(): LessonResult {
        check(isFinished) { "Урок ещё не закончен" }
        val perfect = wrongOnce.isEmpty()
        val bonus = XpRules.LESSON_BONUS + if (perfect) XpRules.PERFECT_BONUS else 0
        val letters = lesson.level?.letters.orEmpty().map { l ->
            // Строка буквы — только задания про одну эту букву (пары и быстрый раунд — про несколько).
            val mine = asked.filter { lesson.exercises[it].signIds.singleOrNull() == l.signId }
            LetterStat(
                char = l.char,
                signId = l.signId,
                available = l.available,
                questions = mine.size,
                correctFirstTry = mine.count { it !in wrongOnce },
                solved = mine.count { it in solved },
                practised = l.signId in practised,
                aiVerified = l.signId in aiVerified,
                aiAttempted = l.signId in aiAttempted,
            )
        }
        return LessonResult(
            lessonId = lesson.id,
            language = lesson.language,
            xp = xp + bonus,
            correctFirstTry = correctFirstTry,
            graded = asked.size,
            mistakes = wrongOnce.map { lesson.exercises[it] },
            newSignIds = lesson.exercises.filterIsInstance<Exercise.WatchLearn>().map { it.signId },
            startedAtMs = startedAt,
            finishedAtMs = clock(),
            mistakesCorrected = corrected.size,
            unresolved = unresolved.map { lesson.exercises[it] },
            solved = asked.count { it in solved },
            practisedSignIds = practised.toSet(),
            aiVerifiedSignIds = aiVerified.toSet(),
            letters = letters,
            words = lesson.vocabulary?.words.orEmpty().map { w ->
                WordStat(
                    id = w.id,
                    word = w.word,
                    isNew = w.isNew,
                    questions = itemAsked[w.id] ?: 0,
                    correctFirstTry = itemFirstTry[w.id] ?: 0,
                    needsPractice = w.id in itemWrong,
                )
            }.filter { it.questions > 0 },
        )
    }

    companion object {
        /** Сколько заданий минимум между ошибкой и её повтором. */
        const val MIN_GAP = 2
        /** Попыток на один вопрос (первая + 2 повтора). */
        const val MAX_ATTEMPTS = 3
        /** Тип записи в журнале для тренировки перед камерой без ИИ-проверки. */
        const val PRACTICE_SELF = "practice_self"
    }
}

/** Итог по букве уровня: только реальные ответы в этом уроке, не «освоение» и не проверка ИИ. */
data class LetterStat(
    val char: String,
    val signId: String,
    /** Букву можно учить (есть урок или распознавание). */
    val available: Boolean,
    /** Вопросов по букве (первые показы). */
    val questions: Int,
    val correctFirstTry: Int,
    /** Вопросов, решённых в итоге (в том числе с повтора). */
    val solved: Int,
    /** Ученик потренировал букву перед камерой (сам или с проверкой ИИ). */
    val practised: Boolean,
    /** Распознаватель засчитал жест. Это не «освоение»: модель — прототип и может ошибаться. */
    val aiVerified: Boolean = false,
    /** Была попытка с проверкой ИИ (засчитанная или нет). */
    val aiAttempted: Boolean = false,
)

/**
 * Итог по слову: только ответы в этом уроке. Это не «освоение» слова и тем более не жеста:
 * в главе из слов пока только текстовые задания на смысл.
 */
data class WordStat(
    val id: String,
    val word: String,
    val isNew: Boolean,
    /** Сколько раз слово встретилось в заданиях (первые показы). */
    val questions: Int,
    val correctFirstTry: Int,
    /** Была ошибка — слово стоит потренировать ещё. */
    val needsPractice: Boolean,
)

data class LessonResult(
    val lessonId: String,
    val language: String,
    val xp: Int,
    val correctFirstTry: Int,
    /** Сколько разных вопросов было (без повторов). */
    val graded: Int,
    /** Задания, в которых была хотя бы одна ошибка. */
    val mistakes: List<Exercise>,
    val newSignIds: List<String>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val mistakesCorrected: Int = 0,
    /** Вопросы, которые так и не решены после всех попыток. */
    val unresolved: List<Exercise> = emptyList(),
    /** Вопросов, решённых в итоге (первая попытка или повтор). */
    val solved: Int = graded,
    val practisedSignIds: Set<String> = emptySet(),
    val aiVerifiedSignIds: Set<String> = emptySet(),
    val letters: List<LetterStat> = emptyList(),
    val words: List<WordStat> = emptyList(),
) {
    /** Точность с первого раза. */
    val accuracy: Float get() = if (graded == 0) 1f else correctFirstTry.toFloat() / graded

    /** Итоговая точность (с учётом исправленных ошибок). */
    val finalAccuracy: Float get() = if (graded == 0) 1f else solved.toFloat() / graded

    /** Короткий урок «Повторить ошибки». */
    fun mistakesLesson(base: Lesson): Lesson? =
        if (mistakes.isEmpty()) null
        else base.copy(id = "${base.id}$REVIEW_SUFFIX", title = "Повторение ошибок", exercises = mistakes, stages = emptyList(), level = null, vocabulary = null)

    companion object {
        const val REVIEW_SUFFIX = "~review"
    }
}
