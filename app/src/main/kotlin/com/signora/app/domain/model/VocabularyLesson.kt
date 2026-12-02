package com.signora.app.domain.model

/**
 * Урок уровня главы из слов (сейчас — «Первые слова»). ТЗ: «ТЗ: глава 2 «Первые слова»», раздел 3.
 *
 * Обычный уровень (3 новых слова), этапы по порядку:
 *  1. Знакомство: «Новый жест» на каждое слово ([LessonStage.WORDS_LEARN]).
 *  2. Различаем: «Что за жест?» на каждое новое слово и «Найди жест» × 2, вперемешку
 *     ([LessonStage.WORDS_RECOGNIZE]).
 *  3. Соединяем: «Соедини пары» из новых слов и «Верно или нет» × 2, вперемешку ([LessonStage.WORDS_MATCH]).
 *  4. Камера: «Покажи жест» на каждое новое слово ([LessonStage.WORDS_PRACTICE]).
 *  5. Повторение прошлого (со 2-го уровня): «Быстрый раунд» по словам прошлых уровней
 *     и камера на [MAX_REVIEW_CAMERA] старых слова ([LessonStage.WORDS_REVIEW]).
 * Ошибки возвращает общий движок урока (LessonSession), как в алфавите.
 *
 * Уровень-повторение: «Соедини пары» × 3, «Быстрый раунд» × 2, «Верно или нет» × 3 и камера
 * на слова, жест которых знает распознаватель ([recognizable]).
 *
 * Варианты ответа — только из слов, которые ученик уже видел (этот и прошлые уровни).
 * Жесты не выдумываем: пока видео нет, экраны показывают заглушку и подсказку с ответом.
 */
object VocabularyLessonBuilder {
    /** Старых слов в камере на этапе «Повторение прошлого». */
    const val MAX_REVIEW_CAMERA = 2
    /** Вопросов в «Быстром раунде» обычного уровня. */
    const val QUICK_ROUND_SIZE = 4
    /** Вариантов ответа в «Что за жест?» и «Найди жест». */
    const val OPTIONS = 3

    fun build(chapter: VocabularyChapter, levelId: String, recognizable: Set<String> = emptySet()): Lesson? {
        val index = chapter.levels.indexOfFirst { it.id == levelId }.takeIf { it >= 0 } ?: return null
        val level = chapter.levels[index]
        val before = chapter.introducedBefore(index).distinctBy { it.id }
        val newWords = if (level.review) emptyList() else level.wordIds.mapNotNull(chapter::word)

        val exercises = mutableListOf<Exercise>()
        val stages = mutableListOf<LessonStage>()
        fun add(e: Exercise, s: LessonStage) { exercises += e; stages += s }

        if (level.review) {
            reviewLevel(chapter, before, recognizable).forEach { add(it, LessonStage.WORDS_REVIEW) }
        } else if (newWords.isNotEmpty()) {
            val seen = newWords + before
            newWords.forEach { add(Exercise.WordIntro(card(it)), LessonStage.WORDS_LEARN) }
            newWords.forEach { add(recognize(it, distractors(it, newWords, before, OPTIONS - 1)), LessonStage.WORDS_RECOGNIZE) }
            rotate(newWords, index).take(2).forEach {
                add(chooseSign(it, distractors(it, newWords, before, OPTIONS - 1)), LessonStage.WORDS_RECOGNIZE)
            }
            if (newWords.size >= 2) add(match(newWords), LessonStage.WORDS_MATCH)
            trueFalsePair(newWords, seen, index).forEach { add(it, LessonStage.WORDS_MATCH) }
            newWords.forEach { add(practice(it), LessonStage.WORDS_PRACTICE) }
            if (before.isNotEmpty()) {
                add(quickRound(review(before, index, QUICK_ROUND_SIZE), seen), LessonStage.WORDS_REVIEW)
                review(before, index + 1, MAX_REVIEW_CAMERA).forEach { add(practice(it), LessonStage.WORDS_REVIEW) }
            }
        }
        if (exercises.isEmpty()) return null
        val newIds = newWords.map { it.id }.toSet()
        val shown = exercises.flatMap { it.itemIds }.toSet()
        return Lesson(
            id = level.id,
            title = level.title,
            language = chapter.language,
            exercises = exercises,
            mock = false,
            stages = stages,
            vocabulary = VocabularyInfo(
                number = index + 1,
                words = (before + newWords).distinctBy { it.id }.filter { it.id in shown }.map { WordInfo(it.id, it.word, it.id in newIds) },
            ),
        )
    }

