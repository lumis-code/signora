import Foundation
import SignifyCore

// Порт data/progress/AttemptLog.kt, data/economy/EconomyRepository.kt и
// data/achievements/AchievementRepository.kt. Правила те же; хранилище — JournalStore.

/// Часы и часовой пояс (в тестах — фиксированные).
public struct AppClock: Sendable {
    public var now: @Sendable () -> Int64
    public var zone: @Sendable () -> TimeZone
    public init(now: @escaping @Sendable () -> Int64, zone: @escaping @Sendable () -> TimeZone) { self.now = now; self.zone = zone }
    public static let system = AppClock(now: { Int64(Date().timeIntervalSince1970 * 1000) }, zone: { TimeZone.current })
    public var today: LocalDate { LocalDate.of(ms: now(), zone: zone()) }
}

func newId() -> String { UUID().uuidString.lowercased() }

/// Журнал обучения: попытки и пройденные уроки. Всё, что показывает прогресс, считается отсюда.
public final class AttemptLog {
    private let store: JournalStore
    private let clock: AppClock
    private let lock = NSLock()

    public init(store: JournalStore, clock: AppClock = .system) { self.store = store; self.clock = clock }

    public func record(_ a: Attempt) {
        store.insertAttempt(AttemptRecord(id: newId(), timestampMs: a.timestampMs, language: a.language, lessonId: a.lessonId, exerciseType: a.exerciseType,
                                          signId: a.signId, correct: a.correct, score: a.score, attemptNumber: a.attemptNumber))
    }

    /// Записать прохождение. Возвращает реально начисленную награду (повтор урока даёт 0 XP).
    public func finishLesson(_ run: LessonRun) -> ReplayXp.Award {
        lock.lock(); defer { lock.unlock() }
        let past = store.runs()
        // То же прохождение уже записано (повторная отправка): второй раз не награждаем.
        if let same = past.first(where: { $0.lessonId == run.lessonId && $0.startedAtMs == run.startedAtMs }) {
            return ReplayXp.Award(xp: same.xp, kind: .first)
        }
        let award = ReplayXp.award(lessonId: run.lessonId, earnedXp: run.xp,
                                   past: past.map { ReplayXp.PastRun(lessonId: $0.lessonId, finishedAtMs: $0.finishedAtMs, xp: $0.xp) },
                                   legacyIds: run.legacyIds)
        store.insertRun(LessonRunRecord(id: newId(), lessonId: run.lessonId, language: run.language, startedAtMs: run.startedAtMs,
                                        finishedAtMs: run.finishedAtMs, xp: award.xp, correctFirstTry: run.correctFirstTry, graded: run.graded))
        return award
    }

    /// Сводка для экранов (как RoomAttemptLog.summary).
    public func summary(language: String, frozenDays: Set<LocalDate>) -> ProgressSummary {
        let mine = store.runs().filter { $0.language == language }
            .map { LessonRun(lessonId: $0.lessonId, language: $0.language, startedAtMs: $0.startedAtMs, finishedAtMs: $0.finishedAtMs,
                             xp: $0.xp, correctFirstTry: $0.correctFirstTry, graded: $0.graded) }
        let attempts = store.attempts().filter { $0.language == language && $0.signId != nil }
        var s = ProgressSummary()
        s.totalXp = mine.reduce(0) { $0 + $1.xp }
        s.completedLessonIds = Set(mine.map(\.lessonId))
        s.todayMinutes = ProgressMath.todayMinutes(mine, today: clock.today, zone: clock.zone())
        s.streakDays = ProgressMath.streakDays(runFinishTimes: mine.map(\.finishedAtMs), today: clock.today, zone: clock.zone(), frozenDays: frozenDays)
        s.weakSignIds = Self.weakSigns(attempts, limit: 20)
        s.practisedSignIds = Set(attempts.filter { $0.correct && ($0.exerciseType == LessonSession.practiceSelf || ($0.exerciseType == "practice" && $0.score == nil)) }.compactMap(\.signId))
        s.aiVerifiedSignIds = Self.aiVerified(attempts)
        return s
    }

