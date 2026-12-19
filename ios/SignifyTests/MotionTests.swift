import SwiftUI
import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// Пресеты анимаций (А3) и «Уменьшить движение».
final class MotionTests: XCTestCase {
    /// Пружины те же, что SignifyMotion на Android (Compose: stiffness → response = 2π/√stiffness).
    func testPresetsMatchAndroid() {
        XCTAssertEqual(MotionPreset.press.curve(reduceMotion: false), .spring(response: 2 * .pi / 1500.0.squareRoot(), damping: 0.5))
        XCTAssertEqual(MotionPreset.settle.curve(reduceMotion: false), .spring(response: 2 * .pi / 400.0.squareRoot(), damping: 1))
        XCTAssertEqual(MotionPreset.pop.curve(reduceMotion: false), .bezier(0.3, 1.6, 0.5, 1, duration: 0.6))
        XCTAssertEqual(MotionPreset.slap.curve(reduceMotion: false), .bezier(0.3, 1.5, 0.5, 1, duration: 0.7))
        XCTAssertEqual(MotionPreset.swapIn.curve(reduceMotion: false), .bezier(0.4, 0, 0.2, 1, duration: 0.2, delay: 0.06))
        XCTAssertTrue(MotionPreset.panelIn.curve(reduceMotion: false).overshoots, "панель ответа выпрыгивает с пружинкой")
    }

    /// Крайний случай: «Уменьшить движение» — ни одной пружины и ни одного отскока.
    func testReduceMotionHasNoSpringsOrOvershoot() {
        for preset in MotionPreset.allCases {
            let c = preset.curve(reduceMotion: true)
            XCTAssertFalse(c.isSpring, "\(preset)")
            XCTAssertFalse(c.overshoots, "\(preset)")
        }
        // Спокойные кривые не меняются.
        XCTAssertEqual(MotionPreset.swapOut.curve(reduceMotion: true), MotionPreset.swapOut.curve(reduceMotion: false))
        XCTAssertFalse(Motion.decorations(reduceMotion: true), "нет конфетти, блика, плавания")
        XCTAssertTrue(Motion.decorations(reduceMotion: false))
    }

    func testReduceMotionSources() {
        XCTAssertTrue(Motion.isReduced(system: true, forced: false))
        XCTAssertTrue(Motion.isReduced(system: false, forced: true))
        XCTAssertFalse(Motion.isReduced(system: false, forced: false))
    }

    /// Флаг -reduceMotion YES работает только в режиме просмотра.
    func testPreviewFlag() {
        XCTAssertTrue(Motion.forcedByPreview(arguments: ["app", "-uiPreview", "YES", "-reduceMotion", "YES"]))
        XCTAssertFalse(Motion.forcedByPreview(arguments: ["app", "-reduceMotion", "YES"]), "без -uiPreview флаг не действует")
        XCTAssertFalse(Motion.forcedByPreview(arguments: ["app", "-uiPreview", "YES", "-reduceMotion", "NO"]))
        XCTAssertFalse(Motion.forcedByPreview(arguments: ["app", "-uiPreview", "YES", "-reduceMotion"]), "нет значения")
    }

    /// Повторяющиеся анимации идут по часам: фаза 0…1 и не зависит от перерисовок.
    func testLoopPhase() {
        XCTAssertEqual(Looping<EmptyView>.phase(0, period: 2), 0)
        XCTAssertEqual(Looping<EmptyView>.phase(3, period: 2), 0.5, accuracy: 1e-9)
        XCTAssertEqual(Looping<EmptyView>.phase(-0.5, period: 2), 0.75, accuracy: 1e-9)
        XCTAssertEqual(Looping<EmptyView>.phase(5, period: 0), 0)
    }

    func testFastOutSlowIn() {
        XCTAssertEqual(Motion.fastOutSlowIn(0), 0, accuracy: 1e-6)
        XCTAssertEqual(Motion.fastOutSlowIn(1), 1, accuracy: 1e-6)
        XCTAssertGreaterThan(Motion.fastOutSlowIn(0.5), 0.5, "быстрый старт, медленный конец")
        XCTAssertEqual(Motion.fastOutSlowIn(2), 1, accuracy: 1e-6, "за пределами 0…1 — край")
    }
}

