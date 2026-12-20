import Foundation

// Порт domain/session/LessonSession.kt: движок урока. Ведёт очередь заданий, проверяет ответы,
// начисляет XP, планирует ОТЛОЖЕННЫЙ повтор ошибок и собирает итог.
// - после ошибки показываем верный ответ и идём дальше; вопрос вернётся через 2–3 задания;
// - не больше maxAttempts попыток на вопрос;
// - точность «с первого раза» считается только по первым показам.

public final class LessonSession {
    /// Сколько заданий минимум между ошибкой и её повтором.
    public static let minGap = 2
    /// Попыток на один вопрос (первая + 2 повтора).
    public static let maxAttempts = 3
    /// Тип записи в журнале для тренировки перед камерой без ИИ-проверки.
    public static let practiceSelf = "practice_self"

    public let lesson: Lesson
    private let seed: Int64
    private let clock: () -> Int64
    private let onAttempt: (Attempt) -> Void

    private struct Item: Hashable {
        var index: Int
        var attempt: Int
        var retryOf: Int? = nil
        var copy: Bool = false
    }

    private var queue: [Item]
    private var rng: KotlinRandom
    private var asked = OrderedSet<Int>()
    private var wrongOnce = OrderedSet<Int>()
    private var open = OrderedSet<Int>()
    private var corrected = OrderedSet<Int>()
    private var unresolved = OrderedSet<Int>()
    private var solved = OrderedSet<Int>()
    private var tries = [Int: Int]()
    private var practised = OrderedSet<String>()
    private var aiVerified = OrderedSet<String>()
    private var aiAttempted = OrderedSet<String>()
    private var itemAsked = [String: Int]()
    private var itemFirstTry = [String: Int]()
    private var itemWrong = OrderedSet<String>()
    private var correctFirstTry = 0
    private var originalsDone = 0
    private var xp = 0
    private let startedAt: Int64
    private var lastShown = [Int: Exercise]()
    private var wrongItems = [Int: [String]]()
    private var variants = [Item: Exercise]()

    /// Ответ на текущее задание (nil, пока ученик не ответил).
    public private(set) var lastGrade: Grade?

