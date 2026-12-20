import Foundation
import XCTest
import SignifyCore
@testable import SignifyData

final class SignifyDataTests: XCTestCase {
    private var tmp: URL!
    override func setUpWithError() throws {
        tmp = FileManager.default.temporaryDirectory.appendingPathComponent("signify-tests-\(UUID().uuidString)")
    }
    /// Все файловые хранилища теста: в tearDown дожидаемся их фоновой записи, потом удаляем папку.
    private var stores: [FileJournalStore] = []
    override func tearDownWithError() throws {
        stores.forEach { $0.flush() }
        stores = []
        try? FileManager.default.removeItem(at: tmp)
    }
    private func fileStore(_ url: URL) -> FileJournalStore {
        let store = FileJournalStore(url: url)
        stores.append(store)
        return store
    }

    /// 2026-12-03 10:00 по Уральску (UTC+5).
    private let t0: Int64 = 1_796_274_000_000
    private let day: Int64 = 86_400_000
    private func clock(_ ms: Int64) -> AppClock { AppClock(now: { ms }, zone: { TimeZone(identifier: "Asia/Oral")! }) }

    private func run(_ id: String, at ms: Int64, xp: Int, legacy: Set<String> = []) -> LessonRun {
        LessonRun(lessonId: id, language: "rsl", startedAtMs: ms - 120_000, finishedAtMs: ms, xp: xp, correctFirstTry: 4, graded: 4, legacyIds: legacy)
    }

    private var content: ContentLibrary {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        return ContentLibrary(source: DirectoryContentSource(roots: ["lessons": root.appendingPathComponent("content/lessons"),
                                                                    "vocabulary": root.appendingPathComponent("content/vocabulary"),
                                                                    "mock": root.appendingPathComponent("app/src/main/assets/mock")]))
    }

    func testProgressSurvivesRestart() throws {
        let url = tmp.appendingPathComponent("journal.json")
        do {
            let store = fileStore(url)
            let log = AttemptLog(store: store, clock: clock(t0))
            log.record(Attempt(timestampMs: t0, language: "rsl", lessonId: "alphabet-01", exerciseType: "recognize", signId: "letter_a", correct: false, score: nil, attemptNumber: 1))
            XCTAssertEqual(log.finishLesson(run("alphabet-01", at: t0, xp: 160)), ReplayXp.Award(xp: 160, kind: .first))
            let eco = EconomyRepository(store: store, clock: clock(t0))
            XCTAssertEqual(eco.purchase(itemId: "frame_coral", purchaseId: "p1"), .done(Shop.item("frame_coral")!))
            eco.equip(Shop.item("frame_coral")!)
            AchievementRepository(store: store, content: content, clock: clock(t0)).evaluate()
            // Файл пишется в фоне: перед «перезапуском» дожидаемся записи.
            store.flush()
        }
        // «Перезапуск»: новый объект читает тот же файл.
        let store = fileStore(url)
        let log = AttemptLog(store: store, clock: clock(t0))
        let summary = log.summary(language: "rsl", frozenDays: [])
        XCTAssertEqual(summary.totalXp, 160)
        XCTAssertEqual(summary.completedLessonIds, ["alphabet-01"])
        XCTAssertEqual(summary.streakDays, 1)
        XCTAssertEqual(summary.weakSignIds, ["letter_a"])
        let w = EconomyRepository(store: store, clock: clock(t0)).wallet()
        XCTAssertEqual(w.owned, ["frame_coral"])
        XCTAssertEqual(w.equipped, [.avatarFrame: "frame_coral"])
        XCTAssertTrue(store.achievements().map(\.id).contains("first_steps"))
        // Награда за достижение входит в заработанное, покупка вычтена.
        XCTAssertEqual(w.earnedXp, 160 + store.achievements().reduce(0) { $0 + $1.xpReward })
        XCTAssertEqual(w.spentXp, 100)
    }

