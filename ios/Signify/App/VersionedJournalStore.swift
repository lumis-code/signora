import Foundation
import SignifyData

/// Обёртка над журналом: считает записи. По номеру версии AppEnvironment понимает, что данные экранов
/// (XP, серия, баланс, достижения) пора пересчитать, даже если экран забыл вызвать `changed()`.
final class VersionedJournalStore: JournalStore {
    private let base: JournalStore
    private let lock = NSLock()
    private var counter = 0

    init(_ base: JournalStore) { self.base = base }

    /// Растёт после каждой записи в журнал.
    var version: Int { lock.lock(); defer { lock.unlock() }; return counter }

    private func wrote<T>(_ result: T) -> T {
        lock.lock(); counter &+= 1; lock.unlock()
        return result
    }

    func attempts() -> [AttemptRecord] { base.attempts() }
    func insertAttempt(_ a: AttemptRecord) { wrote(base.insertAttempt(a)) }

    func runs() -> [LessonRunRecord] { base.runs() }
    @discardableResult func insertRun(_ r: LessonRunRecord) -> Bool { wrote(base.insertRun(r)) }

    func spends() -> [XpSpendRecord] { base.spends() }
    @discardableResult func insertSpend(_ s: XpSpendRecord) -> Bool { wrote(base.insertSpend(s)) }

    func inventory() -> [InventoryRecord] { base.inventory() }
    @discardableResult func insertInventory(_ i: InventoryRecord) -> Bool { wrote(base.insertInventory(i)) }

    func equipped() -> [EquippedRecord] { base.equipped() }
    func equip(_ e: EquippedRecord) { wrote(base.equip(e)) }
    func unequip(slot: String) { wrote(base.unequip(slot: slot)) }

    func freezeUses() -> [FreezeUseRecord] { base.freezeUses() }
    @discardableResult func insertFreezeUse(_ f: FreezeUseRecord) -> Bool { wrote(base.insertFreezeUse(f)) }
    func markFreezesNoticed() { wrote(base.markFreezesNoticed()) }

    func achievements() -> [AchievementRecord] { base.achievements() }
    @discardableResult func insertAchievement(_ a: AchievementRecord) -> Bool { wrote(base.insertAchievement(a)) }
    func markAchievementsNoticed(_ ids: [String]) { wrote(base.markAchievementsNoticed(ids)) }

    /// Запись на диск идёт в фоне у FileJournalStore: ждать её нужно у него, а не у обёртки.
    func flush() { base.flush() }
}
