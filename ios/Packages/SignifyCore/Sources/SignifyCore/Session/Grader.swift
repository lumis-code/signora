// Порт domain/session/Grader.kt: ответы, проверка, правила XP и награда за повтор урока.

/// Ответ ученика на задание.
public enum Answer: Equatable, Sendable {
    /// Watch and Learn: «Понятно».
    case acknowledge
    /// Recognize: выбранное значение.
    case option(String)
    /// ChooseSign: выбранный жест.
    case sign(String)
    /// Recall: самооценка.
    case selfReport(Bool)
    /// Practice: результат проверки камерой.
    case camera(CheckResult)
    /// Practice: «Не могу сейчас». Не ошибка, без XP.
    case skip
    /// Practice без ИИ-проверки: «Я потренировался».
    case practiced
    /// Conversation: сколько ходов ученик ответил неверно.
    case dialog(mistakes: Int)
    /// MatchPairs / QuickRound: в каких словах ошибка (пусто — без ошибок).
    case items(wrongItemIds: [String])
    /// TrueFalse: «Да, это оно» / «Нет».
    case yesNo(Bool)
}

public struct Grade: Equatable, Sendable {
    public var correct: Bool
    public var skipped: Bool = false
    public var score: Float?
    /// Правильный ответ словами (для экрана «неверно»).
    public var correctAnswer: String?
    /// Ответ не проверялся (тренировка без ИИ).
    public var unchecked: Bool = false
    /// Сколько ошибок ученик исправил по ходу задания (диалог).
    public var fixedMistakes: Int = 0
    /// Подсказки распознавателя.
    public var hints: [String] = []
    /// Ответ проверил распознаватель (ИИ).
    public var aiChecked: Bool = false
    /// Задание из нескольких слов: в каких словах ошибка. nil — ко всем словам.
    public var wrongItemIds: [String]?

    public init(correct: Bool, skipped: Bool = false, score: Float? = nil, correctAnswer: String? = nil, unchecked: Bool = false,
                fixedMistakes: Int = 0, hints: [String] = [], aiChecked: Bool = false, wrongItemIds: [String]? = nil) {
        self.correct = correct; self.skipped = skipped; self.score = score; self.correctAnswer = correctAnswer; self.unchecked = unchecked
        self.fixedMistakes = fixedMistakes; self.hints = hints; self.aiChecked = aiChecked; self.wrongItemIds = wrongItemIds
    }
}

/// Проверяет ответ. Чистая функция.
public enum Grader {
    public static func grade(_ exercise: Exercise, _ answer: Answer) -> Grade {
        switch exercise {
        case .watchLearn, .letterIntro, .materialPending, .wordIntro:
            return Grade(correct: true)
        case .recognize(let e):
            if case .option(let picked) = answer { return Grade(correct: picked == e.answer, correctAnswer: e.answer) }
            return Grade(correct: false, correctAnswer: e.answer)
        case .chooseSign(let e):
            if case .sign(let picked) = answer { return Grade(correct: picked == e.answerSignId, correctAnswer: e.prompt) }
            return Grade(correct: false, correctAnswer: e.prompt)
        case .recall(let e):
            var ok = false
            if case .selfReport(let s) = answer { ok = s }
            return Grade(correct: ok, score: ok ? 1 : 0, correctAnswer: e.prompt)
        case .practice:
            switch answer {
            case .camera(let r): return Grade(correct: r.recognized, score: r.confidence, hints: r.hints, aiChecked: true)
            case .practiced: return Grade(correct: true, unchecked: true)
            default: return Grade(correct: false, skipped: true)
            }
        case .matchPairs:
            let wrong: [String]
            if case .items(let w) = answer { wrong = w.distinctElements() } else { wrong = exercise.itemIds }
            return Grade(correct: wrong.isEmpty, wrongItemIds: wrong)
        case .quickRound(let e):
            let wrong: [String]
            if case .items(let w) = answer { wrong = w.distinctElements() } else { wrong = exercise.itemIds }
            let words = e.items.filter { wrong.contains($0.itemId) }.map(\.answer).joined(separator: ", ")
            return Grade(correct: wrong.isEmpty, correctAnswer: words.isEmpty ? nil : words, wrongItemIds: wrong)
        case .trueFalse(let e):
            var yes: Bool?
            if case .yesNo(let y) = answer { yes = y }
            return Grade(correct: yes != nil && yes == e.isMatch, correctAnswer: e.answer)
        case .conversation:
            // Диалог доведён до конца = засчитан. Исправленные ошибки уменьшают XP и точность.
            if case .dialog(let mistakes) = answer { return Grade(correct: true, fixedMistakes: mistakes) }
            return Grade(correct: false)
        }
    }
}

/// Правила начисления XP (как на Android).
public enum XpRules {
    public static let lessonBonus = 10
    public static let perfectBonus = 5
    /// Тренировка перед камерой без ИИ-проверки.
    public static let practiceUnchecked = 5

    public static func base(_ exercise: Exercise) -> Int {
        switch exercise {
        case .watchLearn, .letterIntro, .wordIntro: 2
        case .materialPending: 0
        case .practice, .matchPairs, .quickRound: 15
        default: 10
        }
    }

    /// Со второй попытки — половина XP. Пропуск — 0.
    public static func forAnswer(_ exercise: Exercise, _ grade: Grade, attemptNumber: Int) -> Int {
        if grade.skipped || !grade.correct { return 0 }
        if grade.unchecked { return practiceUnchecked }
        if attemptNumber == 1 && grade.fixedMistakes == 0 { return base(exercise) }
        return max(base(exercise) / 2, 1)
    }
}

/// Награда за прохождение урока: XP — только за ПЕРВОЕ сохранённое прохождение.
public enum ReplayXp {
    public enum Kind: String, Sendable { case first = "First", replay = "Replay" }
    public struct Award: Equatable, Sendable {
        public var xp: Int, kind: Kind
        public init(xp: Int, kind: Kind) { self.xp = xp; self.kind = kind }
    }
    public struct PastRun: Equatable, Sendable {
        public var lessonId: String, finishedAtMs: Int64, xp: Int
        public init(lessonId: String, finishedAtMs: Int64, xp: Int) { self.lessonId = lessonId; self.finishedAtMs = finishedAtMs; self.xp = xp }
    }

    public static func key(_ lessonId: String) -> String { lessonId.removingSuffix(LessonResult.reviewSuffix) }

    /// legacyIds — старые уроки отдельных букв этого уровня: одни и те же буквы не награждаются дважды.
    public static func award(lessonId: String, earnedXp: Int, past: [PastRun], legacyIds: Set<String> = []) -> Award {
        let k = key(lessonId)
        if past.contains(where: { key($0.lessonId) == k }) { return Award(xp: 0, kind: .replay) }
        let legacyXp = past.filter { legacyIds.contains(key($0.lessonId)) }.reduce(0) { $0 + $1.xp }
        let xp = max(earnedXp - legacyXp, 0)
        return legacyXp > 0 && xp == 0 ? Award(xp: 0, kind: .replay) : Award(xp: xp, kind: .first)
    }
}