    public init(source: Lesson, seed: Int64 = 0, clock: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) },
                onAttempt: @escaping (Attempt) -> Void = { _ in }) {
        self.seed = seed
        self.clock = clock
        self.onAttempt = onAttempt
        lesson = AttemptOrder.prepare(source, seed: seed)
        queue = lesson.exercises.indices.map { Item(index: $0, attempt: 1) }
        rng = KotlinRandom(seed: seed ^ 0x5EED)
        startedAt = clock()
    }

    private var head: Item? { queue.first }
    public var current: Exercise? { head.map(shown) }

    private func shown(_ item: Item) -> Exercise {
        let base = lesson.exercises[item.index]
        guard let key = item.retryOf, let previous = lastShown[key] else { return base }
        if let v = variants[item] { return v }
        var r = KotlinRandom(seed: seed &* 31 &+ Int64(key) &* 7919 &+ Int64(item.attempt))
        let v = AttemptOrder.retryVariant(base, previous: previous, rng: &r, wrongItemIds: wrongItems[key])
        variants[item] = v
        return v
    }

    public var currentStage: LessonStage? { head.flatMap { lesson.stageAt($0.index) } }
    public var currentAttempt: Int { head?.attempt ?? 0 }
    public var isFinished: Bool { queue.isEmpty }
    public var earnedXp: Int { xp }
    /// Сколько заданий пройдено (для полосы прогресса). Повторы не считаются.
    public var done: Int { originalsDone }
    public var total: Int { lesson.exercises.count }
    /// Сейчас идёт повтор вопроса, где была ошибка.
    public var isRetryRound: Bool { head?.retryOf != nil }

    /// Проверить ответ на текущее задание. Повторный вызов до next() ничего не меняет.
    @discardableResult
    public func answer(_ answer: Answer) -> Grade {
        if let g = lastGrade { return g }
        let item = queue[0]
        let exercise = shown(item)
        let grade = Grader.grade(exercise, answer)
        lastGrade = grade
        xp += XpRules.forAnswer(exercise, grade, attemptNumber: item.attempt)
        let key = item.retryOf ?? item.index
        lastShown[key] = exercise
        if let w = grade.wrongItemIds { wrongItems[key] = w }
        if counts(exercise, grade) {
            tries[key, default: 0] += 1
            let clean = grade.correct && grade.fixedMistakes == 0
            if item.retryOf == nil {
                asked.insert(item.index)
                if clean { correctFirstTry += 1 }
            }
            if grade.correct { solved.insert(key) }
            if !clean { wrongOnce.insert(key); open.insert(key) }
            else if open.contains(key) { open.remove(key); corrected.insert(key) }
            // Ошибки исправлены внутри самого задания (диалог) — тоже «исправлено».
            if grade.correct && grade.fixedMistakes > 0 && open.contains(key) { open.remove(key); corrected.insert(key) }
            if item.retryOf == nil {
                for id in exercise.itemIds {
                    itemAsked[id, default: 0] += 1
                    let wrongHere = grade.wrongItemIds.map { $0.contains(id) } ?? (!grade.correct || grade.fixedMistakes > 0)
                    if !wrongHere { itemFirstTry[id, default: 0] += 1 } else { itemWrong.insert(id) }
                }
            }
        }
        if grade.unchecked || grade.aiChecked, let s = exercise.signIds.first { practised.insert(s) }
        if grade.aiChecked && grade.correct, let s = exercise.signIds.first { aiVerified.insert(s) }
        if grade.aiChecked, let s = exercise.signIds.first { aiAttempted.insert(s) }
        // В журнал попыток — только настоящие попытки.
        switch exercise {
        case .letterIntro, .materialPending, .wordIntro: break
        default:
            if !grade.skipped {
                onAttempt(Attempt(timestampMs: clock(), language: lesson.language, lessonId: lesson.id,
                                  exerciseType: grade.unchecked ? Self.practiceSelf : exercise.type,
                                  signId: exercise.signIds.first, correct: grade.correct, score: grade.score, attemptNumber: item.attempt))
            }
        }
        return grade
    }

    /// Можно ли сразу повторить текущую попытку у камеры.
    public var canRetryNow: Bool {
        guard let g = lastGrade, let item = head else { return false }
        if !lesson.exercises[item.index].isPractice || g.correct || g.skipped || g.unchecked { return false }
        return (tries[item.retryOf ?? item.index] ?? 0) < Self.maxAttempts
    }

    /// Камера не засчитала жест — следующая попытка того же задания.
    @discardableResult
    public func retryNow() -> Bool {
        guard canRetryNow else { return false }
        var item = queue[0]
        item.retryOf = item.retryOf ?? item.index
        item.attempt += 1
        queue[0] = item
        lastGrade = nil
        return true
    }

    /// Перейти к следующему заданию. Ошибка планируется на повтор через несколько заданий.
    public func next() {
        guard let grade = lastGrade else { return }
        let item = queue.removeFirst()
        lastGrade = nil
        if !item.copy { originalsDone += 1 }
        let exercise = lesson.exercises[item.index]
        let key = item.retryOf ?? item.index
        if !counts(exercise, grade) || grade.correct { return }
        if (tries[key] ?? 0) >= Self.maxAttempts {
            unresolved.insert(key)
            return
        }
        scheduleRetry(key: key, attempt: item.attempt + 1)
    }

    private func scheduleRetry(key: Int, attempt: Int) {
        let original = lesson.exercises[key]
        let sign = original.itemIds.first
        // Тот же жест и так спросят позже (не сразу) — этот вопрос и станет повтором.
        let later = queue.firstIndex { $0.retryOf == nil && !asked.contains($0.index) && sameQuestion(lesson.exercises[$0.index], original) } ?? -1
        if later >= Self.minGap - 1 {
            queue[later].attempt = attempt
            queue[later].retryOf = key
            return
        }
        // Иначе — копия вопроса через 2–3 задания, не вплотную к заданию с тем же жестом.
        let gap = Self.minGap + rng.nextInt(2)
        var p = min(gap, queue.count)
        while p < queue.count && !lesson.exercises[queue[p].index].graded { p += 1 }
        while p >= 1 && p < queue.count && lesson.exercises[queue[p - 1].index].itemIds.first == sign { p += 1 }
        queue.insert(Item(index: key, attempt: attempt, retryOf: key, copy: true), at: min(p, queue.count))
    }

    private func sameQuestion(_ a: Exercise, _ b: Exercise) -> Bool {
        a.graded && a.itemIds.count == 1 && a.itemIds == b.itemIds && a.type == b.type
    }

    private func counts(_ e: Exercise, _ g: Grade) -> Bool { e.graded && !g.skipped && !g.unchecked }

    /// Итог. Бонусы начисляются один раз, когда урок закончен.
    public func result() -> LessonResult {
        precondition(isFinished, "Урок ещё не закончен")
        let perfect = wrongOnce.isEmpty
        let bonus = XpRules.lessonBonus + (perfect ? XpRules.perfectBonus : 0)
        let letters = (lesson.level?.letters ?? []).map { l -> LetterStat in
            let mine = asked.filter { lesson.exercises[$0].signIds.count == 1 && lesson.exercises[$0].signIds[0] == l.signId }
            return LetterStat(char: l.char, signId: l.signId, available: l.available, questions: mine.count,
                              correctFirstTry: mine.filter { !wrongOnce.contains($0) }.count,
                              solved: mine.filter { solved.contains($0) }.count,
                              practised: practised.contains(l.signId), aiVerified: aiVerified.contains(l.signId), aiAttempted: aiAttempted.contains(l.signId))
        }
        return LessonResult(
            lessonId: lesson.id, language: lesson.language, xp: xp + bonus, correctFirstTry: correctFirstTry, graded: asked.count,
            mistakes: wrongOnce.map { lesson.exercises[$0] },
            newSignIds: lesson.exercises.compactMap { if case .watchLearn(let w) = $0 { return w.signId } else { return nil } },
            startedAtMs: startedAt, finishedAtMs: clock(), mistakesCorrected: corrected.count,
            unresolved: unresolved.map { lesson.exercises[$0] }, solved: asked.filter { solved.contains($0) }.count,
            practisedSignIds: practised.asSet, aiVerifiedSignIds: aiVerified.asSet, letters: letters,
            words: (lesson.vocabulary?.words ?? []).map { w in
                WordStat(id: w.id, word: w.word, isNew: w.isNew, questions: itemAsked[w.id] ?? 0,
                         correctFirstTry: itemFirstTry[w.id] ?? 0, needsPractice: itemWrong.contains(w.id))
            }.filter { $0.questions > 0 })
    }
}

