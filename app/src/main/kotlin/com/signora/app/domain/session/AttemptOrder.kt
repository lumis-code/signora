package com.signora.app.domain.session

import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.MatchPair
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
        is Exercise.MatchPairs -> e.pairs.shuffled(rng).let { pairs -> e.copy(pairs = pairs, words = notInRowOrder(e.words.shuffled(rng), pairs)) }
        is Exercise.QuickRound -> e.copy(items = e.items.shuffled(rng).map { it.copy(options = it.options.distinct().shuffled(rng)) })
        else -> e
    }

    /**
     * Вариант задания для повтора после ошибки ([attempt] ≥ 2): варианты перемешаны заново,
     * верный ответ стоит на другом месте, чем в прошлый раз.
     * - «Соедини пары» — обе колонки в новом порядке;
     * - «Быстрый раунд» — только слова, где была ошибка ([wrongItemIds]);
     * - «Верно или нет» — рядом с видео другое слово, чем в прошлый раз.
     */
    fun retryVariant(e: Exercise, previous: Exercise, rng: Random, wrongItemIds: Collection<String>?): Exercise = when (e) {
        is Exercise.Recognize -> {
            val before = (previous as? Exercise.Recognize)?.options?.indexOf(e.answer) ?: -1
            e.copy(options = moveAnswer(e.options.distinct().shuffled(rng), e.answer, before))
        }
        is Exercise.ChooseSign -> {
            val before = (previous as? Exercise.ChooseSign)?.options?.indexOfFirst { it.signId == e.answerSignId } ?: -1
            val shuffled = e.options.distinctBy { it.signId }.shuffled(rng)
            val answer = shuffled.first { it.signId == e.answerSignId }
            e.copy(options = moveAnswer(shuffled, answer, before))
        }
        is Exercise.MatchPairs -> {
            val prev = previous as? Exercise.MatchPairs
            var pairs = e.pairs.shuffled(rng)
            var words = e.words.shuffled(rng)
            if (prev != null && pairs.size > 1 && pairs == prev.pairs) pairs = pairs.drop(1) + pairs.first()
            if (prev != null && words.size > 1 && words == prev.words) words = words.drop(1) + words.first()
            e.copy(pairs = pairs, words = notInRowOrder(words, pairs))
        }
        is Exercise.QuickRound -> {
            val keep = wrongItemIds?.toSet().orEmpty()
            val items = e.items.filter { keep.isEmpty() || it.itemId in keep }.ifEmpty { e.items }
            e.copy(items = items.shuffled(rng).map { it.copy(options = it.options.distinct().shuffled(rng)) })
        }
        is Exercise.TrueFalse -> {
            val last = (previous as? Exercise.TrueFalse)?.shown ?: e.shown
            val choices = (e.alternatives + e.answer).distinct().filter { it != last }
            if (choices.isEmpty()) e else e.copy(shown = choices[rng.nextInt(choices.size)])
        }
        else -> e
    }

    /** Слова не должны стоять ровно напротив своих видео: тогда задание решается без смотрения. */
    private fun notInRowOrder(words: List<String>, pairs: List<MatchPair>): List<String> =
        if (words.size > 1 && words == pairs.map { it.word }) words.drop(1) + words.first() else words

    /** Если верный ответ остался на прежнем месте [before] — сдвинуть варианты на одну позицию. */
    private fun <T> moveAnswer(options: List<T>, answer: T, before: Int): List<T> =
        if (options.size > 1 && options.indexOf(answer) == before) options.drop(1) + options.first() else options
}