/// Производительность (А4): кеш данных экранов и картинки барса.
final class ScreenDataCacheTests: XCTestCase {
    private func makeEnv() -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        return AppEnvironment(content: content, store: InMemoryJournalStore(), profileStore: ProfileStore(kv: MemoryKeyValueStore()),
                              recognizer: RecognizerProvider.create())
    }

    func testMemoRecomputesOnlyOnNewKey() {
        let memo = Memo<Int, Int>()
        var calls = 0
        XCTAssertEqual(memo.value(for: 1) { calls += 1; return $0 * 10 }, 10)
        XCTAssertEqual(memo.value(for: 1) { calls += 1; return $0 * 10 }, 10)
        XCTAssertEqual(calls, 1)
        XCTAssertEqual(memo.value(for: 2) { calls += 1; return $0 * 10 }, 20)
        XCTAssertEqual(calls, 2)
    }

    func testJournalVersionGrowsOnWritesOnly() {
        let store = VersionedJournalStore(InMemoryJournalStore())
        _ = store.runs()
        XCTAssertEqual(store.version, 0)
        store.markFreezesNoticed()
        XCTAssertEqual(store.version, 1)
    }

    /// Данные экранов кешируются, но запись в журнал без changed() всё равно видна (крайний случай).
    func testCachedDataSeesJournalWrites() {
        let env = makeEnv()
        XCTAssertEqual(env.summary().completedLessonIds, [])
        let before = env.overview()
        XCTAssertEqual(env.overview(), before, "без изменений — то же значение из кеша")
        LessonFlow.playThrough(env.lessonFlow("alphabet-01"))
        XCTAssertTrue(env.summary().completedLessonIds.contains("alphabet-01"))
        XCTAssertGreaterThan(env.wallet().earnedXp, 0)
        XCTAssertNotEqual(env.overview(), before)
    }

    func testAchievementsDigest() {
        let env = makeEnv()
        LessonFlow.playThrough(env.lessonFlow("alphabet-01"))
        let state = env.achievementsState()
        let digest = env.achievementsDigest()
        XCTAssertEqual(digest.sections.map(\.category), AchievementCategory.allCases)
        XCTAssertEqual(digest.sections.reduce(0) { $0 + $1.items.count }, state.items.count)
        XCTAssertEqual(digest.sections.reduce(0) { $0 + $1.unlocked }, state.unlockedCount)
        XCTAssertLessThanOrEqual(digest.latest.count, 3)
        XCTAssertTrue(digest.latest.allSatisfy(\.unlocked))
    }

    /// Урок для экрана уровня собирается один раз; несуществующий id — nil и тоже из кеша.
    func testLessonInfoCached() throws {
        let env = makeEnv()
        let info = try XCTUnwrap(env.lessonInfo("alphabet-01"))
        XCTAssertEqual(info.exercises.count, env.content.lesson(id: "alphabet-01")?.exercises.count)
        XCTAssertNil(env.lessonInfo("no-such-level"))
        XCTAssertNil(env.lessonInfo("no-such-level"))
    }

    /// Большой PNG барса уменьшается под экран; картинка не больше места — берётся как есть.
    func testMascotDownscale() {
        XCTAssertTrue(MascotImages.needsDownscale(sourcePixels: 640, targetPixels: 192))
        XCTAssertFalse(MascotImages.needsDownscale(sourcePixels: 640, targetPixels: 600))
        let img = MascotImages.image(MascotPose.hello.rawValue, size: CGSize(width: 64 * MascotPose.hello.aspect, height: 64), scale: 3)
        XCTAssertLessThanOrEqual(img.size.height * img.scale, 64 * 3 + 1)
        XCTAssertGreaterThan(img.size.height, 0)
    }
}