    /// Жесты, которые засчитал распознаватель: попытка «practice» с оценкой модели.
    public func aiVerifiedSignIds(language: String) -> Set<String> { Self.aiVerified(store.attempts().filter { $0.language == language }) }

    static func aiVerified(_ attempts: [AttemptRecord]) -> Set<String> {
        Set(attempts.filter { $0.correct && $0.exerciseType == "practice" && $0.score != nil }.compactMap(\.signId))
    }

    /// Жесты с ошибками: больше ошибок выше, при равенстве — меньше попыток выше (как SQL в Room).
    static func weakSigns(_ attempts: [AttemptRecord], limit: Int) -> [String] {
        var stats = [String: (wrong: Int, total: Int)]()
        for a in attempts { guard let id = a.signId else { continue }; var s = stats[id] ?? (0, 0); s.total += 1; if !a.correct { s.wrong += 1 }; stats[id] = s }
        return stats.filter { $0.value.wrong > 0 }
            .sorted { a, b in a.value.wrong != b.value.wrong ? a.value.wrong > b.value.wrong : (a.value.total != b.value.total ? a.value.total < b.value.total : a.key < b.key) }
            .prefix(limit).map(\.key)
    }
}

/// Магазин, инвентарь и заморозки. Баланс всегда «заработано − потрачено», отдельным числом не хранится.
public final class EconomyRepository {
    public enum PurchaseResult: Equatable { case done(ShopItem), refused(PurchaseCheck) }

    private let store: JournalStore
    private let clock: AppClock
    private let lock = NSLock()

    public init(store: JournalStore, clock: AppClock = .system) { self.store = store; self.clock = clock }

    /// Заработано всего: XP за уроки + награды за достижения. Траты сюда не входят.
    public var earnedXp: Int { store.runs().reduce(0) { $0 + $1.xp } + store.achievements().reduce(0) { $0 + $1.xpReward } }
    public var spentXp: Int { store.spends().reduce(0) { $0 + $1.cost } }

    public func wallet() -> Wallet {
        let bought = store.spends().filter { $0.itemId == Shop.freezeId }.count
        return Wallet(earnedXp: earnedXp, spentXp: spentXp,
                      freezes: StreakFreezeRules.stock(purchased: bought, used: store.freezeUses().count),
                      owned: Set(store.inventory().map(\.itemId)),
                      equipped: Dictionary(uniqueKeysWithValues: store.equipped().compactMap { e in Slot(rawValue: e.slot).map { ($0, e.itemId) } }))
    }

    /// Дни, закрытые заморозкой (для подсчёта серии).
    public func frozenDays() -> Set<LocalDate> { Set(store.freezeUses().compactMap { LocalDate.parse($0.day) }) }
    /// Заморозки, о которых ученику ещё не сказали.
    public func unnoticedFreezes() -> [LocalDate] { store.freezeUses().filter { !$0.noticed }.compactMap { LocalDate.parse($0.day) } }

    /// Купить предмет. purchaseId создаётся, когда ученик открыл подтверждение: повтор с тем же id ничего не спишет.
    public func purchase(itemId: String, purchaseId: String) -> PurchaseResult {
        lock.lock(); defer { lock.unlock() }
        guard let item = Shop.item(itemId) else { return .refused(.unknownItem) }
        if store.spends().contains(where: { $0.purchaseId == purchaseId }) { return .done(item) }
        let w = Wallet(earnedXp: earnedXp, spentXp: spentXp,
                       freezes: StreakFreezeRules.stock(purchased: store.spends().filter { $0.itemId == Shop.freezeId }.count, used: store.freezeUses().count),
                       owned: store.inventory().contains { $0.itemId == itemId } ? [itemId] : [])
        let check = PurchaseRules.check(item, w)
        guard check == .ok else { return .refused(check) }
        let t = clock.now()
        store.insertSpend(XpSpendRecord(purchaseId: purchaseId, itemId: item.id, cost: item.price, atMs: t, day: ProgressMath.day(t, zone: clock.zone()).description))
        if item.slot != nil { store.insertInventory(InventoryRecord(itemId: item.id, purchaseId: purchaseId, acquiredAtMs: t)) }
        return .done(item)
    }

