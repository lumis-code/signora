import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// XP, прогресс, покупки и достижения сохраняются после перезапуска — в том же хранилище,
/// которое использует приложение (JSON-файл, решение 2026-12-04). «Перезапуск» = новое окружение поверх того же файла базы.
final class PersistenceTests: XCTestCase {
    private var dir: URL!

    override func setUpWithError() throws {
        dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    /// Все файловые хранилища теста: в tearDown дожидаемся их фоновой записи, потом удаляем папку.
    private var stores: [FileJournalStore] = []

    override func tearDownWithError() throws {
        stores.forEach { $0.flush() }
        stores = []
        try? FileManager.default.removeItem(at: dir)
    }

    private func makeEnv(_ kv: KeyValueStore) throws -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        let store = FileJournalStore(url: dir.appendingPathComponent("journal.json"))
        stores.append(store)
        return AppEnvironment(content: content, store: store, profileStore: ProfileStore(kv: kv), recognizer: RecognizerProvider.create())
    }

    func testXpPurchasesAchievementsAndSettingsSurviveRestart() throws {
        let kv = MemoryKeyValueStore()
        var balanceBefore = 0
        do {
            let env = try makeEnv(kv)
            LessonFlow.playThrough(env.lessonFlow("alphabet-01"))
            XCTAssertGreaterThan(env.wallet().earnedXp, 0)
            XCTAssertTrue(env.summary().completedLessonIds.contains("alphabet-01"))
            XCTAssertTrue(env.achievementsState().items.contains { $0.def.id == "first_steps" && $0.unlocked })
            // Покупка заморозки (200 XP) — если XP хватает после уровня и достижений.
            if env.wallet().balance >= Shop.freezePrice {
                XCTAssertEqual(env.economy.purchase(itemId: Shop.freezeId, purchaseId: "p1"), .done(Shop.item(Shop.freezeId)!))
            }
            // Рамка аватара за 100 XP.
            if case .done = env.economy.purchase(itemId: "frame_coral", purchaseId: "p2") { env.economy.equip(Shop.item("frame_coral")!) }
            env.themeMode = .dark
            env.profile.dailyGoal = .intense
            balanceBefore = env.wallet().balance
            // Журнал пишется в фоне: перед «перезапуском» дожидаемся записи (как при уходе приложения в фон).
            env.store.flush()
        }
        let env = try makeEnv(kv)
        let w = env.wallet()
        XCTAssertEqual(w.balance, balanceBefore, "баланс XP тот же после перезапуска")
        XCTAssertTrue(env.summary().completedLessonIds.contains("alphabet-01"), "пройденный уровень сохранился")
        XCTAssertTrue(env.achievementsState().items.contains { $0.def.id == "first_steps" && $0.unlocked }, "достижение сохранилось")
        if w.owned.contains("frame_coral") { XCTAssertEqual(w.equipped[.avatarFrame], "frame_coral", "надетая рамка сохранилась") }
        XCTAssertEqual(env.themeMode, .dark)
        XCTAssertEqual(env.profile.dailyGoal, .intense)
        // Повтор той же покупки (тот же purchaseId) не списывает XP второй раз.
        _ = env.economy.purchase(itemId: Shop.freezeId, purchaseId: "p1")
        XCTAssertEqual(env.wallet().balance, balanceBefore)
    }

    func testChapter2OpensAfterGateLevelLikeAndroid() throws {
        let env = try makeEnv(MemoryKeyValueStore())
        func wordsFirst() -> LessonStatus? { env.overview()?.modules.first { $0.id == ChapterGate.wordsModule }?.lessons.first?.status }
        XCTAssertEqual(wordsFirst(), .locked, "глава 2 закрыта до уровня «А, Б, В»")
        let flow = env.lessonFlow(ChapterGate.gateLevel)
        LessonFlow.playThrough(flow)
        XCTAssertNotEqual(wordsFirst(), .locked, "после «А, Б, В» глава 2 открыта")
        if case .finished(let f) = flow.state { XCTAssertTrue(f.chapterUnlocked) } else { XCTFail("урок не закончился") }
    }
}