    func testBrokenFileIsKeptAside() throws {
        let url = tmp.appendingPathComponent("journal.json")
        try FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)
        try Data("не json".utf8).write(to: url)
        let store = fileStore(url)
        XCTAssertTrue(store.runs().isEmpty)
        let names = try FileManager.default.contentsOfDirectory(atPath: tmp.path)
        XCTAssertTrue(names.contains { $0.hasPrefix("journal.json.broken-") }, "битый файл не удалён, а отложен")
    }

    /// Файл старой версии без achievements и freezeUses читается, записи не теряются и файл не откладывается как битый.
    func testOldJournalWithoutNewFieldsIsRead() throws {
        let url = tmp.appendingPathComponent("journal.json")
        try FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)
        let json = """
        {"formatVersion":1,
         "attempts":[{"id":"a1","timestampMs":\(t0),"language":"rsl","lessonId":"alphabet-01","exerciseType":"recognize","signId":"letter_a","correct":true,"attemptNumber":1}],
         "runs":[{"id":"r1","lessonId":"alphabet-01","language":"rsl","startedAtMs":\(t0 - 120_000),"finishedAtMs":\(t0),"xp":160,"correctFirstTry":4,"graded":4}],
         "spends":[],"inventory":[],"equipped":[]}
        """
        try Data(json.utf8).write(to: url)
        let store = fileStore(url)
        XCTAssertEqual(store.attempts().map(\.id), ["a1"])
        XCTAssertEqual(store.runs().map(\.id), ["r1"])
        XCTAssertTrue(store.achievements().isEmpty)
        XCTAssertTrue(store.freezeUses().isEmpty)
        let names = try FileManager.default.contentsOfDirectory(atPath: tmp.path)
        XCTAssertFalse(names.contains { $0.hasPrefix("journal.json.broken-") })
    }

    /// Запись в фоне не теряет изменений: 100 вставок подряд после flush видит новое хранилище из того же файла.
    func testManyQuickInsertsAreAllOnDiskAfterFlush() throws {
        let url = tmp.appendingPathComponent("journal.json")
        let store = fileStore(url)
        for i in 0..<100 {
            store.insertAttempt(AttemptRecord(id: "a\(i)", timestampMs: t0 + Int64(i), language: "rsl", lessonId: "alphabet-01",
                                              exerciseType: "recognize", signId: "letter_a", correct: true, score: nil, attemptNumber: 1))
        }
        store.flush()
        XCTAssertEqual(fileStore(url).attempts().map(\.id), (0..<100).map { "a\($0)" })
    }

    /// Повторная отметка «увидел» ничего не меняет: файл не переписывается.
    func testNoticingTwiceDoesNotRewriteFile() throws {
        let url = tmp.appendingPathComponent("journal.json")
        let store = fileStore(url)
        store.markAchievementsNoticed(["first_steps"])
        store.markFreezesNoticed()
        store.unequip(slot: "avatar_frame")
        store.flush()
        XCTAssertFalse(FileManager.default.fileExists(atPath: url.path), "изменений не было — файл не создан")
    }

    /// Совсем пустой объект — пустой журнал версии 1.
    func testEmptyJournalObjectIsRead() throws {
        let j = try JSONDecoder().decode(Journal.self, from: Data("{}".utf8))
        XCTAssertEqual(j, Journal())
    }

    func testReplayGivesNoXpAndDoubleSubmitIsIgnored() {
        let store = InMemoryJournalStore()
        let log = AttemptLog(store: store, clock: clock(t0))
        let first = run("alphabet-01", at: t0, xp: 50)
        XCTAssertEqual(log.finishLesson(first).xp, 50)
        XCTAssertEqual(log.finishLesson(first), ReplayXp.Award(xp: 50, kind: .first), "то же прохождение второй раз не пишется")
        XCTAssertEqual(store.runs().count, 1)
        XCTAssertEqual(log.finishLesson(run("alphabet-01", at: t0 + 600_000, xp: 70)), ReplayXp.Award(xp: 0, kind: .replay))
        XCTAssertEqual(log.finishLesson(run("alphabet-01~review", at: t0 + 900_000, xp: 20)), ReplayXp.Award(xp: 0, kind: .replay))
        XCTAssertEqual(log.summary(language: "rsl", frozenDays: []).totalXp, 50)
    }

    func testPurchaseIsIdempotentAndChecksBalance() {
        let store = InMemoryJournalStore()
        let log = AttemptLog(store: store, clock: clock(t0))
        log.finishLesson(run("alphabet-01", at: t0, xp: 250))
        let eco = EconomyRepository(store: store, clock: clock(t0))
        XCTAssertEqual(eco.purchase(itemId: Shop.freezeId, purchaseId: "a"), .done(Shop.item(Shop.freezeId)!))
        XCTAssertEqual(eco.purchase(itemId: Shop.freezeId, purchaseId: "a"), .done(Shop.item(Shop.freezeId)!), "повтор с тем же id")
        XCTAssertEqual(eco.wallet().balance, 50)
        XCTAssertEqual(eco.purchase(itemId: Shop.freezeId, purchaseId: "b"), .refused(.notEnoughXp(missing: 150)))
        XCTAssertEqual(eco.purchase(itemId: "mascot_hat", purchaseId: "c"), .refused(.comingSoon))
        XCTAssertEqual(eco.wallet().freezes, 1)
    }

    func testFreezeSavesStreakOnce() {
        let store = InMemoryJournalStore()
        // Урок 1 декабря, заморозка куплена 1 декабря, 2 декабря пропуск, сегодня 3-е.
        AttemptLog(store: store, clock: clock(t0 - 2 * day)).finishLesson(run("alphabet-01", at: t0 - 2 * day, xp: 300))
        EconomyRepository(store: store, clock: clock(t0 - 2 * day)).purchase(itemId: Shop.freezeId, purchaseId: "f")
        let eco = EconomyRepository(store: store, clock: clock(t0))
        XCTAssertEqual(eco.settleStreak().map(\.description), ["2026-12-02"])
        XCTAssertEqual(eco.settleStreak(), [], "повторный вызов ничего не тратит")
        XCTAssertEqual(eco.wallet().freezes, 0)
        XCTAssertEqual(eco.unnoticedFreezes().map(\.description), ["2026-12-02"])
        eco.markFreezesNoticed()
        XCTAssertTrue(eco.unnoticedFreezes().isEmpty)
        let summary = AttemptLog(store: store, clock: clock(t0)).summary(language: "rsl", frozenDays: eco.frozenDays())
        XCTAssertEqual(summary.streakDays, 1, "заморозка держит серию, но не прибавляет день")
    }

    func testAchievementsUnlockOnce() {
        let store = InMemoryJournalStore()
        let repo = AchievementRepository(store: store, content: content, clock: clock(t0))
        XCTAssertTrue(repo.evaluate().isEmpty)
        AttemptLog(store: store, clock: clock(t0)).finishLesson(run("alphabet-01", at: t0, xp: 120))
        let opened = repo.evaluate().map(\.id)
        XCTAssertTrue(opened.contains("first_steps"))
        XCTAssertTrue(opened.contains("xp_100"))
        XCTAssertTrue(repo.evaluate().isEmpty, "повторно не открываются")
        XCTAssertEqual(repo.unnoticed().map(\.id), opened.sorted())
        repo.markNoticed(opened)
        XCTAssertTrue(repo.unnoticed().isEmpty)
        let state = repo.state()
        XCTAssertEqual(state.unlockedCount, opened.count)
        XCTAssertEqual(state.items.count, AchievementCatalog.all.count)
        XCTAssertEqual(state.rewardXp, opened.compactMap { AchievementCatalog.byId($0)?.reward }.reduce(0, +))
    }

    /// state() и evaluate() из разных потоков: без гонки на кэше курса, каждое достижение открыто один раз.
    func testAchievementsStateAndEvaluateFromManyThreads() {
        let store = InMemoryJournalStore()
        AttemptLog(store: store, clock: clock(t0)).finishLesson(run("alphabet-01", at: t0, xp: 120))
        let repo = AchievementRepository(store: store, content: content, clock: clock(t0))
        DispatchQueue.concurrentPerform(iterations: 16) { i in
            if i % 2 == 0 { _ = repo.state() } else { repo.evaluate() }
        }
        let ids = store.achievements().map(\.id)
        XCTAssertEqual(ids.count, Set(ids).count)
        XCTAssertEqual(repo.state().unlockedCount, ids.count)
    }

    func testProfileAndSettings() {
        let kv = MemoryKeyValueStore()
        let p = ProfileStore(kv: kv)
        XCTAssertEqual(p.profile, UserProfile())
        XCTAssertEqual(p.themeMode, .system)
        XCTAssertNil(p.appLocale)
        p.edit { $0.goal = .work; $0.dailyGoal = .light; $0.onboardingCompleted = true }
        p.themeMode = .dark
        p.appLocale = .en
        let again = ProfileStore(kv: kv)
        XCTAssertEqual(again.profile.goal, .work)
        XCTAssertEqual(again.profile.dailyGoal, .light)
        XCTAssertTrue(again.profile.onboardingCompleted)
        XCTAssertEqual(again.themeMode, .dark)
        XCTAssertEqual(again.appLocale, .en)
        XCTAssertEqual(again.deviceId, again.deviceId)
    }

    /// Первый запуск — онбординг; после «Начать учиться» (флаг и ответы в профиле) повторный запуск — главная.
    func testOnboardingFlagSurvivesRestart() {
        let kv = MemoryKeyValueStore()
        let first = ProfileStore(kv: kv)
        XCTAssertTrue(first.needsOnboarding(hasLearningHistory: false))
        XCTAssertTrue(ProfileStore(kv: kv).needsOnboarding(hasLearningHistory: false), "не закончил онбординг — снова онбординг")
        first.profile = UserProfile(goal: .communication, selfLevel: .basics, dailyGoal: .intense, reminder: ReminderTime(hour: 19, minute: 0),
                                    placement: PlacementResult(startModuleId: "alphabet", startLessonId: "alphabet-level-03", correct: 1, total: 3, takenAtMs: 5),
                                    onboardingCompleted: true)
        let again = ProfileStore(kv: kv)
        XCTAssertFalse(again.needsOnboarding(hasLearningHistory: false))
        XCTAssertEqual(again.profile.reminder, ReminderTime(hour: 19, minute: 0), "время напоминания сохранено (для задачи В1)")
        XCTAssertEqual(again.profile.placement?.startLessonId, "alphabet-level-03")
    }

    /// Крайний случай: учился на iOS до появления онбординга — онбординг не показываем, флаг ставим сразу.
    func testExistingLearnerSkipsOnboarding() {
        let kv = MemoryKeyValueStore()
        XCTAssertFalse(ProfileStore(kv: kv).needsOnboarding(hasLearningHistory: true))
        XCTAssertTrue(ProfileStore(kv: kv).profile.onboardingCompleted)
        XCTAssertFalse(ProfileStore(kv: kv).needsOnboarding(hasLearningHistory: false))
    }

    func testWeakSignsOrder() {
        func a(_ s: String, _ ok: Bool) -> AttemptRecord {
            AttemptRecord(id: UUID().uuidString, timestampMs: 0, language: "rsl", lessonId: "l", exerciseType: "recognize", signId: s, correct: ok, score: nil, attemptNumber: 1)
        }
        let list = [a("x", false), a("x", false), a("y", false), a("y", false), a("y", true), a("z", false), a("ok", true)]
        XCTAssertEqual(AttemptLog.weakSigns(list, limit: 20), ["x", "y", "z"])
    }
}
