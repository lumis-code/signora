// Порт domain/profile/UserProfile.kt. JSON совпадает с Android (kotlinx-serialization):
// перечисления пишутся по имени («REGULAR»), пустые поля можно не писать.

/// Зачем человек учит язык. Влияет на приоритет модулей в плане.
public enum LearningGoal: String, Codable, CaseIterable, Hashable, Sendable {
    case communication = "COMMUNICATION", education = "EDUCATION", work = "WORK", personal = "PERSONAL"
}

/// Уровень по ощущениям ученика.
public enum SelfLevel: String, Codable, CaseIterable, Sendable {
    case new = "NEW", fewSigns = "FEW_SIGNS", basics = "BASICS", conversant = "CONVERSANT"
}

/// Дневная цель в минутах.
public enum DailyGoal: String, Codable, CaseIterable, Sendable {
    case light = "LIGHT", regular = "REGULAR", intense = "INTENSE"
    public var minutes: Int { switch self { case .light: 5; case .regular: 10; case .intense: 20 } }
}

/// Итог теста уровня.
public struct PlacementResult: Codable, Equatable, Sendable {
    public var startModuleId: String
    public var startLessonId: String?
    public var correct: Int
    public var total: Int
    public var takenAtMs: Int64
    public init(startModuleId: String, startLessonId: String? = nil, correct: Int, total: Int, takenAtMs: Int64) {
        self.startModuleId = startModuleId; self.startLessonId = startLessonId; self.correct = correct; self.total = total; self.takenAtMs = takenAtMs
    }
}

/// Время напоминания (по местному времени).
public struct ReminderTime: Codable, Equatable, Sendable {
    public var hour: Int
    public var minute: Int
    public init(hour: Int, minute: Int) { self.hour = hour; self.minute = minute }
}

/// Профиль ученика. Собирается в онбординге, хранится на телефоне. Пустые поля = шаг пропущен.
public struct UserProfile: Codable, Equatable, Sendable {
    /// Изучаемый ЖЕСТОВЫЙ язык ("rsl", "asl", "bsl"). Имя поля как на Android.
    public var languageCode: String = "rsl"
    public var goal: LearningGoal?
    public var selfLevel: SelfLevel?
    public var dailyGoal: DailyGoal = .regular
    public var reminder: ReminderTime?
    public var placement: PlacementResult?
    public var onboardingCompleted: Bool = false

    public init(languageCode: String = "rsl", goal: LearningGoal? = nil, selfLevel: SelfLevel? = nil, dailyGoal: DailyGoal = .regular,
                reminder: ReminderTime? = nil, placement: PlacementResult? = nil, onboardingCompleted: Bool = false) {
        self.languageCode = languageCode; self.goal = goal; self.selfLevel = selfLevel; self.dailyGoal = dailyGoal
        self.reminder = reminder; self.placement = placement; self.onboardingCompleted = onboardingCompleted
    }

    // Поля могут отсутствовать (как ignoreUnknownKeys + значения по умолчанию в Kotlin).
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        languageCode = try c.decodeIfPresent(String.self, forKey: .languageCode) ?? "rsl"
        goal = try? c.decodeIfPresent(LearningGoal.self, forKey: .goal)
        selfLevel = try? c.decodeIfPresent(SelfLevel.self, forKey: .selfLevel)
        dailyGoal = (try? c.decodeIfPresent(DailyGoal.self, forKey: .dailyGoal)) ?? .regular
        reminder = try? c.decodeIfPresent(ReminderTime.self, forKey: .reminder)
        placement = try? c.decodeIfPresent(PlacementResult.self, forKey: .placement)
        onboardingCompleted = try c.decodeIfPresent(Bool.self, forKey: .onboardingCompleted) ?? false
    }

    public var signLanguageId: String { languageCode }
}
