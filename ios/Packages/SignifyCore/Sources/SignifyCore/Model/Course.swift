// Порт domain/model/Course.kt. Программа: курс → главы (modules) → уровни (lessons).

public struct Course: Equatable, Sendable {
    public var id: String
    public var language: String
    public var title: String
    public var modules: [CourseModule]
    /// MOCK DATA: структура курса демонстрационная, её утвердит Акбота.
    public var mock: Bool
    /// Демо-уроки вне курса (только в Настройках).
    public var demoLessonIds: [String]

    public init(id: String, language: String, title: String, modules: [CourseModule], mock: Bool, demoLessonIds: [String] = []) {
        self.id = id; self.language = language; self.title = title; self.modules = modules; self.mock = mock; self.demoLessonIds = demoLessonIds
    }
}

public struct CourseModule: Equatable, Sendable {
    public var id: String
    public var title: String
    public var description: String
    /// «После модуля ты сможешь…».
    public var outcomes: [String]
    /// Для каких целей ученика модуль в приоритете.
    public var goals: Set<LearningGoal>
    public var lessons: [LessonRef]
    /// Заглушка: уроков ещё нет, показываем «скоро».
    public var stub: Bool

    public init(id: String, title: String, description: String, outcomes: [String], goals: Set<LearningGoal>, lessons: [LessonRef], stub: Bool) {
        self.id = id; self.title = title; self.description = description; self.outcomes = outcomes; self.goals = goals; self.lessons = lessons; self.stub = stub
    }
}

/// Уровень главы. Файла урока может ещё не быть: тогда уровень «В разработке».
public struct LessonRef: Equatable, Sendable {
    public var id: String
    public var title: String
    public var goal: String?
    /// Буквы, которые этот уровень учит (для глав с дактилем), в порядке курса.
    public var letters: [LetterRef]

    public init(id: String, title: String, goal: String? = nil, letters: [LetterRef] = []) {
        self.id = id; self.title = title; self.goal = goal; self.letters = letters
    }

    /// Буквы уровня, жест которых есть в настоящем (не демо) файле урока.
    public func readyLetters(_ realLessonSignIds: Set<String>) -> [LetterRef] {
        letters.filter { realLessonSignIds.contains($0.signId) }
    }
}

/// Буква дактиля. [legacyLessonId] — id старого урока одной буквы (для совместимости прогресса).
public struct LetterRef: Equatable, Hashable, Sendable {
    public var char: String
    public var signId: String
    public var legacyLessonId: String

    public init(char: String, signId: String, legacyLessonId: String = "") {
        self.char = char; self.signId = signId; self.legacyLessonId = legacyLessonId
    }
}

/// Урок, готовый к прохождению.
public struct Lesson: Equatable, Sendable {
    public var id: String
    public var title: String
    public var language: String
    public var exercises: [Exercise]
    /// MOCK DATA: жесты демонстрационные, не эталон.
    public var mock: Bool
    /// Этап каждого задания (тот же размер, что exercises) — у уроков уровней. Пусто у обычных.
    public var stages: [LessonStage]
    /// Уровень из букв: номер и буквы.
    public var level: LevelInfo?
    /// Уровень главы из слов: номер и слова.
    public var vocabulary: VocabularyInfo?

    public init(id: String, title: String, language: String, exercises: [Exercise], mock: Bool,
                stages: [LessonStage] = [], level: LevelInfo? = nil, vocabulary: VocabularyInfo? = nil) {
        self.id = id; self.title = title; self.language = language; self.exercises = exercises; self.mock = mock
        self.stages = stages; self.level = level; self.vocabulary = vocabulary
    }

    public func stageAt(_ index: Int) -> LessonStage? { stages.at(index) }
}
