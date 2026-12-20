import Foundation

/// Хранилище журналов. Правила уникальности те же, что в Room:
/// повторная вставка с тем же ключом игнорируется (и возвращает false).
/// Реализации: InMemoryJournalStore (тесты), FileJournalStore (JSON-файл), SwiftDataJournalStore (Apple).
public protocol JournalStore: AnyObject {
    func attempts() -> [AttemptRecord]
    func insertAttempt(_ a: AttemptRecord)

    func runs() -> [LessonRunRecord]
    /// Ключ — (lessonId, startedAtMs).
    @discardableResult func insertRun(_ r: LessonRunRecord) -> Bool

    func spends() -> [XpSpendRecord]
    /// Ключ — purchaseId.
    @discardableResult func insertSpend(_ s: XpSpendRecord) -> Bool

    func inventory() -> [InventoryRecord]
    /// Ключ — itemId.
    @discardableResult func insertInventory(_ i: InventoryRecord) -> Bool

    func equipped() -> [EquippedRecord]
    /// Заменяет предмет в слоте.
    func equip(_ e: EquippedRecord)
    func unequip(slot: String)

    func freezeUses() -> [FreezeUseRecord]
    /// Ключ — day.
    @discardableResult func insertFreezeUse(_ f: FreezeUseRecord) -> Bool
    func markFreezesNoticed()

    func achievements() -> [AchievementRecord]
    /// Ключ — id.
    @discardableResult func insertAchievement(_ a: AchievementRecord) -> Bool
    func markAchievementsNoticed(_ ids: [String])
}

/// Всё содержимое журналов одним значением (для памяти и для JSON-файла).
public struct Journal: Codable, Equatable, Sendable {
    /// Версия формата файла. Повышаем при изменении полей.
    public var formatVersion = 1
    public var attempts: [AttemptRecord] = []
    public var runs: [LessonRunRecord] = []
    public var spends: [XpSpendRecord] = []
    public var inventory: [InventoryRecord] = []
    public var equipped: [EquippedRecord] = []
    public var freezeUses: [FreezeUseRecord] = []
    public var achievements: [AchievementRecord] = []
    public init() {}

    private enum CodingKeys: String, CodingKey {
        case formatVersion, attempts, runs, spends, inventory, equipped, freezeUses, achievements
    }

    /// Поля, которых нет в старом файле (добавлены позже), читаются пустыми: файл не считается битым.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        formatVersion = try c.decodeIfPresent(Int.self, forKey: .formatVersion) ?? 1
        attempts = try c.decodeIfPresent([AttemptRecord].self, forKey: .attempts) ?? []
        runs = try c.decodeIfPresent([LessonRunRecord].self, forKey: .runs) ?? []
        spends = try c.decodeIfPresent([XpSpendRecord].self, forKey: .spends) ?? []
        inventory = try c.decodeIfPresent([InventoryRecord].self, forKey: .inventory) ?? []
        equipped = try c.decodeIfPresent([EquippedRecord].self, forKey: .equipped) ?? []
        freezeUses = try c.decodeIfPresent([FreezeUseRecord].self, forKey: .freezeUses) ?? []
        achievements = try c.decodeIfPresent([AchievementRecord].self, forKey: .achievements) ?? []
    }
}

/// Журналы в памяти. Основа для FileJournalStore; в тестах — сама по себе.
public class InMemoryJournalStore: JournalStore {
    public private(set) var journal: Journal
    private let lock = NSLock()

    public init(journal: Journal = Journal()) { self.journal = journal }

    /// Вызывается после каждого изменения, под замком (FileJournalStore сохраняет файл).
    func didChange() {}

    private func mutate<T>(_ body: (inout Journal) -> T) -> T {
        lock.lock(); defer { lock.unlock() }
        let result = body(&journal)
        didChange()
        return result
    }
    private func read<T>(_ body: (Journal) -> T) -> T { lock.lock(); defer { lock.unlock() }; return body(journal) }

    public func attempts() -> [AttemptRecord] { read(\.attempts) }
    public func insertAttempt(_ a: AttemptRecord) { mutate { $0.attempts.append(a) } }

    public func runs() -> [LessonRunRecord] { read(\.runs) }
    public func insertRun(_ r: LessonRunRecord) -> Bool {
        mutate { j in
            if j.runs.contains(where: { $0.lessonId == r.lessonId && $0.startedAtMs == r.startedAtMs }) { return false }
            j.runs.append(r); return true
        }
    }

    public func spends() -> [XpSpendRecord] { read(\.spends) }
    public func insertSpend(_ s: XpSpendRecord) -> Bool {
        mutate { j in
            if j.spends.contains(where: { $0.purchaseId == s.purchaseId }) { return false }
            j.spends.append(s); return true
        }
    }

    public func inventory() -> [InventoryRecord] { read(\.inventory) }
    public func insertInventory(_ i: InventoryRecord) -> Bool {
        mutate { j in
            if j.inventory.contains(where: { $0.itemId == i.itemId }) { return false }
            j.inventory.append(i); return true
        }
    }

    public func equipped() -> [EquippedRecord] { read(\.equipped) }
    public func equip(_ e: EquippedRecord) { mutate { j in j.equipped.removeAll { $0.slot == e.slot }; j.equipped.append(e) } }
    public func unequip(slot: String) { mutate { j in j.equipped.removeAll { $0.slot == slot } } }

    public func freezeUses() -> [FreezeUseRecord] { read { $0.freezeUses.sorted { $0.day < $1.day } } }
    public func insertFreezeUse(_ f: FreezeUseRecord) -> Bool {
        mutate { j in
            if j.freezeUses.contains(where: { $0.day == f.day }) { return false }
            j.freezeUses.append(f); return true
        }
    }
    public func markFreezesNoticed() { mutate { j in for i in j.freezeUses.indices { j.freezeUses[i].noticed = true } } }

    public func achievements() -> [AchievementRecord] { read(\.achievements) }
    public func insertAchievement(_ a: AchievementRecord) -> Bool {
        mutate { j in
            if j.achievements.contains(where: { $0.id == a.id }) { return false }
            j.achievements.append(a); return true
        }
    }
    public func markAchievementsNoticed(_ ids: [String]) {
        let set = Set(ids)
        mutate { j in for i in j.achievements.indices where set.contains(j.achievements[i].id) { j.achievements[i].noticed = true } }
    }
}

/// Журналы в JSON-файле (Application Support). Каждое изменение пишется сразу и атомарно:
/// если приложение закроют посреди записи, останется прежний целый файл.
public final class FileJournalStore: InMemoryJournalStore {
    public let url: URL

    /// Открыть файл (нет файла — пустой журнал). Битый файл не затираем: откладываем копию рядом.
    public init(url: URL) {
        self.url = url
        var j = Journal()
        if let data = try? Data(contentsOf: url) {
            if let decoded = try? JSONDecoder().decode(Journal.self, from: data) {
                j = decoded
            } else {
                try? FileManager.default.moveItem(at: url, to: url.appendingPathExtension("broken-\(Int(Date().timeIntervalSince1970))"))
            }
        }
        super.init(journal: j)
    }

    override func didChange() {
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            let data = try JSONEncoder().encode(journal)
            try data.write(to: url, options: .atomic)
        } catch {
            assertionFailure("Не удалось сохранить журнал: \(error)")
        }
    }

    /// Стандартное место: Application Support/Signify/journal.json.
    public static func defaultURL() -> URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("Signify/journal.json")
    }
}