    /// Надеть купленный предмет (только из инвентаря).
    public func equip(_ item: ShopItem) {
        guard let slot = item.slot else { return }
        lock.lock(); defer { lock.unlock() }
        if store.inventory().contains(where: { $0.itemId == item.id }) { store.equip(EquippedRecord(slot: slot.rawValue, itemId: item.id)) }
    }

    public func unequip(_ slot: Slot) { lock.lock(); defer { lock.unlock() }; store.unequip(slot: slot.rawValue) }

    /// Проверить пропущенные дни и при необходимости потратить заморозки. Повторный вызов безопасен.
    @discardableResult
    public func settleStreak() -> [LocalDate] {
        lock.lock(); defer { lock.unlock() }
        let z = clock.zone()
        let today = clock.today
        let active = Set(store.runs().map { ProgressMath.day($0.finishedAtMs, zone: z) })
        let frozen = frozenDays()
        let bought = store.spends().filter { $0.itemId == Shop.freezeId }.compactMap { LocalDate.parse($0.day) }
        let plan = StreakFreezeRules.daysToFreeze(activeDays: active, frozenDays: frozen, purchaseDays: bought, today: today)
        for d in plan { store.insertFreezeUse(FreezeUseRecord(day: d.description, usedAtMs: clock.now(), noticed: false)) }
        return plan
    }

    public func markFreezesNoticed() { store.markFreezesNoticed() }
}

/// Достижение для экрана.
public struct AchievementView: Equatable {
    public var def: AchievementDef
    public var progress: Int
    public var target: Int
    /// nil = ещё не получено.
    public var unlockedAtMs: Int64?
    public var unlocked: Bool { unlockedAtMs != nil }
    public var started: Bool { !unlocked && progress > 0 }
}

public struct AchievementsState: Equatable {
    public var items: [AchievementView] = []
    /// XP, полученные за достижения.
    public var rewardXp = 0
    public var unlockedCount: Int { items.filter(\.unlocked).count }
}

/// Достижения поверх журнала. Своих счётчиков нет: прогресс считается из прохождений и заморозок.
public final class AchievementRepository {
    private struct CourseScope {
        var realLessonIds: Set<String>
        var verifiedLetters: [String: Set<String>]
        var alphabetTotal: Int
        var aliases: [String: String]
        var letterBySign: [String: String]
    }

    private static let alphabetChapter = "alphabet"
    private static let alphabetLetters = 33

    private let store: JournalStore
    private let content: ContentLibrary
    private let dailyGoalMinutes: () -> Int
    private let clock: AppClock
    private let lock = NSLock()
    private var scopeCache: CourseScope?

    public init(store: JournalStore, content: ContentLibrary, dailyGoalMinutes: @escaping () -> Int = { DailyGoal.regular.minutes }, clock: AppClock = .system) {
        self.store = store; self.content = content; self.dailyGoalMinutes = dailyGoalMinutes; self.clock = clock
    }

