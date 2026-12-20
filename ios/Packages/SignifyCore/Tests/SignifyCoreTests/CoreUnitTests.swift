import Foundation
import XCTest
@testable import SignifyCore

/// Точечные проверки того, чего нет в «золотых» файлах.
final class CoreUnitTests: XCTestCase {
    func testLocalDateRoundTrip() {
        for d in [LocalDate(year: 1970, month: 1, day: 1), LocalDate(year: 2024, month: 2, day: 29), LocalDate(year: 2026, month: 12, day: 31), LocalDate(year: 1969, month: 12, day: 31)] {
            XCTAssertEqual(LocalDate.parse(d.description), d)
        }
        XCTAssertEqual(LocalDate(year: 1970, month: 1, day: 1).epochDay, 0)
        XCTAssertEqual(LocalDate(year: 2026, month: 3, day: 1).minusDays(1).description, "2026-02-28")
        // 2026-12-03 23:30 в Уральске (UTC+5) — это ещё 18:30 UTC того же дня, а 2026-12-03 20:00 UTC — уже 4 декабря в Уральске.
        let ms: Int64 = 1_796_328_000_000 // 2026-12-03T20:00:00Z
        XCTAssertEqual(LocalDate.of(ms: ms, zone: TimeZone(identifier: "UTC")!).description, "2026-12-03")
        XCTAssertEqual(LocalDate.of(ms: ms, zone: TimeZone(identifier: "Asia/Oral")!).description, "2026-12-04")
    }

    func testProfileReadsAndroidJson() throws {
        // Так профиль пишет Android (kotlinx-serialization, значения по умолчанию не пишутся).
        let android = #"{"goal":"WORK","selfLevel":"FEW_SIGNS","dailyGoal":"INTENSE","reminder":{"hour":19,"minute":30},"onboardingCompleted":true,"unknownFutureField":1}"#
        let p = try JSONDecoder().decode(UserProfile.self, from: Data(android.utf8))
        XCTAssertEqual(p, UserProfile(languageCode: "rsl", goal: .work, selfLevel: .fewSigns, dailyGoal: .intense, reminder: ReminderTime(hour: 19, minute: 30), onboardingCompleted: true))
        let empty = try JSONDecoder().decode(UserProfile.self, from: Data("{}".utf8))
        XCTAssertEqual(empty, UserProfile())
        let back = try JSONDecoder().decode(UserProfile.self, from: JSONEncoder().encode(p))
        XCTAssertEqual(back, p)
    }

    func testAppLocale() {
        XCTAssertEqual(AppLocale.byTag("ru-RU"), .ru)
        XCTAssertEqual(AppLocale.byTag("en_US"), .en)
        XCTAssertNil(AppLocale.byTag("kk-KZ"))
        XCTAssertEqual(AppLocale.resolveFirstRun(systemTags: ["kk-KZ", "ru-KZ"], existingUser: false), .ru)
        XCTAssertEqual(AppLocale.resolveFirstRun(systemTags: ["kk-KZ"], existingUser: false), .en)
        XCTAssertEqual(AppLocale.resolveFirstRun(systemTags: ["en-US"], existingUser: true), .ru)
    }

    func testParserSkipsUnknownAndBrokenExercises() throws {
        let json = #"""
        {"id":"t","title":"T","exercises":[
          {"type":"watch_and_pick","signId":"a","options":["А","Б"],"answer":"А"},
          {"type":"recognize","signId":"b","options":["А"],"answer":"А"},
          {"type":"future_type","signId":"c"},
          {"type":"repeat_on_camera","signId":"d","mascotHint":"Подсказка"}
        ]}
        """#
        let l = try ContentParser.parseLesson(json)
        XCTAssertEqual(l.exercises.map(\.type), ["recognize", "practice"])
        guard case .practice(let p) = l.exercises[1] else { return XCTFail() }
        XCTAssertEqual(p.hint, "Подсказка")
        XCTAssertEqual(p.video, "placeholder")
        XCTAssertEqual(l.language, "rsl")
        XCTAssertThrowsError(try ContentParser.parseLesson(#"{"title":"без id"}"#))
    }

    /// Этап «Повторение» не должен идти тем же порядком букв, что «Различаем».
    func testReviewOrderDiffersFromRecognize() {
        func rec(_ id: String) -> Exercise { .recognize(.init(signId: id, video: "v", options: [id, "x"], answer: id, explanation: nil)) }
        let lesson = Lesson(id: "l", title: "", language: "rsl", exercises: [rec("a"), rec("b"), rec("a"), rec("b")], mock: false,
                            stages: [.recognize, .recognize, .review, .review])
        for seed in Int64(0)..<200 {
            let p = AttemptOrder.prepare(lesson, seed: seed)
            XCTAssertNotEqual(p.exercises[0...1].map(\.itemIds), p.exercises[2...3].map(\.itemIds), "seed \(seed)")
        }
    }

    func testSessionRetriesMistakeLaterAndCapsAttempts() {
        func rec(_ id: String) -> Exercise { .recognize(.init(signId: id, video: "v", options: [id, "x"], answer: id, explanation: nil)) }
        let s = LessonSession(source: Lesson(id: "l", title: "", language: "rsl", exercises: ["a", "b", "c", "d"].map(rec), mock: false), seed: 1)
        var shown = [String]()
        while !s.isFinished {
            guard case .recognize(let r) = s.current! else { return XCTFail() }
            shown.append(r.signId)
            s.answer(.option(r.signId == "a" ? "x" : r.signId))
            s.next()
        }
        XCTAssertEqual(shown.filter { $0 == "a" }.count, LessonSession.maxAttempts)
        XCTAssertNotEqual(shown[1], "a", "ошибка не повторяется сразу")
        let r = s.result()
        XCTAssertEqual(r.unresolved.count, 1)
        XCTAssertEqual(r.graded, 4)
        XCTAssertEqual(r.correctFirstTry, 3)
        XCTAssertEqual(r.xp, 30 + XpRules.lessonBonus) // без бонуса за «без ошибок»
    }
    /// Курс без модулей: план и тест уровня не падают, уроков в плане нет.
    func testEmptyCourseDoesNotCrashPlanAndPlacement() {
        let course = Course(id: "empty", language: "rsl", title: "", modules: [], mock: true)
        let plan = PlanGenerator.build(profile: UserProfile(), course: course, availableLessonIds: [], completedLessonIds: [])
        XCTAssertNil(plan.nextLessonId)
        XCTAssertTrue(plan.focusModules.isEmpty)
        XCTAssertTrue(plan.startModule.lessons.isEmpty)
        let test = PlacementTest(course: course, lessons: [])
        XCTAssertTrue(test.isFinished)
        XCTAssertEqual(test.result(nowMs: 0).startModuleId, "")
    }

    /// Повтор «Выбери жест», где верного варианта нет среди вариантов (битый урок): задание остаётся как было.
    func testRetryChooseSignWithoutAnswerKeepsExercise() {
        let e = Exercise.chooseSign(.init(prompt: "А", options: [SignOption(signId: "letter_b", video: "b"), SignOption(signId: "letter_v", video: "v")],
                                          answerSignId: "letter_a", explanation: nil))
        var rng = KotlinRandom(seed: 1)
        XCTAssertEqual(AttemptOrder.retryVariant(e, previous: e, rng: &rng, wrongItemIds: nil), e)
    }
}
