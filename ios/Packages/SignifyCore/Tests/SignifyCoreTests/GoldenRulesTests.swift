import Foundation
import XCTest
@testable import SignifyCore

/// Сверка правил серии, заморозки, магазина, XP за повтор, достижений, плана и теста уровня с Android.
final class GoldenRulesTests: XCTestCase {
    private var g: J!
    override func setUpWithError() throws { g = try Repo.golden("rules.json") }

    private func day(_ s: String) -> LocalDate { LocalDate.parse(s)! }
    private func zone(_ id: String) -> TimeZone { TimeZone(identifier: id)! }

    func testStreakMinutesAndDays() {
        let runSets = g["runSets"].array.map { $0.array.map { Int64($0.int!) } }
        XCTAssertFalse(g["streak"].array.isEmpty)
        for c in g["streak"].array {
            let runs = runSets[c["runs"].int!]
            let z = zone(c["zone"].string!)
            let today = day(c["today"].string!)
            let frozen = Set(c["frozen"].strings.map(day))
            let lrs = runs.enumerated().map { k, t in LessonRun(lessonId: "l\(k)", language: "rsl", startedAtMs: t - Int64(k + 1) * 61_000, finishedAtMs: t, xp: 10, correctFirstTry: 1, graded: 1) }
            let label = "\(c)"
            XCTAssertEqual(ProgressMath.streakDays(runFinishTimes: runs, today: today, zone: z, frozenDays: frozen), c["streak"].int, label)
            XCTAssertEqual(ProgressMath.todayMinutes(lrs, today: today, zone: z), c["minutes"].int, label)
            XCTAssertEqual(runs.map { ProgressMath.day($0, zone: z).description }, c["days"].strings, label)
            XCTAssertEqual(AchievementRules.longestStreak(activeDays: Set(runs.map { ProgressMath.day($0, zone: z) }), frozenDays: frozen), c["longest"].int, label)
        }
    }

    func testFreeze() {
        for c in g["freeze"].array {
            let plan = StreakFreezeRules.daysToFreeze(activeDays: Set(c["active"].strings.map(day)), frozenDays: Set(c["frozen"].strings.map(day)),
                                                      purchaseDays: c["bought"].strings.map(day), today: day(c["today"].string!))
            XCTAssertEqual(plan.map(\.description), c["plan"].strings, "\(c)")
        }
    }

    func testPurchase() {
        let wallets = [Wallet(), Wallet(earnedXp: 250), Wallet(earnedXp: 1000, spentXp: 600, freezes: 2), Wallet(earnedXp: 900, owned: ["frame_coral", "theme_cocoa"])]
        func kotlinName(_ c: PurchaseCheck) -> String {
            switch c {
            case .ok: "Ok"
            case .comingSoon: "ComingSoon"
            case .alreadyOwned: "AlreadyOwned"
            case .freezeLimit: "FreezeLimit"
            case .notEnoughXp(let m): "NotEnoughXp(missing=\(m))"
            case .unknownItem: "UnknownItem"
            }
        }
        XCTAssertEqual(g["purchase"].array.count, wallets.count * Shop.items.count)
        for c in g["purchase"].array {
            XCTAssertEqual(kotlinName(PurchaseRules.check(Shop.item(c["item"].string!), wallets[c["wallet"].int!])), c["check"].string, "\(c)")
        }
    }

    func testReplayXp() {
        let pasts: [[ReplayXp.PastRun]] = [[], [.init(lessonId: "alphabet-01", finishedAtMs: 1, xp: 40)], [.init(lessonId: "letter-a", finishedAtMs: 1, xp: 30)],
                                           [.init(lessonId: "alphabet-01~review", finishedAtMs: 1, xp: 0)]]
        for c in g["replay"].array {
            let a = ReplayXp.award(lessonId: c["id"].string!, earnedXp: c["xp"].int!, past: pasts[c["past"].int!], legacyIds: ["letter-a"])
            XCTAssertEqual(a.xp, c["award"].int, "\(c)")
            XCTAssertEqual(a.kind.rawValue, c["kind"].string, "\(c)")
        }
    }

