import Foundation
import XCTest
import SignifyCore
@testable import SignifyData

/// Прохождение уроков целиком, как на экране: XP, сохранение, повтор, глава 2, ошибки, достижения.
/// Распознавателя нет (как сейчас на iOS): камера — «Я потренировался».
final class LessonFlowTests: XCTestCase {
    private var tmp: URL!
    override func setUpWithError() throws {
        tmp = FileManager.default.temporaryDirectory.appendingPathComponent("signify-flow-\(UUID().uuidString)")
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

    private let t0: Int64 = 1_796_274_000_000
    private func clock(_ ms: Int64) -> AppClock { AppClock(now: { ms }, zone: { TimeZone(identifier: "Asia/Oral")! }) }

    /// Контент как в приложении: модель алфавита знает буквы (решение 2026-12-03), проверка ИИ выключена.
    private lazy var content: ContentLibrary = {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let csv = (try? String(contentsOf: root.appendingPathComponent("content/signs.csv"), encoding: .utf8)) ?? ""
        let labels = (try? String(contentsOf: root.appendingPathComponent("recognition/src/main/assets/models/alphabet_v2.labels.json"), encoding: .utf8)) ?? ""
        let coverage = Set(RecognitionCoverage.compute(signsCsv: csv, labelsJson: labels).keys)
        return ContentLibrary(source: DirectoryContentSource(roots: ["lessons": root.appendingPathComponent("content/lessons"),
                                                                    "vocabulary": root.appendingPathComponent("content/vocabulary"),
                                                                    "mock": root.appendingPathComponent("app/src/main/assets/mock")]),
                              recognizable: { coverage })
    }()

    private func correct(_ e: Exercise) -> Answer {
        switch e {
        case .watchLearn, .letterIntro, .wordIntro, .materialPending: return .acknowledge
        case .recognize(let x): return .option(x.answer)
        case .chooseSign(let x): return .sign(x.answerSignId)
        case .recall: return .selfReport(true)
        case .practice(let x): return x.selfPractice ? .practiced : .skip
        case .matchPairs: return .items(wrongItemIds: [])
        case .quickRound: return .items(wrongItemIds: [])
        case .trueFalse(let x): return .yesNo(x.isMatch)
        case .conversation: return .dialog(mistakes: 0)
        }
    }

    private func wrong(_ e: Exercise) -> Answer? {
        switch e {
        case .recognize(let x): return .option(x.options.first { $0 != x.answer } ?? "?")
        case .trueFalse(let x): return .yesNo(!x.isMatch)
        default: return nil
        }
    }

    /// Пройти урок; `mistakes` — сколько первых вопросов ответить неверно.
    @discardableResult
    private func play(_ flow: LessonFlow, mistakes: Int = 0) -> LessonFlow.Finished {
        var left = mistakes
        var guardSteps = 0
        var sawCamera = false
        while case .playing(let p) = flow.state, guardSteps < 500 {
            guardSteps += 1
            if case .practice = p.exercise {
                sawCamera = true
                XCTAssertFalse(p.aiCheck, "проверка ИИ выключена")
            }
            if left > 0, let w = wrong(p.exercise) { left -= 1; flow.answer(w) } else { flow.answer(correct(p.exercise)) }
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
        _ = sawCamera
        guard case .finished(let f) = flow.state else { XCTFail("урок не закончился"); fatalError() }
        return f
    }

    private func flow(_ id: String, _ store: JournalStore, at ms: Int64, seed: Int64 = 1) -> LessonFlow {
        LessonFlow(lessonId: id, content: content, log: AttemptLog(store: store, clock: clock(ms)),
                   achievements: AchievementRepository(store: store, content: content, clock: clock(ms)),
                   aiConnected: false, seed: seed, clock: { ms })
    }

    func testFirstLevelGivesXpOpensChapter2AndSurvivesRestart() throws {
        let url = tmp.appendingPathComponent("journal.json")
        do {
            let store = fileStore(url)
            let f = play(flow("alphabet-01", store, at: t0))
            XCTAssertEqual(f.award?.kind, .first)
            XCTAssertGreaterThan(f.award?.xp ?? 0, 0)
            XCTAssertTrue(f.chapterUnlocked, "после «А, Б, В» открывается глава 2")
            XCTAssertTrue(f.newAchievements.contains { $0.id == "first_steps" })
            // В уроке уровня есть задания с камерой (тренировка).
            XCTAssertTrue(f.lesson.exercises.contains { $0.isPractice })
            // Файл пишется в фоне: перед «перезапуском» дожидаемся записи.
            store.flush()
        }
        // «Перезапуск»: новое хранилище из того же файла.
        let store = fileStore(url)
        let log = AttemptLog(store: store, clock: clock(t0))
        let summary = log.summary(language: "rsl", frozenDays: [])
        XCTAssertTrue(summary.completedLessonIds.contains("alphabet-01"))
        XCTAssertGreaterThan(summary.totalXp, 0)
        let overview = try XCTUnwrap(content.overview(profile: UserProfile(), summary: summary))
        let words = try XCTUnwrap(overview.modules.first { $0.id == ChapterGate.wordsModule })
        XCTAssertNotEqual(words.lessons.first?.status, .locked, "глава 2 открыта")
        XCTAssertEqual(words.lessons.dropFirst().first?.status, .locked, "уровни главы 2 по очереди")
        let alphabet = try XCTUnwrap(overview.modules.first { $0.id == ChapterGate.alphabetModule })
        XCTAssertEqual(alphabet.lessons.count, 11)
        XCTAssertEqual(alphabet.lessons.first?.status, .done)
        XCTAssertFalse(alphabet.lessons.contains { $0.status == .comingSoon || $0.status == .locked }, "все 11 уровней доступны")
        // Повтор пройденного уровня — 0 XP.
        let again = play(flow("alphabet-01", store, at: t0 + 3_600_000, seed: 7))
        XCTAssertEqual(again.award, ReplayXp.Award(xp: 0, kind: .replay))
        XCTAssertFalse(again.chapterUnlocked)
        XCTAssertEqual(EconomyRepository(store: store).wallet().earnedXp,
                       store.runs().reduce(0) { $0 + $1.xp } + store.achievements().reduce(0) { $0 + $1.xpReward })
    }

    func testChapter2LockedBeforeGateAndFirstWordsDoubleXp() throws {
        let store = InMemoryJournalStore()
        let before = try XCTUnwrap(content.overview(profile: UserProfile(), summary: AttemptLog(store: store).summary(language: "rsl", frozenDays: [])))
        XCTAssertTrue(before.modules.first { $0.id == ChapterGate.wordsModule }!.lessons.allSatisfy { $0.status == .locked })
        play(flow("alphabet-01", store, at: t0))
        let words = play(flow(ChapterGate.wordsFirstLevel, store, at: t0 + 600_000))
        XCTAssertEqual(words.xpMultiplier, 2)
        XCTAssertEqual(words.award?.xp, words.result.xp * 2)
    }

    func testMistakesComeBackAndReviewLesson() throws {
        let store = InMemoryJournalStore()
        let f = play(flow("alphabet-02", store, at: t0), mistakes: 2)
        XCTAssertGreaterThan(f.result.mistakes.count, 0)
        XCTAssertGreaterThan(f.result.mistakesCorrected, 0, "ошибки вернулись в конце урока и исправлены")
        let reviewFlow = flow("alphabet-02", store, at: t0 + 1)
        play(reviewFlow, mistakes: 1)
        // Повтор ошибок запускается с экрана итога.
        reviewFlow.reviewMistakes()
        guard case .playing(let p) = reviewFlow.state else { return XCTFail("повтор ошибок не начался") }
        XCTAssertTrue(p.lesson.id.hasSuffix(LessonResult.reviewSuffix))
        let r = play(reviewFlow)
        XCTAssertTrue(r.isReview)
        XCTAssertEqual(r.xpMultiplier, 1)
    }

    func testPracticeWithoutAiIsTrainingFiveXp() throws {
        let store = InMemoryJournalStore()
        let flow = flow("alphabet-03", store, at: t0)
        var checked = false
        while case .playing(let p) = flow.state {
            if case .practice(let x) = p.exercise, x.selfPractice, !checked {
                let before = p.xp
                flow.practiced()
                guard case .playing(let q) = flow.state, let g = q.grade else { return XCTFail() }
                XCTAssertTrue(g.unchecked)
                XCTAssertEqual(q.xp - before, XpRules.practiceUnchecked)
                checked = true
                flow.next()
                continue
            }
            flow.answer(correct(p.exercise))
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
        XCTAssertTrue(checked, "в уровне есть тренировка с камерой")
        XCTAssertFalse(store.attempts().filter { $0.exerciseType == LessonSession.practiceSelf }.isEmpty, "тренировка записана в журнал")
    }

    /// Б6: с моделью слов (как на Android) камера главы 2 проверяет слова ИИ. Распознаватель — как
    /// FakeSignRecognizer (засчитывает жест): «Я готов» → результат камеры → урок проходится до конца.
    /// Контент с покрытием моделей букв и слов (как в приложении с MediaPipe).
    private func wordsLibrary() throws -> ContentLibrary {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let csv = try String(contentsOf: root.appendingPathComponent("content/signs.csv"), encoding: .utf8)
        let labels = try ["alphabet_v2", "words_v2"].map {
            try String(contentsOf: root.appendingPathComponent("recognition/src/main/assets/models/\($0).labels.json"), encoding: .utf8)
        }
        let coverage = Set(RecognitionCoverage.computeAll(signsCsv: csv, labelsJsons: labels).keys)
        return ContentLibrary(source: DirectoryContentSource(roots: ["lessons": root.appendingPathComponent("content/lessons"),
                                                                    "vocabulary": root.appendingPathComponent("content/vocabulary"),
                                                                    "mock": root.appendingPathComponent("app/src/main/assets/mock")]),
                              recognizable: { coverage })
    }

    func testChapter2CameraWithWordsModelPassesWithFakeRecognizer() throws {
        let words = try wordsLibrary()
        let store = InMemoryJournalStore()
        let flow = LessonFlow(lessonId: ChapterGate.wordsFirstLevel, content: words, log: AttemptLog(store: store, clock: clock(t0)),
                              achievements: nil, aiConnected: true, seed: 1, clock: { self.t0 })
        var aiChecked = 0
        var steps = 0
        while case .playing(let p) = flow.state, steps < 500 {
            steps += 1
            if case .practice = p.exercise, p.grade == nil {
                XCTAssertTrue(p.aiCheck, "слово главы 2 проверяет модель слов")
                flow.startCheck()
                guard case .playing(let q) = flow.state else { return XCTFail() }
                XCTAssertTrue(q.checking)
                flow.cameraResult(CheckResult(recognized: true, confidence: 1))
                guard case .playing(let r) = flow.state, let g = r.grade else { return XCTFail("камера не дала оценку") }
                XCTAssertTrue(g.correct && g.aiChecked)
                aiChecked += 1
                flow.next()
                continue
            }
            flow.answer(correct(p.exercise))
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
        XCTAssertGreaterThan(aiChecked, 0, "в уроке главы 2 есть камера с проверкой")
        guard case .finished(let f) = flow.state else { return XCTFail("урок не закончился") }
        XCTAssertGreaterThan(f.result.xp, 0)
    }

    /// Модель не загрузилась: задание с камерой становится тренировкой, жест не считается проверенным ИИ.
    func testModelNotLoadedTurnsCameraIntoTrainingWithoutAi() throws {
        let words = try wordsLibrary()
        let store = InMemoryJournalStore()
        let flow = LessonFlow(lessonId: ChapterGate.wordsFirstLevel, content: words, log: AttemptLog(store: store, clock: clock(t0)),
                              achievements: nil, aiConnected: true, seed: 1, clock: { self.t0 })
        var switched = false
        var steps = 0
        while case .playing(let p) = flow.state, steps < 500 {
            steps += 1
            if case .practice = p.exercise, p.grade == nil {
                if !switched {
                    XCTAssertTrue(p.aiCheck)
                    flow.startCheck()
                    flow.aiUnavailable()
                    guard case .playing(let q) = flow.state else { return XCTFail() }
                    XCTAssertFalse(q.checking, "камера больше не ждёт жест")
                    XCTAssertFalse(q.aiCheck, "задание стало тренировкой")
                    XCTAssertNil(q.grade, "попытка не записана")
                    // Поздний результат камеры после переключения ничего не засчитывает.
                    flow.cameraResult(CheckResult(recognized: true, confidence: 1))
                    guard case .playing(let r) = flow.state else { return XCTFail() }
                    XCTAssertNil(r.grade)
                    switched = true
                } else {
                    XCTAssertFalse(p.aiCheck, "до конца урока без проверки ИИ")
                }
            }
            flow.answer(correct(p.exercise))
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
        XCTAssertTrue(switched, "в уроке главы 2 есть камера")
        guard case .finished(let f) = flow.state else { return XCTFail("урок не закончился") }
        XCTAssertTrue(f.result.aiVerifiedSignIds.isEmpty, "ничего не проверено ИИ")
        XCTAssertTrue(AttemptLog.aiVerified(store.attempts()).isEmpty)
    }

    func testUnknownLessonIsNotFound() {
        XCTAssertEqual(flow("nope", InMemoryJournalStore(), at: t0).state, .notFound(lessonId: "nope"))
    }
}
