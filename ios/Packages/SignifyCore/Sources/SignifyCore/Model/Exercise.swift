// Порт domain/model/Exercise.kt. Новый тип = новый case здесь, ветка в парсере,
// проверка в Grader и экран. Движок урока (LessonSession) при этом не меняется.

public enum Exercise: Equatable, Hashable, Sendable {
    case watchLearn(WatchLearn)
    case recognize(Recognize)
    case chooseSign(ChooseSign)
    case matchPairs(MatchPairs)
    case trueFalse(TrueFalse)
    case quickRound(QuickRound)
    case recall(Recall)
    case practice(Practice)
    case conversation(Conversation)
    case letterIntro(LetterIntro)
    case wordIntro(WordIntro)
    case materialPending(MaterialPending)

    /// Посмотри жест и запомни. Не проверяется.
    public struct WatchLearn: Equatable, Hashable, Sendable {
        public var signId: String, video: String, meaning: String, explanation: String?
        public init(signId: String, video: String, meaning: String, explanation: String?) {
            self.signId = signId; self.video = video; self.meaning = meaning; self.explanation = explanation
        }
    }
    /// Видео жеста → выбери значение.
    public struct Recognize: Equatable, Hashable, Sendable {
        public var signId: String, video: String, options: [String], answer: String, explanation: String?
        /// id слова словаря (глава из слов); nil — signId.
        public var itemId: String?
        public init(signId: String, video: String, options: [String], answer: String, explanation: String?, itemId: String? = nil) {
            self.signId = signId; self.video = video; self.options = options; self.answer = answer; self.explanation = explanation; self.itemId = itemId
        }
    }
    /// Значение → выбери верный жест из нескольких видео.
    public struct ChooseSign: Equatable, Hashable, Sendable {
        public var prompt: String, options: [SignOption], answerSignId: String, explanation: String?
        public var itemId: String?
        public init(prompt: String, options: [SignOption], answerSignId: String, explanation: String?, itemId: String? = nil) {
            self.prompt = prompt; self.options = options; self.answerSignId = answerSignId; self.explanation = explanation; self.itemId = itemId
        }
    }
    /// «Соедини пары»: видео слева, слова справа (words — порядок правой колонки).
    public struct MatchPairs: Equatable, Hashable, Sendable {
        public var pairs: [MatchPair], words: [String], explanation: String?
        public init(pairs: [MatchPair], words: [String], explanation: String? = nil) {
            self.pairs = pairs; self.words = words; self.explanation = explanation
        }
    }
    /// «Верно или нет»: видео жеста и слово рядом — это оно?
    public struct TrueFalse: Equatable, Hashable, Sendable {
        public var itemId: String, signId: String, video: String
        /// Слово на видео.
        public var answer: String
        /// Слово, которое показываем рядом с видео.
        public var shown: String
        /// Другие слова, которые можно показать при повторе.
        public var alternatives: [String]
        public var explanation: String?
        public var isMatch: Bool { shown == answer }
        public init(itemId: String, signId: String, video: String, answer: String, shown: String, alternatives: [String], explanation: String? = nil) {
            self.itemId = itemId; self.signId = signId; self.video = video; self.answer = answer; self.shown = shown; self.alternatives = alternatives; self.explanation = explanation
        }
    }
    /// «Быстрый раунд»: несколько видео подряд, на каждое — слово из двух.
    public struct QuickRound: Equatable, Hashable, Sendable {
        public var items: [QuickItem], explanation: String?
        public init(items: [QuickItem], explanation: String? = nil) { self.items = items; self.explanation = explanation }
    }
    /// Значение → покажи жест по памяти → оцени себя.
    public struct Recall: Equatable, Hashable, Sendable {
        public var signId: String, video: String, prompt: String, explanation: String?
        public init(signId: String, video: String, prompt: String, explanation: String?) {
            self.signId = signId; self.video = video; self.prompt = prompt; self.explanation = explanation
        }
    }
    /// Повтори жест перед камерой.
    public struct Practice: Equatable, Hashable, Sendable {
        public var signId: String, video: String, hint: String?, explanation: String?
        /// Что показать крупно (буква уровня или слово).
        public var target: String?
        /// Можно ли без ИИ засчитать «Я потренировался». У букв — да, у слов — нет.
        public var selfPractice: Bool
        /// Цель — слово (а не буква).
        public var word: Bool
        public var itemId: String?
        public init(signId: String, video: String, hint: String?, explanation: String?, target: String? = nil,
                    selfPractice: Bool = true, word: Bool = false, itemId: String? = nil) {
            self.signId = signId; self.video = video; self.hint = hint; self.explanation = explanation; self.target = target
            self.selfPractice = selfPractice; self.word = word; self.itemId = itemId
        }
    }
    /// Диалог: реплики собеседника и ходы ученика.
    public struct Conversation: Equatable, Hashable, Sendable {
        public var title: String, turns: [ConversationTurn], explanation: String?
        public init(title: String, turns: [ConversationTurn], explanation: String?) { self.title = title; self.turns = turns; self.explanation = explanation }
    }
    /// Знакомство со всеми буквами уровня. Создаётся приложением.
    public struct LetterIntro: Equatable, Hashable, Sendable {
        public var cards: [IntroCard]
        public init(cards: [IntroCard]) { self.cards = cards }
    }
    /// «Новый жест» в главе из слов.
    public struct WordIntro: Equatable, Hashable, Sendable {
        public var card: WordCard
        public init(card: WordCard) { self.card = card }
    }
    /// Буква без учебного материала: «материал готовится».
    public struct MaterialPending: Equatable, Hashable, Sendable {
        public var char: String, signId: String
        public init(char: String, signId: String) { self.char = char; self.signId = signId }
    }

