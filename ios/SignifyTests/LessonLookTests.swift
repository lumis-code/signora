import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// Что видит ученик в уроке: барс на итоге (Н1) и заглушка видео слова (Н3).
final class LessonLookTests: XCTestCase {
    private func makeEnv() -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        return AppEnvironment(content: content, store: InMemoryJournalStore(), profileStore: ProfileStore(kv: MemoryKeyValueStore()),
                              recognizer: RecognizerProvider.create())
    }

    /// Как ResultScreen на Android: без ошибок — «в восторге», с ошибками — радуется.
    func testResultMascotPoseMatchesAndroid() {
        XCTAssertEqual(MascotPose.forResult(graded: 6, mistakes: 0), .mindBlown, "урок без ошибок")
        XCTAssertEqual(MascotPose.forResult(graded: 6, mistakes: 1), .cheer, "одна ошибка")
        XCTAssertEqual(MascotPose.forResult(graded: 6, mistakes: 6), .cheer, "все ответы с ошибкой")
        // Крайний случай: проверенных ответов не было (только тренировка). На Android perfect = graded > 0 && нет ошибок,
        // значит здесь Cheer, а не MindBlown.
        XCTAssertEqual(MascotPose.forResult(graded: 0, mistakes: 0), .cheer)
        XCTAssertEqual(MascotPose.forResult(graded: 1, mistakes: 0), .mindBlown, "один проверенный ответ, верный")
    }

    /// Итог настоящего урока, пройденного без ошибок (режим скриншотов), — барс в восторге.
    func testPerfectLessonResultShowsDelightedMascot() {
        let flow = makeEnv().lessonFlow(ChapterGate.gateLevel)
        LessonPreviewStop.result.apply(to: flow)
        guard case .finished(let f) = flow.state else { return XCTFail("нет итога: \(flow.state)") }
        XCTAssertGreaterThan(f.result.graded, 0, "в уровне алфавита есть проверяемые вопросы")
        XCTAssertTrue(f.result.mistakes.isEmpty, "режим скриншотов отвечает без ошибок")
        XCTAssertEqual(MascotPose.forResult(graded: f.result.graded, mistakes: f.result.mistakes.count), .mindBlown)
    }

    /// Слово без видео: та же заглушка, что у букв, с подписью из строк Android.
    func testWordWithoutVideoShowsPlaceholderCaption() throws {
        let shown = GestureVideoArea.shownVideo(nil)
        XCTAssertEqual(shown, LetterMaterials.placeholder)
        let key = try XCTUnwrap(SignVideo.captionKey(shown))
        XCTAssertEqual(L10n(locale: .ru)(key), "Обучающее видео скоро появится")
        XCTAssertEqual(L10n(locale: .en)(key), "Learning video coming soon")
    }

    /// Крайний случай: настоящее видео показываем как есть, без подписи «скоро появится».
    func testRealVideoHasNoPlaceholderCaption() {
        XCTAssertEqual(GestureVideoArea.shownVideo("words/privet.mp4"), "words/privet.mp4")
        XCTAssertNil(SignVideo.captionKey("words/privet.mp4"))
    }

    /// Задание word_intro из скриншота: у слов главы 2 видео пока нет, значит будет подпись.
    func testWordIntroInContentUsesPlaceholder() throws {
        let env = makeEnv()
        let id = try XCTUnwrap(env.previewLessonId(exerciseType: "word_intro"))
        let flow = env.lessonFlow(id)
        LessonPreviewStop(exerciseType: "word_intro").apply(to: flow)
        guard case .playing(let p) = flow.state, case .wordIntro(let e) = p.exercise else { return XCTFail("нет word_intro: \(flow.state)") }
        XCTAssertNotNil(SignVideo.captionKey(GestureVideoArea.shownVideo(e.card.video)))
    }
}
