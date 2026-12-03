// Порт domain/model/VocabularyLesson.kt: урок уровня главы из слов («Первые слова»).
// Обычный уровень: знакомство → различаем → соединяем → камера → повторение прошлого.
// Уровень-повторение: пары ×3, быстрый раунд ×2, верно/нет ×3 и камера на распознаваемые слова.

public enum VocabularyLessonBuilder {
    /// Старых слов в камере на этапе «Повторение прошлого».
    public static let maxReviewCamera = 2
    /// Вопросов в «Быстром раунде» обычного уровня.
    public static let quickRoundSize = 4
    /// Вариантов ответа в «Что за жест?» и «Найди жест».
    public static let options = 3

    public static func build(chapter: VocabularyChapter, levelId: String, recognizable: Set<String> = []) -> Lesson? {
        guard let index = chapter.levels.firstIndex(where: { $0.id == levelId }) else { return nil }
        let level = chapter.levels[index]
        let before = chapter.introducedBefore(index).distinct { $0.id }
        let newWords = level.review ? [] : level.wordIds.compactMap(chapter.word)
        var exercises = [Exercise]()
        var stages = [LessonStage]()
        func add(_ e: Exercise, _ s: LessonStage) { exercises.append(e); stages.append(s) }

        if level.review {
            reviewLevel(chapter, before, recognizable).forEach { add($0, .wordsReview) }
        } else if !newWords.isEmpty {
            let seen = newWords + before
            newWords.forEach { add(.wordIntro(.init(card: card($0))), .wordsLearn) }
            newWords.forEach { add(.recognize(recognize($0, distractors($0, newWords, before, options - 1))), .wordsRecognize) }
            newWords.rotated(by: index).prefix(2).forEach {
                add(.chooseSign(chooseSign($0, distractors($0, newWords, before, options - 1))), .wordsRecognize)
            }
            if newWords.count >= 2 { add(.matchPairs(match(newWords)), .wordsMatch) }
            trueFalsePair(newWords, seen, index).forEach { add($0, .wordsMatch) }
            newWords.forEach { add(.practice(practice($0)), .wordsPractice) }
            if !before.isEmpty {
                add(.quickRound(quickRound(review(before, levelIndex: index, max: quickRoundSize), seen)), .wordsReview)
                review(before, levelIndex: index + 1, max: maxReviewCamera).forEach { add(.practice(practice($0)), .wordsReview) }
            }
        }
        if exercises.isEmpty { return nil }
        let newIds = Set(newWords.map(\.id))
        let shown = Set(exercises.flatMap(\.itemIds))
        return Lesson(id: level.id, title: level.title, language: chapter.language, exercises: exercises, mock: false, stages: stages,
                      vocabulary: VocabularyInfo(number: index + 1,
                                                 words: (before + newWords).distinct { $0.id }.filter { shown.contains($0.id) }
                                                     .map { WordInfo(id: $0.id, word: $0.word, isNew: newIds.contains($0.id)) }))
    }

    /// Уровень-повторение: пары — из уровней 1, 3, 5…, быстрый раунд — из уровней 2, 4….
    private static func reviewLevel(_ chapter: VocabularyChapter, _ all: [VocabularyWord], _ recognizable: Set<String>) -> [Exercise] {
        if all.count < 2 { return all.map { .practice(practice($0)) } }
        let groups = chapter.levels.filter { !$0.review }.map { l in l.wordIds.compactMap(chapter.word) }.filter { !$0.isEmpty }
        let matchGroups = groups.enumerated().filter { $0.offset % 2 == 0 }.map(\.element).filter { $0.count >= 2 }.prefix(3)
        let quickGroups = groups.enumerated().filter { $0.offset % 2 == 1 }.map(\.element).prefix(2)
        var out = [Exercise]()
        matchGroups.forEach { out.append(.matchPairs(match($0))) }
        quickGroups.forEach { out.append(.quickRound(quickRound($0, all))) }
        let picks = groups.enumerated().compactMap { i, g in g.at(i % g.count) }.prefix(3)
        for (i, w) in picks.enumerated() { out.append(.trueFalse(trueFalse(w, all, matching: i % 2 == 0, offset: i))) }
        all.filter { recognizable.contains($0.gestureId) }.forEach { out.append(.practice(practice($0))) }
        return out
    }