/// Итог по букве уровня: только реальные ответы в этом уроке.
public struct LetterStat: Equatable, Sendable {
    public var char: String, signId: String, available: Bool, questions: Int, correctFirstTry: Int, solved: Int, practised: Bool
    /// Распознаватель засчитал жест. Это не «освоение».
    public var aiVerified: Bool = false
    public var aiAttempted: Bool = false
}

/// Итог по слову: только ответы в этом уроке.
public struct WordStat: Equatable, Sendable {
    public var id: String, word: String, isNew: Bool, questions: Int, correctFirstTry: Int, needsPractice: Bool
}

public struct LessonResult: Equatable, Sendable {
    public static let reviewSuffix = "~review"

    public var lessonId: String
    public var language: String
    public var xp: Int
    public var correctFirstTry: Int
    /// Сколько разных вопросов было (без повторов).
    public var graded: Int
    /// Задания, в которых была хотя бы одна ошибка.
    public var mistakes: [Exercise]
    public var newSignIds: [String]
    public var startedAtMs: Int64
    public var finishedAtMs: Int64
    public var mistakesCorrected: Int = 0
    /// Вопросы, которые так и не решены после всех попыток.
    public var unresolved: [Exercise] = []
    public var solved: Int
    public var practisedSignIds: Set<String> = []
    public var aiVerifiedSignIds: Set<String> = []
    public var letters: [LetterStat] = []
    public var words: [WordStat] = []

    /// Точность с первого раза.
    public var accuracy: Float { graded == 0 ? 1 : Float(correctFirstTry) / Float(graded) }
    /// Итоговая точность (с учётом исправленных ошибок).
    public var finalAccuracy: Float { graded == 0 ? 1 : Float(solved) / Float(graded) }

    /// Короткий урок «Повторить ошибки».
    public func mistakesLesson(base: Lesson) -> Lesson? {
        if mistakes.isEmpty { return nil }
        var l = base
        l.id = base.id + Self.reviewSuffix
        l.title = "Повторение ошибок"
        l.exercises = mistakes
        l.stages = []
        l.level = nil
        l.vocabulary = nil
        return l
    }
}
