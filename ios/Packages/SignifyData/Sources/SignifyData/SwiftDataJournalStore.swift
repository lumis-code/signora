// Хранилище журналов на SwiftData (iOS 17+), как в утверждённом плане.
// ВНИМАНИЕ: собирается только на Apple; в облаке Claude (Linux) не компилировалось и не проверялось.
// Проверка: GitHub Actions (macOS) и тесты SignifyDataTests на симуляторе.
// ВЫКЛЮЧЕНО (2026-12-04): приложение поддерживает iOS 16.2, а SwiftData.framework есть только с iOS 17.
// Если этот файл собирается, приложение жёстко подключает SwiftData и падает при запуске на iOS 16
// (так и случилось на iPhone Ассема). Хранилище сейчас — JSON-файл (FileJournalStore).
// Включить снова: флаг SIGNIFY_SWIFTDATA и либо минимум iOS 17, либо слабое подключение (-weak_framework SwiftData).
#if canImport(SwiftData) && SIGNIFY_SWIFTDATA
import Foundation
import SwiftData

@available(iOS 17, macOS 14, *)
@Model final class SDAttempt {
    @Attribute(.unique) var id: String
    var timestampMs: Int64; var language: String; var lessonId: String; var exerciseType: String
    var signId: String?; var correct: Bool; var score: Float?; var attemptNumber: Int; var syncedAtMs: Int64?
    init(_ r: AttemptRecord) {
        id = r.id; timestampMs = r.timestampMs; language = r.language; lessonId = r.lessonId; exerciseType = r.exerciseType
        signId = r.signId; correct = r.correct; score = r.score; attemptNumber = r.attemptNumber; syncedAtMs = r.syncedAtMs
    }
    var record: AttemptRecord { .init(id: id, timestampMs: timestampMs, language: language, lessonId: lessonId, exerciseType: exerciseType, signId: signId, correct: correct, score: score, attemptNumber: attemptNumber, syncedAtMs: syncedAtMs) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDLessonRun {
    @Attribute(.unique) var id: String
    /// lessonId + "|" + startedAtMs: одно прохождение не пишется дважды.
    @Attribute(.unique) var runKey: String
    var lessonId: String; var language: String; var startedAtMs: Int64; var finishedAtMs: Int64
    var xp: Int; var correctFirstTry: Int; var graded: Int; var syncedAtMs: Int64?
    init(_ r: LessonRunRecord) {
        id = r.id; runKey = "\(r.lessonId)|\(r.startedAtMs)"; lessonId = r.lessonId; language = r.language; startedAtMs = r.startedAtMs
        finishedAtMs = r.finishedAtMs; xp = r.xp; correctFirstTry = r.correctFirstTry; graded = r.graded; syncedAtMs = r.syncedAtMs
    }
    var record: LessonRunRecord { .init(id: id, lessonId: lessonId, language: language, startedAtMs: startedAtMs, finishedAtMs: finishedAtMs, xp: xp, correctFirstTry: correctFirstTry, graded: graded, syncedAtMs: syncedAtMs) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDXpSpend {
    @Attribute(.unique) var purchaseId: String
    var itemId: String; var cost: Int; var atMs: Int64; var day: String; var syncedAtMs: Int64?
    init(_ r: XpSpendRecord) { purchaseId = r.purchaseId; itemId = r.itemId; cost = r.cost; atMs = r.atMs; day = r.day; syncedAtMs = r.syncedAtMs }
    var record: XpSpendRecord { .init(purchaseId: purchaseId, itemId: itemId, cost: cost, atMs: atMs, day: day, syncedAtMs: syncedAtMs) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDInventory {
    @Attribute(.unique) var itemId: String
    var purchaseId: String; var acquiredAtMs: Int64
    init(_ r: InventoryRecord) { itemId = r.itemId; purchaseId = r.purchaseId; acquiredAtMs = r.acquiredAtMs }
    var record: InventoryRecord { .init(itemId: itemId, purchaseId: purchaseId, acquiredAtMs: acquiredAtMs) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDEquipped {
    @Attribute(.unique) var slot: String
    var itemId: String
    init(_ r: EquippedRecord) { slot = r.slot; itemId = r.itemId }
    var record: EquippedRecord { .init(slot: slot, itemId: itemId) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDFreezeUse {
    @Attribute(.unique) var day: String
    var usedAtMs: Int64; var noticed: Bool
    init(_ r: FreezeUseRecord) { day = r.day; usedAtMs = r.usedAtMs; noticed = r.noticed }
    var record: FreezeUseRecord { .init(day: day, usedAtMs: usedAtMs, noticed: noticed) }
}

@available(iOS 17, macOS 14, *)
@Model final class SDAchievement {
    @Attribute(.unique) var id: String
    var unlockedAtMs: Int64; var xpReward: Int; var noticed: Bool
    init(_ r: AchievementRecord) { id = r.id; unlockedAtMs = r.unlockedAtMs; xpReward = r.xpReward; noticed = r.noticed }
    var record: AchievementRecord { .init(id: id, unlockedAtMs: unlockedAtMs, xpReward: xpReward, noticed: noticed) }
}

/// Журналы в SwiftData. Уникальность проверяется перед вставкой (как IGNORE в Room), сохранение — сразу.
@available(iOS 17, macOS 14, *)
public final class SwiftDataJournalStore: JournalStore {
    private let context: ModelContext

    public static let schema = Schema([SDAttempt.self, SDLessonRun.self, SDXpSpend.self, SDInventory.self, SDEquipped.self, SDFreezeUse.self, SDAchievement.self])

    /// inMemory: true — для тестов. url — свой файл базы (тест «после перезапуска»); nil — стандартное место.
    public init(inMemory: Bool = false, url: URL? = nil) throws {
        let config = url.map { ModelConfiguration("Signify", schema: Self.schema, url: $0) }
            ?? ModelConfiguration("Signify", schema: Self.schema, isStoredInMemoryOnly: inMemory)
        let container = try ModelContainer(for: Self.schema, configurations: [config])
        context = ModelContext(container)
        context.autosaveEnabled = false
    }

    private func all<T: PersistentModel>(_ type: T.Type) -> [T] { (try? context.fetch(FetchDescriptor<T>())) ?? [] }
    private func save() { do { try context.save() } catch { assertionFailure("SwiftData: \(error)") } }

    public func attempts() -> [AttemptRecord] { all(SDAttempt.self).map(\.record).sorted { $0.timestampMs < $1.timestampMs } }
    public func insertAttempt(_ a: AttemptRecord) { context.insert(SDAttempt(a)); save() }

    public func runs() -> [LessonRunRecord] { all(SDLessonRun.self).map(\.record).sorted { $0.finishedAtMs < $1.finishedAtMs } }
    public func insertRun(_ r: LessonRunRecord) -> Bool {
        let key = "\(r.lessonId)|\(r.startedAtMs)"
        if all(SDLessonRun.self).contains(where: { $0.runKey == key }) { return false }
        context.insert(SDLessonRun(r)); save(); return true
    }

    public func spends() -> [XpSpendRecord] { all(SDXpSpend.self).map(\.record).sorted { $0.atMs < $1.atMs } }
    public func insertSpend(_ s: XpSpendRecord) -> Bool {
        if all(SDXpSpend.self).contains(where: { $0.purchaseId == s.purchaseId }) { return false }
        context.insert(SDXpSpend(s)); save(); return true
    }

    public func inventory() -> [InventoryRecord] { all(SDInventory.self).map(\.record) }
    public func insertInventory(_ i: InventoryRecord) -> Bool {
        if all(SDInventory.self).contains(where: { $0.itemId == i.itemId }) { return false }
        context.insert(SDInventory(i)); save(); return true
    }

    public func equipped() -> [EquippedRecord] { all(SDEquipped.self).map(\.record) }
    public func equip(_ e: EquippedRecord) {
        all(SDEquipped.self).filter { $0.slot == e.slot }.forEach(context.delete)
        context.insert(SDEquipped(e)); save()
    }
    public func unequip(slot: String) { all(SDEquipped.self).filter { $0.slot == slot }.forEach(context.delete); save() }

    public func freezeUses() -> [FreezeUseRecord] { all(SDFreezeUse.self).map(\.record).sorted { $0.day < $1.day } }
    public func insertFreezeUse(_ f: FreezeUseRecord) -> Bool {
        if all(SDFreezeUse.self).contains(where: { $0.day == f.day }) { return false }
        context.insert(SDFreezeUse(f)); save(); return true
    }
    public func markFreezesNoticed() { all(SDFreezeUse.self).forEach { $0.noticed = true }; save() }

    public func achievements() -> [AchievementRecord] { all(SDAchievement.self).map(\.record) }
    public func insertAchievement(_ a: AchievementRecord) -> Bool {
        if all(SDAchievement.self).contains(where: { $0.id == a.id }) { return false }
        context.insert(SDAchievement(a)); save(); return true
    }
    public func markAchievementsNoticed(_ ids: [String]) {
        let set = Set(ids)
        all(SDAchievement.self).filter { set.contains($0.id) }.forEach { $0.noticed = true }
        save()
    }
}
#endif
