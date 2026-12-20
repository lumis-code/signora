import Foundation
import XCTest
@testable import SignifyCore

/// Онбординг: шаги и пропуски как в OnboardingViewModel.kt; тест уровня и план — по золотым сценариям из Kotlin.
final class OnboardingFlowTests: XCTestCase {
    /// Часы, которые идут на секунду за вызов: защита от двойного нажатия не мешает.
    private func ticking() -> () -> Int64 { var t: Int64 = 1_700_000_000_000; return { t += 1000; return t } }

    /// Контент как в приложении: уроки, словари, курс и буквы, которые проверяет распознаватель.
    private func library() throws -> ContentLibrary {
        let cov = Set(RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                                  labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json")).keys)
        return ContentLibrary(source: Repo.source, recognizable: { cov })
    }

    private func makeFlow(clock: (() -> Int64)? = nil) throws -> OnboardingFlow {
        OnboardingFlow(content: try library(), clock: clock ?? ticking())
    }

    /// Дойти до шага `target` кнопкой «Дальше».
    private func go(_ flow: OnboardingFlow, to target: OnboardingStep) {
        var guardSteps = 0
        while flow.step != target, guardSteps < 20 { flow.next(); guardSteps += 1 }
        XCTAssertEqual(flow.step, target)
    }

    func testNineStepsAndPlacementOnlyForNotNew() throws {
        let flow = try makeFlow()
        XCTAssertEqual(flow.step, .welcome)
        // Уровень не выбран — теста нет (8 шагов).
        XCTAssertEqual(flow.steps, [.welcome, .appLanguage, .signLanguage, .goal, .level, .daily, .reminder, .plan])
        flow.selectLevel(.new)
        XCTAssertFalse(flow.steps.contains(.placement), "новичку тест уровня не нужен")
        for level in [SelfLevel.fewSigns, .basics, .conversant] {
            flow.selectLevel(level)
            XCTAssertEqual(flow.steps, OnboardingStep.allCases, "\(level): все 9 шагов")
        }
        XCTAssertEqual(OnboardingStep.allCases.filter(\.optional), [.goal, .level, .reminder, .placement])
    }

    func testSkipClearsAnswerAndMovesOn() throws {
        let flow = try makeFlow()
        go(flow, to: .goal)
        flow.selectGoal(.work)
        flow.skip()
        XCTAssertNil(flow.profile.goal, "пропуск сбрасывает цель")
        XCTAssertEqual(flow.step, .level)
        flow.selectLevel(.basics)
        flow.skip()
        XCTAssertNil(flow.profile.selfLevel)
        XCTAssertEqual(flow.step, .daily)
        flow.selectDaily(.intense)
        flow.next()
        XCTAssertEqual(flow.step, .reminder)
        flow.selectReminder(ReminderTime(hour: 19, minute: 0))
        flow.skip()
        XCTAssertNil(flow.profile.reminder)
        // Уровень пропущен — теста нет, сразу план.
        XCTAssertEqual(flow.step, .plan)
        XCTAssertEqual(flow.plan?.nextLessonId, "alphabet-01")
        XCTAssertEqual(flow.plan?.lessonsPerDay, 3)
        XCTAssertEqual(flow.progress, 1)
    }

    func testRequiredStepsCannotBeSkipped() throws {
        let flow = try makeFlow()
        flow.skip()
        XCTAssertEqual(flow.step, .appLanguage, "обязательный шаг: просто «Дальше», без сброса")
        go(flow, to: .daily)
        flow.selectDaily(.light)
        flow.skip()
        XCTAssertEqual(flow.profile.dailyGoal, .light, "дневная цель не сбрасывается")
    }

    func testReminderIsSavedInProfile() throws {
        let flow = try makeFlow()
        go(flow, to: .reminder)
        flow.selectReminder(ReminderTime(hour: 21, minute: 0))
        flow.next()
        let saved = flow.finishedProfile()
        XCTAssertEqual(saved.reminder, ReminderTime(hour: 21, minute: 0))
        XCTAssertTrue(saved.onboardingCompleted)
        XCTAssertEqual(OnboardingFlow.reminderTimes.map(\.label), ["08:00", "13:00", "19:00", "21:00"])
    }

    func testDoubleTapDoesNotSkipAStep() throws {
        var now: Int64 = 0
        let flow = try makeFlow(clock: { now })
        flow.next()
        XCTAssertEqual(flow.step, .appLanguage)
        now += OnboardingFlow.moveGuardMs - 1
        flow.next()
        XCTAssertEqual(flow.step, .appLanguage, "второе нажатие быстрее 200 мс не считается")
        now += 1
        flow.next()
        XCTAssertEqual(flow.step, .signLanguage)
    }

    func testBackAndBounds() throws {
        let flow = try makeFlow()
        flow.back()
        XCTAssertEqual(flow.step, .welcome, "назад с первого шага некуда")
        go(flow, to: .goal)
        flow.back()
        XCTAssertEqual(flow.step, .signLanguage)
        XCTAssertFalse(flow.forward)
        go(flow, to: .plan)
        flow.next()
        XCTAssertEqual(flow.step, .plan, "дальше плана шагов нет")
    }

    func testSoonLanguageCannotBeChosen() throws {
        let flow = try makeFlow()
        flow.selectSignLanguage(SignLanguages.asl)
        XCTAssertEqual(flow.profile.languageCode, "rsl")
        flow.selectSignLanguage(SignLanguages.rsl)
        XCTAssertEqual(flow.profile.languageCode, "rsl")
    }

    func testPlacementShowsAnsweredQuestionAndBackResetsIt() throws {
        let flow = try makeFlow()
        flow.selectLevel(.basics)
        go(flow, to: .placement)
        XCTAssertNil(flow.placement)
        flow.startPlacement()
        let test = try XCTUnwrap(flow.placement)
        let first = try XCTUnwrap(flow.placementShown)
        XCTAssertEqual(flow.placementNumber, 1)
        flow.pickPlacement("?")
        XCTAssertTrue(flow.placementRevealed)
        XCTAssertEqual(flow.placementShown, first, "после ответа на экране тот же вопрос")
        XCTAssertEqual(flow.placementNumber, 1)
        flow.pickPlacement(first.exercise.answer)
        XCTAssertEqual(test.position, 1, "второй ответ на тот же вопрос не засчитывается")
        flow.continuePlacement()
        XCTAssertEqual(flow.placementNumber, 2)
        XCTAssertNil(flow.placementPicked)
        // Пропуск теста: результата нет, сразу план.
        flow.skip()
        XCTAssertEqual(flow.step, .plan)
        XCTAssertNil(flow.profile.placement)
        flow.back()
        XCTAssertEqual(flow.step, .placement)
        XCTAssertNil(flow.placement, "вернулись к тесту — он начинается заново")
    }

    func testMissingCourse() throws {
        let flow = OnboardingFlow(content: ContentLibrary(source: DirectoryContentSource(roots: [:])), clock: ticking())
        flow.selectLevel(.basics)
        go(flow, to: .placement)
        flow.startPlacement()
        XCTAssertTrue(flow.courseMissing)
        XCTAssertNil(flow.placement)
        flow.skip()
        XCTAssertEqual(flow.step, .plan)
        XCTAssertNil(flow.plan)
        XCTAssertTrue(flow.courseMissing)
    }

    /// Весь онбординг настоящим движком: тест уровня до конца и план = Android (rules.json → onboarding).
    func testGoldenOnboardingScenarios() throws {
        let g = try Repo.golden("rules.json")
        let cases = g["onboarding"].array
        XCTAssertFalse(cases.isEmpty, "нет сценариев онбординга: перегенерируйте ios/tools/make-golden.sh")
        let lib = try library()
        XCTAssertEqual(lib.availableLessonIds(language: "rsl").sorted(), g["onboardingAvailable"].strings)
        for c in cases {
            let label = "\(c)"
            let flow = OnboardingFlow(content: lib, clock: ticking())
            go(flow, to: .goal)
            if let goal = c["goal"].string { flow.selectGoal(try XCTUnwrap(LearningGoal(rawValue: goal))); flow.next() } else { flow.skip() }
            let answers = c["answers"].string
            flow.selectLevel(answers == nil ? .new : .basics)
            flow.next()
            flow.selectDaily(try XCTUnwrap(DailyGoal(rawValue: c["daily"].string ?? "")))
            flow.next()
            flow.skip()
            if let answers {
                XCTAssertEqual(flow.step, .placement, label)
                flow.startPlacement()
                let test = try XCTUnwrap(flow.placement, label)
                XCTAssertEqual(test.items.map(\.lessonId), c["items"].strings, label)
                let pattern = Array(answers)
                var k = 0
                while flow.step == .placement, k < 50 {
                    let item = try XCTUnwrap(flow.placementShown, label)
                    flow.pickPlacement(pattern[k % pattern.count] == "c" ? item.exercise.answer : "?")
                    flow.continuePlacement()
                    k += 1
                }
                let p = try XCTUnwrap(flow.profile.placement, label)
                XCTAssertEqual(p.startModuleId, c["placement"]["module"].string, label)
                XCTAssertEqual(p.startLessonId, c["placement"]["lesson"].string, label)
                XCTAssertEqual(p.correct, c["placement"]["correct"].int, label)
                XCTAssertEqual(p.total, c["placement"]["total"].int, label)
            } else {
                XCTAssertNil(flow.profile.placement, label)
            }
            XCTAssertEqual(flow.step, .plan, label)
            let plan = try XCTUnwrap(flow.plan, label)
            XCTAssertEqual(plan.nextLessonId, c["next"].string, label)
            XCTAssertEqual(plan.startModule.id, c["start"].string, label)
            XCTAssertEqual(plan.lessonsPerDay, c["perDay"].int, label)
            XCTAssertEqual(plan.focusModules.map(\.id), c["focus"].strings, label)
        }
    }
}
