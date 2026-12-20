// Порт domain/progress/Progress.kt: события, из которых считается весь прогресс.

/// Одна попытка ответа.
public struct Attempt: Equatable, Sendable {
    public var timestampMs: Int64
    public var language: String
    public var lessonId: String
    public var exerciseType: String
    /// Основной жест задания (nil, если задание не про один жест).
    public var signId: String?
    public var correct: Bool
    /// Оценка 0..1, если её дал распознаватель или самооценка.
    public var score: Float?
    /// 1 = с первого раза, 2 = после ошибки и т.д.
    public var attemptNumber: Int

    public init(timestampMs: Int64, language: String, lessonId: String, exerciseType: String, signId: String?, correct: Bool, score: Float?, attemptNumber: Int) {
        self.timestampMs = timestampMs; self.language = language; self.lessonId = lessonId; self.exerciseType = exerciseType
        self.signId = signId; self.correct = correct; self.score = score; self.attemptNumber = attemptNumber
    }
}

/// Итог одного прохождения урока.
public struct LessonRun: Equatable, Sendable {
    public var lessonId: String
    public var language: String
    public var startedAtMs: Int64
    public var finishedAtMs: Int64
    public var xp: Int
    public var correctFirstTry: Int
    public var graded: Int
    /// Старые уроки отдельных букв этого уровня (не сохраняется): чтобы не дать XP второй раз.
    public var legacyIds: Set<String>

    public init(lessonId: String, language: String, startedAtMs: Int64, finishedAtMs: Int64, xp: Int, correctFirstTry: Int, graded: Int, legacyIds: Set<String> = []) {
        self.lessonId = lessonId; self.language = language; self.startedAtMs = startedAtMs; self.finishedAtMs = finishedAtMs
        self.xp = xp; self.correctFirstTry = correctFirstTry; self.graded = graded; self.legacyIds = legacyIds
    }
}

/// Сводка прогресса для экранов.
public struct ProgressSummary: Equatable, Sendable {
    public var totalXp: Int = 0
    public var completedLessonIds: Set<String> = []
    public var todayMinutes: Int = 0
    public var streakDays: Int = 0
    /// Жесты, в которых ученик чаще ошибается.
    public var weakSignIds: [String] = []
    /// Жесты, которые ученик тренировал перед камерой без ИИ-проверки.
    public var practisedSignIds: Set<String> = []
    /// Жесты, которые засчитал распознаватель (ИИ).
    public var aiVerifiedSignIds: Set<String> = []
    public init() {}
}
