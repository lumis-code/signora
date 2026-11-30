package com.signora.app.domain.model

/**
 * Урок уровня главы из слов (сейчас — «Первые слова»). Учим ЖЕСТЫ, а не русские слова:
 * вопросов с вариантами ответа и заданий на выбор русского слова здесь нет.
 *
 * Обычный уровень — для каждого нового слова по очереди:
 *  1. «Новый жест»: слово крупно и место для видео жеста (видео добавит Акбота).
 *  2. «Покажите жест»: экран камеры. Пока распознаватель жест не знает, экран честно пишет
 *     «Проверка жеста пока недоступна»: ничего не засчитывается и XP за жест не даётся.
 * В конце — «Повторение»: камера для жестов прошлых уровней (не больше [MAX_REVIEW]).
 * Уровень-повторение (5) — камера для всех жестов главы.
 */
object VocabularyLessonBuilder {
    const val MAX_REVIEW = 3

    fun build(chapter: VocabularyChapter, levelId: String): Lesson? {
        val index = chapter.levels.indexOfFirst { it.id == levelId }.takeIf { it >= 0 } ?: return null
        val level = chapter.levels[index]
        val before = chapter.introducedBefore(index)
        val newWords = if (level.review) emptyList() else level.wordIds.mapNotNull(chapter::word)

        val exercises = mutableListOf<Exercise>()
        val stages = mutableListOf<LessonStage>()
        fun add(e: Exercise, s: LessonStage) { exercises += e; stages += s }

        if (level.review) {
            before.distinctBy { it.id }.forEach { add(practice(it), LessonStage.WORDS_REVIEW) }
        } else {
            newWords.forEach { w ->
                add(Exercise.WordIntro(card(w)), LessonStage.WORDS_LEARN)
                add(practice(w), LessonStage.WORDS_PRACTICE)
            }
            review(before, index).forEach { add(practice(it), LessonStage.WORDS_REVIEW) }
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

    /** Жесты прошлых уровней для повторения: поровну из каждого уровня, по кругу, не больше [MAX_REVIEW]. */
    fun review(before: List<VocabularyWord>, levelIndex: Int): List<VocabularyWord> {
        if (before.isEmpty()) return emptyList()
        val groups = before.groupBy { it.category }.values.map { g -> g.indices.map { g[(it + levelIndex) % g.size] } }
        val picked = mutableListOf<VocabularyWord>()
        var round = 0
        while (picked.size < MAX_REVIEW && groups.any { round < it.size }) {
            groups.forEach { g -> if (round < g.size && picked.size < MAX_REVIEW) picked += g[round] }
            round++
        }
        return picked
    }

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