    /// Ключ типа, как в JSON урока.
    public var type: String {
        switch self {
        case .watchLearn: "watch_learn"
        case .recognize: "recognize"
        case .chooseSign: "choose_sign"
        case .matchPairs: "match_pairs"
        case .trueFalse: "true_false"
        case .quickRound: "quick_round"
        case .recall: "recall"
        case .practice: "practice"
        case .conversation: "conversation"
        case .letterIntro: "letter_intro"
        case .wordIntro: "word_intro"
        case .materialPending: "material_pending"
        }
    }

    /// Какие жесты тренирует задание.
    public var signIds: [String] {
        switch self {
        case .watchLearn(let e): [e.signId]
        case .recognize(let e): [e.signId]
        case .chooseSign(let e): [e.answerSignId]
        case .matchPairs(let e): e.pairs.map(\.signId)
        case .trueFalse(let e): [e.signId]
        case .quickRound(let e): e.items.map(\.signId)
        case .recall(let e): [e.signId]
        case .practice(let e): [e.signId]
        case .conversation(let e):
            e.turns.flatMap { t -> [String] in if case .partner(let p) = t { return p.signIds } else { return [] } }.distinctElements()
        case .letterIntro(let e): e.cards.filter(\.available).map(\.signId)
        case .wordIntro: []
        case .materialPending: []
        }
    }

    /// Что проверяет задание: жесты или слова словаря.
    public var itemIds: [String] {
        switch self {
        case .recognize(let e): [e.itemId ?? e.signId]
        case .chooseSign(let e): [e.itemId ?? e.answerSignId]
        case .matchPairs(let e): e.pairs.map(\.itemId)
        case .trueFalse(let e): [e.itemId]
        case .quickRound(let e): e.items.map(\.itemId)
        case .practice(let e): [e.itemId ?? e.signId]
        case .wordIntro(let e): [e.card.id]
        default: signIds
        }
    }

    /// Объяснение после ответа.
    public var explanation: String? {
        switch self {
        case .watchLearn(let e): e.explanation
        case .recognize(let e): e.explanation
        case .chooseSign(let e): e.explanation
        case .matchPairs(let e): e.explanation
        case .trueFalse(let e): e.explanation
        case .quickRound(let e): e.explanation
        case .recall(let e): e.explanation
        case .practice(let e): e.explanation
        case .conversation(let e): e.explanation
        case .letterIntro, .wordIntro, .materialPending: nil
        }
    }

    /// Нужно ли ответить, или задание просто показывает материал.
    public var graded: Bool {
        switch self {
        case .watchLearn, .letterIntro, .wordIntro, .materialPending: false
        default: true
        }
    }

    public var isPractice: Bool { if case .practice = self { return true } else { return false } }
}

/// Карточка знакомства с буквой.
public struct IntroCard: Equatable, Hashable, Sendable {
    public var char: String, signId: String, available: Bool, video: String?, explanation: String?
    public init(char: String, signId: String, available: Bool, video: String?, explanation: String?) {
        self.char = char; self.signId = signId; self.available = available; self.video = video; self.explanation = explanation
    }
}

public struct SignOption: Equatable, Hashable, Sendable {
    public var signId: String, video: String
    public init(signId: String, video: String) { self.signId = signId; self.video = video }
}

/// Пара для «Соедини пары».
public struct MatchPair: Equatable, Hashable, Sendable {
    public var itemId: String, signId: String, word: String, video: String
    public init(itemId: String, signId: String, word: String, video: String) { self.itemId = itemId; self.signId = signId; self.word = word; self.video = video }
}

/// Один вопрос «Быстрого раунда».
public struct QuickItem: Equatable, Hashable, Sendable {
    public var itemId: String, signId: String, video: String, options: [String], answer: String
    public init(itemId: String, signId: String, video: String, options: [String], answer: String) {
        self.itemId = itemId; self.signId = signId; self.video = video; self.options = options; self.answer = answer
    }
}

public enum ConversationTurn: Equatable, Hashable, Sendable {
    /// Собеседник показывает жест(ы).
    case partner(Partner)
    /// Ученик выбирает ответ.
    case learnerChoice(LearnerChoice)

    public struct Partner: Equatable, Hashable, Sendable {
        public var signIds: [String], video: String, caption: String
        public init(signIds: [String], video: String, caption: String) { self.signIds = signIds; self.video = video; self.caption = caption }
    }
    public struct LearnerChoice: Equatable, Hashable, Sendable {
        public var prompt: String, options: [String], answer: String
        public init(prompt: String, options: [String], answer: String) { self.prompt = prompt; self.options = options; self.answer = answer }
    }
}
