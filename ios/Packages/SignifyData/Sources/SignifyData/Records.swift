import Foundation

// Записи журналов. Те же таблицы и поля, что в Room на Android (SignoraDatabase, версия 3),
// плюс поля для будущей синхронизации: у каждой записи свой id (UUID) и отметка syncedAtMs.
// Записи журналов только добавляются, поэтому два телефона потом сливаются простым объединением.

/// Попытка ответа (таблица attempts).
public struct AttemptRecord: Codable, Equatable, Sendable {
    public var id: String
    public var timestampMs: Int64
    public var language: String
    public var lessonId: String
    public var exerciseType: String
    public var signId: String?
    public var correct: Bool
    public var score: Float?
    public var attemptNumber: Int
    public var syncedAtMs: Int64?
}

/// Законченное прохождение урока (lesson_runs). (lessonId, startedAtMs) уникальны: одно прохождение не пишется дважды.
public struct LessonRunRecord: Codable, Equatable, Sendable {
    public var id: String
    public var lessonId: String
    public var language: String
    public var startedAtMs: Int64
    public var finishedAtMs: Int64
    public var xp: Int
    public var correctFirstTry: Int
    public var graded: Int
    public var syncedAtMs: Int64?
}

/// Покупка в магазине (xp_spends). purchaseId создаётся до покупки: повторная отправка не спишет XP дважды.
public struct XpSpendRecord: Codable, Equatable, Sendable {
    public var purchaseId: String
    public var itemId: String
    public var cost: Int
    public var atMs: Int64
    /// Календарный день покупки в поясе телефона (yyyy-MM-dd).
    public var day: String
    public var syncedAtMs: Int64?
}

/// Купленный предмет (inventory).
public struct InventoryRecord: Codable, Equatable, Sendable {
    public var itemId: String
    public var purchaseId: String
    public var acquiredAtMs: Int64
}

/// Надетый предмет: один на слот (equipped).
public struct EquippedRecord: Codable, Equatable, Sendable {
    public var slot: String
    public var itemId: String
}

/// День, закрытый заморозкой (freeze_uses). Одну дату нельзя заморозить дважды.
public struct FreezeUseRecord: Codable, Equatable, Sendable {
    public var day: String
    public var usedAtMs: Int64
    public var noticed: Bool
}

/// Полученное достижение (achievements). id — из AchievementCatalog: одно достижение не даётся дважды.
public struct AchievementRecord: Codable, Equatable, Sendable {
    public var id: String
    public var unlockedAtMs: Int64
    public var xpReward: Int
    public var noticed: Bool
}