    /**
     * Уровень-повторение. Слова уровней берём поровну: пары — из уровней 1, 3, 5…,
     * быстрый раунд — из уровней 2, 4…; так каждое слово главы встречается хотя бы раз.
     */
    private fun reviewLevel(chapter: VocabularyChapter, all: List<VocabularyWord>, recognizable: Set<String>): List<Exercise> {
        if (all.size < 2) return all.map(::practice)
        val groups = chapter.levels.filter { !it.review }.map { l -> l.wordIds.mapNotNull(chapter::word) }.filter { it.isNotEmpty() }
        val matchGroups = groups.filterIndexed { i, _ -> i % 2 == 0 }.filter { it.size >= 2 }.take(3)
        val quickGroups = groups.filterIndexed { i, _ -> i % 2 == 1 }.take(2)
        val out = mutableListOf<Exercise>()
        matchGroups.forEach { out += match(it) }
        quickGroups.forEach { out += quickRound(it, all) }
        groups.mapIndexedNotNull { i, g -> g.getOrNull(i % g.size) }.take(3).forEachIndexed { i, w ->
            out += trueFalse(w, all, matching = i % 2 == 0, offset = i)
        }
        all.filter { it.gestureId in recognizable }.forEach { out += practice(it) }
        return out
    }

    /** Слова прошлых уровней для повторения: по кругу из каждой группы, не больше [max]. */
    fun review(before: List<VocabularyWord>, levelIndex: Int, max: Int): List<VocabularyWord> {
        if (before.isEmpty() || max <= 0) return emptyList()
        val groups = before.groupBy { it.category }.values.map { g -> g.indices.map { g[(it + levelIndex) % g.size] } }
        val picked = mutableListOf<VocabularyWord>()
        var round = 0
        while (picked.size < max && groups.any { round < it.size }) {
            groups.forEach { g -> if (round < g.size && picked.size < max && g[round] !in picked) picked += g[round] }
            round++
        }
        return picked
    }

    /** Неверные варианты: сначала новые слова уровня, потом уже знакомые. */
    private fun distractors(word: VocabularyWord, newWords: List<VocabularyWord>, before: List<VocabularyWord>, count: Int): List<VocabularyWord> =
        (newWords + before).filter { it.id != word.id && it.word != word.word }.distinctBy { it.word }.take(count)

    private fun <T> rotate(list: List<T>, by: Int): List<T> =
        if (list.isEmpty()) list else list.indices.map { list[(it + by) % list.size] }

    private fun video(w: VocabularyWord) = w.media.video?.takeIf { w.hasVideo } ?: LetterMaterials.PLACEHOLDER

    fun recognize(word: VocabularyWord, wrong: List<VocabularyWord>) = Exercise.Recognize(
        signId = word.gestureId,
        video = video(word),
        options = (listOf(word) + wrong).map { it.word },
        answer = word.word,
        explanation = null,
        itemId = word.id,
    )

    fun chooseSign(word: VocabularyWord, wrong: List<VocabularyWord>) = Exercise.ChooseSign(
        prompt = word.word,
        options = (listOf(word) + wrong).map { SignOption(it.gestureId, video(it)) },
        answerSignId = word.gestureId,
        explanation = null,
        itemId = word.id,
    )

    fun match(words: List<VocabularyWord>) = Exercise.MatchPairs(
        pairs = words.map { MatchPair(it.id, it.gestureId, it.word, video(it)) },
        words = words.map { it.word },
    )

    /** Два «Верно или нет»: одно, где слово совпадает с видео, и одно, где не совпадает. */
    private fun trueFalsePair(newWords: List<VocabularyWord>, seen: List<VocabularyWord>, index: Int): List<Exercise> {
        val words = rotate(newWords, index + 1).take(2)
        return words.mapIndexed { i, w -> trueFalse(w, seen, matching = i == 0, offset = index + i) }
    }

    fun trueFalse(word: VocabularyWord, seen: List<VocabularyWord>, matching: Boolean, offset: Int): Exercise.TrueFalse {
        val others = seen.filter { it.id != word.id && it.word != word.word }.map { it.word }.distinct()
        val shown = if (matching || others.isEmpty()) word.word else others[offset % others.size]
        return Exercise.TrueFalse(
            itemId = word.id,
            signId = word.gestureId,
            video = video(word),
            answer = word.word,
            shown = shown,
            alternatives = others,
        )
    }

    /** «Быстрый раунд»: на каждое слово — оно и одно другое знакомое слово. */
    fun quickRound(words: List<VocabularyWord>, seen: List<VocabularyWord>) = Exercise.QuickRound(
        items = words.mapIndexed { i, w ->
            val others = seen.filter { it.id != w.id && it.word != w.word }
            val other = others.getOrNull((i + 1) % others.size.coerceAtLeast(1))
            QuickItem(w.id, w.gestureId, video(w), listOfNotNull(w.word, other?.word), w.word)
        },
    )

    /**
     * Камера: показать жест слова. Самозачёта нет ([Exercise.Practice.selfPractice] = false):
     * без проверки распознавателем жест не засчитывается.
     */
    fun practice(word: VocabularyWord) = Exercise.Practice(
        signId = word.gestureId,
        video = word.media.video ?: LetterMaterials.PLACEHOLDER,
        hint = null,
        explanation = null,
        target = word.word,
        selfPractice = false,
        word = true,
        itemId = word.id,
    )

    private fun card(w: VocabularyWord) = WordCard(
        id = w.id, word = w.word, translation = w.translation, meaning = w.meaning, example = w.example, explanation = w.explanation,
        status = w.status, gestureValidated = w.gestureValidated, hasVideo = w.hasVideo,
        video = w.media.video?.takeIf { w.hasVideo }, gestureExplanation = w.gesture.explanation,
    )
}