    func testAchievements() {
        let base: Int64 = 1_764_720_000_000, h: Int64 = 3_600_000
        let runs = [
            RunRecord(lessonId: "alphabet-01", language: "rsl", startedAtMs: base, finishedAtMs: base + 5 * 60_000, xp: 60, correctFirstTry: 5, graded: 5),
            RunRecord(lessonId: "alphabet-01~review", language: "rsl", startedAtMs: base + h, finishedAtMs: base + h + 30_000, xp: 0, correctFirstTry: 1, graded: 1),
            RunRecord(lessonId: "letter-b", language: "rsl", startedAtMs: base - 24 * h, finishedAtMs: base - 24 * h + 11 * 60_000, xp: 30, correctFirstTry: 2, graded: 3),
            RunRecord(lessonId: "words-01", language: "rsl", startedAtMs: base - 48 * h, finishedAtMs: base - 48 * h + 2 * 60_000, xp: 120, correctFirstTry: 6, graded: 8),
            RunRecord(lessonId: "words-06", language: "rsl", startedAtMs: base - 72 * h, finishedAtMs: base - 72 * h + 60_000, xp: 80, correctFirstTry: 4, graded: 4),
            RunRecord(lessonId: "asl-1", language: "asl", startedAtMs: base, finishedAtMs: base + 60_000, xp: 500, correctFirstTry: 1, graded: 1),
        ]
        for c in g["achievements"].array {
            let st = AchievementRules.stats(runs: Array(runs.prefix(c["n"].int!)), frozenDays: [day("2025-11-30")],
                                            realLessonIds: ["alphabet-01", "alphabet-level-02", "words-01", "words-06"],
                                            verifiedLetters: ["alphabet-01": ["А", "Б"], "letter-b": ["Б"]], alphabetTotal: 33,
                                            dailyGoalMinutes: c["goal"].int!, zone: zone(c["zone"].string!),
                                            aliases: ["letter-b": "alphabet-01"], aiVerifiedLetters: ["В"])
            let actual: J = .obj(["lessonsCompleted": num(st.lessonsCompleted), "lettersLearned": num(st.lettersLearned), "alphabetTotal": num(st.alphabetTotal),
                                  "dailyGoalDays": num(st.dailyGoalDays), "bestStreak": num(st.bestStreak), "perfectLessons": num(st.perfectLessons),
                                  "reviewDays": num(st.reviewDays), "lessonXp": num(st.lessonXp), "wordsChapterDone": num(st.wordsChapterDone)])
            assertSame(c["stats"], actual, "stats \(c["zone"]) n=\(c["n"]) goal=\(c["goal"])")
            XCTAssertEqual(AchievementRules.newlyUnlocked(st, unlocked: ["first_steps"]).map(\.id), c["unlocked"].strings)
            XCTAssertEqual(AchievementCatalog.all.map { AchievementRules.progress($0, st) }, c["progress"].array.map { $0.int! })
        }
    }

    func testPlanAndChapterGate() throws {
        let lib = ContentLibrary(source: Repo.source)
        let course = try XCTUnwrap(lib.course(language: "rsl"))
        let available = Set(g["available"].strings)
        let completions = g["completions"].array.map { Set($0.strings) }
        let profiles = [UserProfile(), UserProfile(goal: .work, dailyGoal: .intense),
                        UserProfile(placement: PlacementResult(startModuleId: "alphabet", startLessonId: "alphabet-level-03", correct: 2, total: 4, takenAtMs: 0)),
                        UserProfile(goal: .communication, placement: PlacementResult(startModuleId: "first-words", startLessonId: nil, correct: 0, total: 1, takenAtMs: 0))]
        for c in g["plan"].array {
            let done = completions[c["completed"].int!]
            let plan = PlanGenerator.build(profile: profiles[c["profile"].int!], course: course, availableLessonIds: available, completedLessonIds: done)
            let label = "completed=\(c["completed"]) profile=\(c["profile"])"
            XCTAssertEqual(plan.nextLessonId, c["next"].string, label)
            XCTAssertEqual(plan.startModule.id, c["start"].string, label)
            XCTAssertEqual(plan.lessonsPerDay, c["perDay"].int, label)
            XCTAssertEqual(plan.focusModules.map(\.id), c["focus"].strings, label)
            XCTAssertEqual(ChapterGate.locked(course: course, completed: done).sorted(), c["locked"].strings, label)
            XCTAssertEqual(ChapterGate.justUnlocked(completed: done), c["justUnlocked"].bool, label)
        }
    }

    func testPlacement() throws {
        let cov = Set(RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                                  labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json")).keys)
        let lib = ContentLibrary(source: Repo.source, recognizable: { cov })
        let course = try XCTUnwrap(lib.course(language: "rsl"))
        let real = lib.realLessonIds().sorted().compactMap { try? ContentParser.parseLesson(Repo.text("content/lessons/\($0).json")) }
        let lessons = g["available"].strings.compactMap { lib.lesson(id: $0) } + real
        for c in g["placement"].array {
            let t = PlacementTest(course: course, lessons: lessons)
            for ch in c["answers"].string! { guard let it = t.current else { break }; t.answer(ch == "c" ? it.exercise.answer : "?") }
            let r = t.result(nowMs: 5)
            XCTAssertEqual(t.items.map(\.lessonId), c["items"].strings)
            XCTAssertEqual(r.startModuleId, c["module"].string, "\(c)")
            XCTAssertEqual(r.startLessonId, c["lesson"].string, "\(c)")
            XCTAssertEqual(r.correct, c["correct"].int)
            XCTAssertEqual(r.total, c["total"].int)
        }
    }
}
