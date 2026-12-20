// Порт domain/session/AttemptOrder.kt: случайный порядок для одной попытки урока.
// Всё решается один раз по зерну. Генератор тот же, что в Kotlin (KotlinRandom),
// поэтому с одинаковым зерном урок перемешан так же, как на Android.

public enum AttemptOrder {
    public static func prepare(_ lesson: Lesson, seed: Int64) -> Lesson {
        var rng = KotlinRandom(seed: seed)
        var indices = Array(lesson.exercises.indices)
        if lesson.stages.count == lesson.exercises.count {
            let recognize = shuffleBlock(&indices, lesson, .recognize, &rng, avoid: nil)
            _ = shuffleBlock(&indices, lesson, .review, &rng, avoid: recognize)
            for stage in LessonStage.allCases where stage.shuffled && stage != .recognize && stage != .review {
                _ = shuffleBlock(&indices, lesson, stage, &rng, avoid: nil)
            }
        }
        var answerPos = [String: Int]()
        var out = lesson
        out.exercises = indices.map { shuffleOptions(lesson.exercises[$0], &rng, &answerPos) }
        if lesson.stages.count == lesson.exercises.count { out.stages = indices.map { lesson.stages[$0] } }
        return out
    }

    /// Перемешать индексы одного этапа на месте. Возвращает порядок жестов этапа.
    private static func shuffleBlock(_ indices: inout [Int], _ lesson: Lesson, _ stage: LessonStage, _ rng: inout KotlinRandom, avoid: [String?]?) -> [String?] {
        let positions = indices.indices.filter { lesson.stages[indices[$0]] == stage }
        if positions.isEmpty { return [] }
        var block = positions.map { indices[$0] }.kotlinShuffled(&rng)
        func signs(_ b: [Int]) -> [String?] { b.map { lesson.exercises[$0].itemIds.first } }
        // Повторение не должно идти тем же порядком, что первый этап.
        if let avoid, block.count > 1, signs(block) == avoid { block = block.shiftedByOne() }
        for (k, pos) in positions.enumerated() { indices[pos] = block[k] }
        return signs(block)
    }

    private static func shuffleOptions(_ e: Exercise, _ rng: inout KotlinRandom, _ answerPos: inout [String: Int]) -> Exercise {
        switch e {
        case .recognize(var r):
            var options = r.options.distinctElements().kotlinShuffled(&rng)
            // Тот же вопрос второй раз: верный ответ — на другом месте.
            if let previous = answerPos[r.signId], options.count > 1, (options.firstIndex(of: r.answer) ?? -1) == previous {
                options = options.shiftedByOne()
            }
            answerPos[r.signId] = options.firstIndex(of: r.answer) ?? -1
            r.options = options
            return .recognize(r)
        case .chooseSign(var c):
            c.options = c.options.distinct { $0.signId }.kotlinShuffled(&rng)
            return .chooseSign(c)
        case .matchPairs(var m):
            let pairs = m.pairs.kotlinShuffled(&rng)
            m.words = notInRowOrder(m.words.kotlinShuffled(&rng), pairs)
            m.pairs = pairs
            return .matchPairs(m)
        case .quickRound(var q):
            q.items = q.items.kotlinShuffled(&rng).map { var i = $0; i.options = i.options.distinctElements().kotlinShuffled(&rng); return i }
            return .quickRound(q)
        default:
            return e
        }
    }

    /// Вариант задания для повтора после ошибки: варианты перемешаны заново,
    /// верный ответ стоит на другом месте, чем в прошлый раз.
    public static func retryVariant(_ e: Exercise, previous: Exercise, rng: inout KotlinRandom, wrongItemIds: [String]?) -> Exercise {
        switch e {
        case .recognize(var r):
            var before = -1
            if case .recognize(let p) = previous { before = p.options.firstIndex(of: r.answer) ?? -1 }
            r.options = moveAnswer(r.options.distinctElements().kotlinShuffled(&rng), r.answer, before)
            return .recognize(r)
        case .chooseSign(var c):
            var before = -1
            if case .chooseSign(let p) = previous { before = p.options.firstIndex { $0.signId == c.answerSignId } ?? -1 }
            let shuffled = c.options.distinct { $0.signId }.kotlinShuffled(&rng)
            // Верного варианта нет среди вариантов (битый урок): оставляем задание как есть.
            guard let answer = shuffled.first(where: { $0.signId == c.answerSignId }) else { return e }
            c.options = moveAnswer(shuffled, answer, before)
            return .chooseSign(c)
        case .matchPairs(var m):
            var prev: Exercise.MatchPairs?
            if case .matchPairs(let p) = previous { prev = p }
            var pairs = m.pairs.kotlinShuffled(&rng)
            var words = m.words.kotlinShuffled(&rng)
            if let prev, pairs.count > 1, pairs == prev.pairs { pairs = pairs.shiftedByOne() }
            if let prev, words.count > 1, words == prev.words { words = words.shiftedByOne() }
            m.pairs = pairs
            m.words = notInRowOrder(words, pairs)
            return .matchPairs(m)
        case .quickRound(var q):
            let keep = Set(wrongItemIds ?? [])
            var items = q.items.filter { keep.isEmpty || keep.contains($0.itemId) }
            if items.isEmpty { items = q.items }
            q.items = items.kotlinShuffled(&rng).map { var i = $0; i.options = i.options.distinctElements().kotlinShuffled(&rng); return i }
            return .quickRound(q)
        case .trueFalse(var t):
            var last = t.shown
            if case .trueFalse(let p) = previous { last = p.shown }
            let choices = (t.alternatives + [t.answer]).distinctElements().filter { $0 != last }
            if choices.isEmpty { return e }
            t.shown = choices[rng.nextInt(choices.count)]
            return .trueFalse(t)
        default:
            return e
        }
    }

    /// Слова не должны стоять ровно напротив своих видео.
    private static func notInRowOrder(_ words: [String], _ pairs: [MatchPair]) -> [String] {
        words.count > 1 && words == pairs.map(\.word) ? words.shiftedByOne() : words
    }

    /// Если верный ответ остался на прежнем месте — сдвинуть варианты на одну позицию.
    private static func moveAnswer<T: Equatable>(_ options: [T], _ answer: T, _ before: Int) -> [T] {
        options.count > 1 && (options.firstIndex(of: answer) ?? -1) == before ? options.shiftedByOne() : options
    }
}
