import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// Первый запуск открывает онбординг, повторный — главную (как startDestination в SignoraNavHost на Android).
/// «Перезапуск» = новое окружение поверх тех же настроек и журнала.
final class OnboardingTests: XCTestCase {
    private func makeEnv(kv: KeyValueStore, store: JournalStore) -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        let env = AppEnvironment(content: content, store: store, profileStore: ProfileStore(kv: kv), recognizer: RecognizerProvider.create())
        var t: Int64 = 1_700_000_000_000
        env.onboardingClock = { t += 1000; return t }
        return env
    }

    func testFirstLaunchOnboardingThenHomeAfterRestart() {
        let kv = MemoryKeyValueStore()
        let store = InMemoryJournalStore()
        let first = makeEnv(kv: kv, store: store)
        XCTAssertTrue(first.showsOnboarding, "первый запуск — онбординг")
        let flow = first.onboarding.flow
        XCTAssertEqual(flow.step, .welcome)
        flow.next(); flow.next(); flow.next()
        flow.selectGoal(.work); flow.next()
        flow.skip() // уровень пропущен — теста уровня нет
        flow.selectDaily(.light); flow.next()
        flow.selectReminder(ReminderTime(hour: 19, minute: 0)); flow.next()
        XCTAssertEqual(flow.step, .plan)
        XCTAssertNotNil(flow.plan)
        XCTAssertTrue(first.showsOnboarding, "до «Начать обучение» онбординг не закончен")
        first.finishOnboarding()
        XCTAssertFalse(first.showsOnboarding)
        XCTAssertEqual(first.profile.goal, .work)

        let again = makeEnv(kv: kv, store: store)
        XCTAssertFalse(again.showsOnboarding, "повторный запуск — главная")
        XCTAssertEqual(again.profile.dailyGoal, .light)
        XCTAssertEqual(again.profile.reminder, ReminderTime(hour: 19, minute: 0), "время напоминания сохранено для уведомлений (В1)")
        XCTAssertNotNil(again.overview(), "главная строится из сохранённого профиля")
    }

    /// Крайний случай: закрыл приложение посреди онбординга — при следующем запуске онбординг снова.
    func testUnfinishedOnboardingStartsAgain() {
        let kv = MemoryKeyValueStore()
        let store = InMemoryJournalStore()
        let first = makeEnv(kv: kv, store: store)
        first.onboarding.flow.next()
        XCTAssertTrue(makeEnv(kv: kv, store: store).showsOnboarding)
    }

    /// Учился на iOS до появления онбординга: уроки в журнале есть — сразу главная.
    func testExistingLearnerGoesHome() {
        let store = InMemoryJournalStore()
        let before = makeEnv(kv: MemoryKeyValueStore(), store: store)
        LessonFlow.playThrough(before.lessonFlow("alphabet-01"))
        let kv = MemoryKeyValueStore()
        XCTAssertFalse(makeEnv(kv: kv, store: store).showsOnboarding)
        XCTAssertTrue(ProfileStore(kv: kv).profile.onboardingCompleted)
    }

    /// Маршруты превью для скриншотов: каждый шаг открывается, план — после настоящего теста уровня.
    func testPreviewRoutes() throws {
        XCTAssertNil(OnboardingPreview(route: "home"))
        XCTAssertNil(OnboardingPreview(route: "onboarding:nope"))
        for step in OnboardingStep.allCases {
            let env = makeEnv(kv: MemoryKeyValueStore(), store: InMemoryJournalStore())
            let preview = try XCTUnwrap(OnboardingPreview(route: "onboarding:\(step.rawValue)"))
            preview.apply(to: env.onboarding.flow)
            XCTAssertEqual(env.onboarding.flow.step, step, step.rawValue)
        }
        let env = makeEnv(kv: MemoryKeyValueStore(), store: InMemoryJournalStore())
        try XCTUnwrap(OnboardingPreview(route: "onboarding:placement_question")).apply(to: env.onboarding.flow)
        XCTAssertEqual(env.onboarding.flow.placementNumber, 1)
        XCTAssertFalse(env.onboarding.flow.placementRevealed)

        let plan = makeEnv(kv: MemoryKeyValueStore(), store: InMemoryJournalStore())
        try XCTUnwrap(OnboardingPreview(route: "onboarding:plan")).apply(to: plan.onboarding.flow)
        XCTAssertNotNil(plan.onboarding.flow.plan)
        XCTAssertEqual(plan.onboarding.flow.profile.placement?.correct, 3, "три верных, две ошибки подряд")
        XCTAssertEqual(plan.onboarding.flow.profile.placement?.total, 5)
        XCTAssertEqual(OnboardingPreview(route: "onboarding")?.target, .step(.welcome))
    }
}