    private func scope() -> CourseScope {
        if let s = scopeCache { return s }
        let course = SignLanguages.byId(SignLanguages.rslId).flatMap { $0.available ? $0.courseId : nil }.flatMap { content.course(language: $0) }
        let files = content.realLessonIds()
        let alphabet = course?.modules.first { $0.id == Self.alphabetChapter }?.lessons ?? []
        let levels = alphabet.filter { !$0.letters.isEmpty }
        let signs = content.materialSignIds()
        let real = files.union(levels.map(\.id)).union(content.textLessonIds())
        var verified = [String: Set<String>]()
        for level in levels { verified[level.id] = Set(level.letters.filter { signs.contains($0.signId) }.map(\.char)) }
        for l in levels.flatMap(\.letters) where !l.legacyLessonId.isEmpty && !levels.contains(where: { $0.id == l.legacyLessonId }) {
            verified[l.legacyLessonId] = signs.contains(l.signId) ? [l.char] : []
        }
        var aliases = [String: String]()
        for level in levels { for id in level.letters.map(\.legacyLessonId) where !id.isEmpty && id != level.id { aliases[id] = level.id } }
        let total = alphabet.reduce(0) { $0 + $1.letters.count }
        var letterBySign = [String: String]()
        for l in levels.flatMap(\.letters) { letterBySign[l.signId] = l.char }
        let s = CourseScope(realLessonIds: real, verifiedLetters: verified, alphabetTotal: total > 0 ? total : Self.alphabetLetters, aliases: aliases, letterBySign: letterBySign)
        scopeCache = s
        return s
    }

    private func stats() -> AchievementStats {
        let s = scope()
        let runs = store.runs().map { RunRecord(lessonId: $0.lessonId, language: $0.language, startedAtMs: $0.startedAtMs, finishedAtMs: $0.finishedAtMs,
                                                xp: $0.xp, correctFirstTry: $0.correctFirstTry, graded: $0.graded) }
        let frozen = Set(store.freezeUses().compactMap { LocalDate.parse($0.day) })
        let ai = Set(AttemptLog.aiVerified(store.attempts().filter { $0.language == SignLanguages.rslId }).compactMap { s.letterBySign[$0] })
        return AchievementRules.stats(runs: runs, frozenDays: frozen, realLessonIds: s.realLessonIds, verifiedLetters: s.verifiedLetters,
                                      alphabetTotal: s.alphabetTotal, dailyGoalMinutes: dailyGoalMinutes(), zone: clock.zone(),
                                      aliases: s.aliases, aiVerifiedLetters: ai)
    }

    /// Состояние для экрана.
    /// Под тем же замком, что evaluate(): кэш курса (scope) не заполняется из двух потоков сразу.
    public func state() -> AchievementsState {
        lock.lock(); defer { lock.unlock() }
        let st = stats()
        let records = store.achievements()
        let byId = Dictionary(records.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        return AchievementsState(items: AchievementCatalog.all.map { def in
            let target = AchievementRules.target(def, st)
            let got = byId[def.id]
            return AchievementView(def: def, progress: got != nil ? target : AchievementRules.progress(def, st), target: target, unlockedAtMs: got?.unlockedAtMs)
        }, rewardXp: records.reduce(0) { $0 + $1.xpReward })
    }

    /// Полученные, но ещё не показанные (по порядку получения).
    public func unnoticed() -> [AchievementDef] {
        store.achievements().filter { !$0.noticed }.sorted { ($0.unlockedAtMs, $0.id) < ($1.unlockedAtMs, $1.id) }.compactMap { AchievementCatalog.byId($0.id) }
    }

    /// Проверить условия и открыть достигнутое. Повторный вызов ничего не добавит.
    @discardableResult
    public func evaluate() -> [AchievementDef] {
        lock.lock(); defer { lock.unlock() }
        let st = stats()
        let unlocked = Set(store.achievements().map(\.id))
        let t = clock.now()
        return AchievementRules.newlyUnlocked(st, unlocked: unlocked).filter { def in
            store.insertAchievement(AchievementRecord(id: def.id, unlockedAtMs: t, xpReward: def.reward, noticed: false))
        }
    }

    public func markNoticed(_ ids: [String]) { if !ids.isEmpty { store.markAchievementsNoticed(ids) } }
}