    /// Слова прошлых уровней для повторения: по кругу из каждой группы, не больше max.
    public static func review(_ before: [VocabularyWord], levelIndex: Int, max: Int) -> [VocabularyWord] {
        if before.isEmpty || max <= 0 { return [] }
        let groups = before.orderedGroups { $0.category }.map { g in g.values.indices.map { g.values[($0 + levelIndex) % g.values.count] } }
        var picked = [VocabularyWord]()
        var round = 0
        while picked.count < max && groups.contains(where: { round < $0.count }) {
            for g in groups where round < g.count && picked.count < max && !picked.contains(g[round]) { picked.append(g[round]) }
            round += 1
        }
        return picked
    }

    /// Неверные варианты: сначала новые слова уровня, потом уже знакомые.
    private static func distractors(_ word: VocabularyWord, _ newWords: [VocabularyWord], _ before: [VocabularyWord], _ count: Int) -> [VocabularyWord] {
        Array((newWords + before).filter { $0.id != word.id && $0.word != word.word }.distinct { $0.word }.prefix(count))
    }

    private static func video(_ w: VocabularyWord) -> String { w.hasVideo ? (w.media.video ?? LetterMaterials.placeholder) : LetterMaterials.placeholder }

    public static func recognize(_ word: VocabularyWord, _ wrong: [VocabularyWord]) -> Exercise.Recognize {
        Exercise.Recognize(signId: word.gestureId, video: video(word), options: ([word] + wrong).map(\.word), answer: word.word, explanation: nil, itemId: word.id)
    }

    public static func chooseSign(_ word: VocabularyWord, _ wrong: [VocabularyWord]) -> Exercise.ChooseSign {
        Exercise.ChooseSign(prompt: word.word, options: ([word] + wrong).map { SignOption(signId: $0.gestureId, video: video($0)) },
                            answerSignId: word.gestureId, explanation: nil, itemId: word.id)
    }

    public static func match(_ words: [VocabularyWord]) -> Exercise.MatchPairs {
        Exercise.MatchPairs(pairs: words.map { MatchPair(itemId: $0.id, signId: $0.gestureId, word: $0.word, video: video($0)) }, words: words.map(\.word))
    }

    /// Два «Верно или нет»: одно совпадает с видео, другое нет.
    private static func trueFalsePair(_ newWords: [VocabularyWord], _ seen: [VocabularyWord], _ index: Int) -> [Exercise] {
        newWords.rotated(by: index + 1).prefix(2).enumerated().map { i, w in .trueFalse(trueFalse(w, seen, matching: i == 0, offset: index + i)) }
    }

    public static func trueFalse(_ word: VocabularyWord, _ seen: [VocabularyWord], matching: Bool, offset: Int) -> Exercise.TrueFalse {
        let others = seen.filter { $0.id != word.id && $0.word != word.word }.map(\.word).distinctElements()
        let shown = matching || others.isEmpty ? word.word : others[offset % others.count]
        return Exercise.TrueFalse(itemId: word.id, signId: word.gestureId, video: video(word), answer: word.word, shown: shown, alternatives: others)
    }

    /// «Быстрый раунд»: на каждое слово — оно и одно другое знакомое слово.
    public static func quickRound(_ words: [VocabularyWord], _ seen: [VocabularyWord]) -> Exercise.QuickRound {
        Exercise.QuickRound(items: words.enumerated().map { i, w in
            let others = seen.filter { $0.id != w.id && $0.word != w.word }
            let other = others.at((i + 1) % max(others.count, 1))
            return QuickItem(itemId: w.id, signId: w.gestureId, video: video(w), options: [w.word] + (other.map { [$0.word] } ?? []), answer: w.word)
        })
    }

    /// Камера: показать жест слова. Самозачёта нет: без проверки распознавателем жест не засчитывается.
    public static func practice(_ word: VocabularyWord) -> Exercise.Practice {
        Exercise.Practice(signId: word.gestureId, video: word.media.video ?? LetterMaterials.placeholder, hint: nil, explanation: nil,
                          target: word.word, selfPractice: false, word: true, itemId: word.id)
    }

    private static func card(_ w: VocabularyWord) -> WordCard {
        WordCard(id: w.id, word: w.word, translation: w.translation, meaning: w.meaning, example: w.example, explanation: w.explanation,
                 status: w.status, gestureValidated: w.gestureValidated, hasVideo: w.hasVideo,
                 video: w.hasVideo ? w.media.video : nil, gestureExplanation: w.gesture.explanation)
    }
}
