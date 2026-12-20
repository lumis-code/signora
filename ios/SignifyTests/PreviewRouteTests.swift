import XCTest
import RecognitionCore
import SignifyCore
import SignifyData
@testable import Signify

/// Режим просмотра для скриншотов в CI: -route exercise:<тип>, feedback:<тип>, result, camerahint:<подсказка>.
/// Данные только в памяти, урок проходится настоящим движком.
final class PreviewRouteTests: XCTestCase {
    private func makeEnv() -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        return AppEnvironment(content: content, store: InMemoryJournalStore(), profileStore: ProfileStore(kv: MemoryKeyValueStore()),
                              recognizer: RecognizerProvider.create())
    }

    private func playing(_ flow: LessonFlow, file: StaticString = #filePath, line: UInt = #line) -> LessonFlow.Playing? {
        guard case .playing(let p) = flow.state else { XCTFail("урок не идёт: \(flow.state)", file: file, line: line); return nil }
        return p
    }

    /// Типы заданий, которые собирают уровни глав букв и слов: для каждого есть урок, и урок останавливается на нём.
    func testStopsOnEachExerciseType() throws {
        let env = makeEnv()
        for type in ["letter_intro", "recognize", "choose_sign", "practice", "match_pairs", "true_false", "quick_round", "word_intro"] {
            let id = try XCTUnwrap(env.previewLessonId(exerciseType: type), "нет урока с заданием \(type)")
            let flow = env.lessonFlow(id)
            LessonPreviewStop(exerciseType: type).apply(to: flow)
            let p = try XCTUnwrap(playing(flow), type)
            XCTAssertEqual(p.exercise.type, type)
            XCTAssertNil(p.grade, "\(type): ждём ответ ученика")
        }
    }

    func testFeedbackShowsWrongAnswer() throws {
        let env = makeEnv()
        let id = try XCTUnwrap(env.previewLessonId(exerciseType: "recognize"))
        let flow = env.lessonFlow(id)
        LessonPreviewStop(exerciseType: "recognize", wrongAnswer: true).apply(to: flow)
        let p = try XCTUnwrap(playing(flow))
        XCTAssertEqual(p.exercise.type, "recognize")
        let grade = try XCTUnwrap(p.grade, "панель ответа видна")
        XCTAssertFalse(grade.correct)
    }

    func testResultFinishesLessonAndRecordsIt() {
        let env = makeEnv()
        let flow = env.lessonFlow(ChapterGate.gateLevel)
        LessonPreviewStop.result.apply(to: flow)
        guard case .finished(let f) = flow.state else { return XCTFail("нет итога: \(flow.state)") }
        XCTAssertEqual(f.result.lessonId, ChapterGate.gateLevel)
        XCTAssertTrue(env.summary().completedLessonIds.contains(ChapterGate.gateLevel))
    }

    /// -route camerahint:… (Н6): каждая подсказка разбирается, «не засчитано» — с второй строкой.
    func testCameraHintRoutes() throws {
        XCTAssertEqual(CameraHintPreview(route: "camerahint:hands")?.advice, SignCheck.Advice(hint: .showHands))
        XCTAssertEqual(CameraHintPreview(route: "camerahint:light")?.advice, SignCheck.Advice(hint: .moreLight))
        XCTAssertEqual(CameraHintPreview(route: "camerahint:distance")?.advice, SignCheck.Advice(hint: .stepBack))
        let notCounted = try XCTUnwrap(CameraHintPreview(route: "camerahint:not_counted")?.advice)
        XCTAssertNotNil(notCounted.hint, "баннер виден только с подсказкой")
        XCTAssertTrue(notCounted.restartedForBadFrame)
        XCTAssertNotNil(makeEnv().previewLessonId(exerciseType: "practice"), "есть задание с камерой, где показать подсказку")
    }

    /// Крайний случай: неизвестная подсказка и чужие маршруты — не подсказка камеры.
    func testUnknownCameraHintRoute() {
        XCTAssertNil(CameraHintPreview(route: "camerahint:"))
        XCTAssertNil(CameraHintPreview(route: "camerahint:smile"))
        XCTAssertNil(CameraHintPreview(route: "exercise:practice"))
    }

    /// В режиме подсказки задание с камерой прокручивается к окну камеры (на SE с AX2 оно ниже края экрана).
    func testCameraHintPreviewScrollsToCamera() throws {
        let env = makeEnv()
        let id = try XCTUnwrap(env.previewLessonId(exerciseType: "practice"))
        let flow = env.lessonFlow(id)
        LessonPreviewStop(exerciseType: "practice").apply(to: flow)
        let p = try XCTUnwrap(playing(flow))
        let advice = try XCTUnwrap(CameraHintPreview(route: "camerahint:light")?.advice)
        XCTAssertEqual(CameraHintPreview.scrollTarget(previewAdvice: advice, exercise: p.exercise), CameraHintPreview.cameraWindowId)
        // Обычный урок (подсказки просмотра нет) не прокручивается.
        XCTAssertNil(CameraHintPreview.scrollTarget(previewAdvice: nil, exercise: p.exercise))
    }

    /// Крайний случай: подсказка просмотра есть, но задание без камеры — прокручивать некуда.
    func testCameraHintPreviewDoesNotScrollOtherExercises() throws {
        let env = makeEnv()
        let id = try XCTUnwrap(env.previewLessonId(exerciseType: "recognize"))
        let flow = env.lessonFlow(id)
        LessonPreviewStop(exerciseType: "recognize").apply(to: flow)
        let p = try XCTUnwrap(playing(flow))
        XCTAssertNil(CameraHintPreview.scrollTarget(previewAdvice: SignCheck.Advice(hint: .moreLight), exercise: p.exercise))
    }

    /// Камера просмотра идёт без настоящей камеры и сразу показывает подсказку.
    func testPreviewCameraStreamsWithHint() throws {
        let advice = try XCTUnwrap(CameraHintPreview(route: "camerahint:not_counted")?.advice)
        let camera = CameraModel.preview(advice)
        camera.attach()
        XCTAssertEqual(camera.status, .streaming)
        XCTAssertEqual(camera.advice, advice)
        camera.shutdown()
    }

    /// Крайний случай: такого типа задания нет — урок не выбирается, главная остаётся.
    func testUnknownTypeHasNoLesson() {
        XCTAssertNil(makeEnv().previewLessonId(exerciseType: "no_such_type"))
    }
}
