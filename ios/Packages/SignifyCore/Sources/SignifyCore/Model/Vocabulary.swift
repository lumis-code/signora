import Foundation
// Порт domain/model/Vocabulary.kt: словарь главы из слов (content/vocabulary).
// Четыре состояния слова не смешиваются: есть в словаре / жест проверен носителем /
// есть видео / жест знает распознаватель.

public struct VocabularyChapter: Equatable, Sendable {
    public var id: String
    public var language: String
    public var title: String
    public var version: Int
    public var words: [VocabularyWord]
    public var levels: [VocabularyLevel]

    public init(id: String, language: String, title: String, version: Int, words: [VocabularyWord], levels: [VocabularyLevel]) {
        self.id = id; self.language = language; self.title = title; self.version = version; self.words = words; self.levels = levels
    }

    public func word(_ id: String) -> VocabularyWord? { words.first { $0.id == id } }
    /// Номер уровня (с 1) по id урока.
    public func levelNumber(_ levelId: String) -> Int? { levels.firstIndex { $0.id == levelId }.map { $0 + 1 } }
    /// Слова, введённые на уровнях до levelIndex (не включая его).
    public func introducedBefore(_ levelIndex: Int) -> [VocabularyWord] {
        levels.prefix(levelIndex).flatMap(\.wordIds).compactMap(word)
    }
}

public struct VocabularyLevel: Equatable, Sendable {
    public var id: String
    public var title: String
    public var wordIds: [String]
    /// Уровень-повторение: новых слов нет.
    public var review: Bool
    public init(id: String, title: String, wordIds: [String], review: Bool = false) {
        self.id = id; self.title = title; self.wordIds = wordIds; self.review = review
    }
}

/// Статус слова в работе Акботы.
public enum ContentStatus: String, CaseIterable, Equatable, Hashable, Sendable {
    case draft = "DRAFT", pendingReview = "PENDING_REVIEW", validated = "VALIDATED", mediaPending = "MEDIA_PENDING", ready = "READY"
}

public struct VocabularyWord: Equatable, Hashable, Sendable {
    public struct Gesture: Equatable, Hashable, Sendable {
        public var signId: String?, explanation: String?, validated: Bool, validatedBy: String?
        public init(signId: String? = nil, explanation: String? = nil, validated: Bool = false, validatedBy: String? = nil) {
            self.signId = signId; self.explanation = explanation; self.validated = validated; self.validatedBy = validatedBy
        }
    }
    public struct Media: Equatable, Hashable, Sendable {
        public var video: String?, poster: String?, source: String?
        public init(video: String? = nil, poster: String? = nil, source: String? = nil) { self.video = video; self.poster = poster; self.source = source }
    }
    public struct Material: Equatable, Hashable, Sendable {
        public var type: String, title: String, ref: String?
        public init(type: String, title: String, ref: String?) { self.type = type; self.title = title; self.ref = ref }
    }

    public var id: String
    public var word: String
    public var translation: String?
    public var category: String
    public var meaning: String
    public var example: String?
    public var explanation: String?
    public var status: ContentStatus
    public var author: String?
    public var source: String?
    public var gesture: Gesture
    public var media: Media
    /// Класс модели распознавания (для справки; связь — через signs.csv).
    public var recognitionClassId: String?
    public var materials: [Material]

    public init(id: String, word: String, translation: String? = nil, category: String, meaning: String, example: String? = nil,
                explanation: String? = nil, status: ContentStatus = .draft, author: String? = nil, source: String? = nil,
                gesture: Gesture = Gesture(), media: Media = Media(), recognitionClassId: String? = nil, materials: [Material] = []) {
        self.id = id; self.word = word; self.translation = translation; self.category = category; self.meaning = meaning
        self.example = example; self.explanation = explanation; self.status = status; self.author = author; self.source = source
        self.gesture = gesture; self.media = media; self.recognitionClassId = recognitionClassId; self.materials = materials
    }

    /// Жест РЖЯ проверен носителем.
    public var gestureValidated: Bool { gesture.validated && gesture.validatedBy != nil }
    public var hasVideo: Bool { if let v = media.video, !v.trimmingCharacters(in: .whitespaces).isEmpty, v != "placeholder" { return true } else { return false } }
    /// id жеста для журнала и распознавателя: из signs.csv, а пока его нет — id слова.
    public var gestureId: String { gesture.signId ?? id }
}

/// Карточка изучения жеста.
public struct WordCard: Equatable, Hashable, Sendable {
    public var id: String, word: String, translation: String?, meaning: String, example: String?, explanation: String?
    public var status: ContentStatus, gestureValidated: Bool, hasVideo: Bool
    public var video: String?, gestureExplanation: String?
}

/// Слово уровня внутри урока.
public struct WordInfo: Equatable, Sendable {
    public var id: String, word: String, isNew: Bool
}

/// Уровень главы из слов внутри урока.
public struct VocabularyInfo: Equatable, Sendable {
    public var number: Int
    public var words: [WordInfo]
}
