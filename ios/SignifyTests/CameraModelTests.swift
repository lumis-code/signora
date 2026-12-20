import AVFoundation
import CoreVideo
import RecognitionAPI
import RecognitionCore
import SignifyCore
import XCTest
@testable import Signify

/// Подделка камеры: считает запуски и остановки, кадров не даёт.
private final class FakeRunner: CameraRunner {
    let session = AVCaptureSession()
    var runs = 0
    var halts = 0
    var detaches = 0
    func run(delegate: AVCaptureVideoDataOutputSampleBufferDelegate, done: @escaping (Bool) -> Void) {
        runs += 1
        done(true)
    }
    func halt() { halts += 1 }
    func detachDelegate() { detaches += 1 }
}

/// Н4: одна камера на урок. Два задания с камерой подряд не создают вторую сессию и не останавливают камеру.
final class CameraModelTests: XCTestCase {
    private var runner: FakeRunner!
    private var scheduled: [DispatchWorkItem] = []

    private func model() -> CameraModel {
        runner = FakeRunner()
        scheduled = []
        return CameraModel(runner: runner, authorization: { .authorized }, schedule: { [unowned self] _, work in scheduled.append(work) })
    }

    func testTwoCameraTasksInARowShareOneRunningSession() {
        let camera = model()
        let session = camera.session
        camera.attach()                       // задание 1 с камерой
        XCTAssertEqual(camera.status, .streaming)
        camera.attach()                       // задание 2 появилось (переход)…
        camera.detach()                       // …задание 1 ушло
        XCTAssertTrue(camera.session === session, "та же сессия")
        XCTAssertEqual(runner.runs, 1, "камера запущена один раз")
        XCTAssertEqual(runner.halts, 0, "между заданиями камера не останавливалась")
        XCTAssertTrue(scheduled.isEmpty)
        XCTAssertEqual(camera.status, .streaming)
    }

    func testOldTaskLeavesBeforeNewOneAppears() {
        let camera = model()
        camera.attach()
        camera.detach()                       // старое задание ушло раньше, чем появилось новое
        XCTAssertEqual(scheduled.count, 1, "остановка отложена")
        camera.attach()                       // новое появилось до срока
        scheduled.forEach { $0.perform() }    // срок прошёл, но остановка отменена
        XCTAssertEqual(runner.runs, 1)
        XCTAssertEqual(runner.halts, 0)
        XCTAssertEqual(camera.status, .streaming)
    }

    func testCameraStopsWhenNoCameraTaskIsLeftAndOnLessonClose() {
        let camera = model()
        camera.attach()
        camera.detach()
        scheduled.forEach { $0.perform() }    // следующего задания с камерой нет
        XCTAssertEqual(runner.halts, 1)
        XCTAssertFalse(camera.running)
        camera.attach()                       // позже снова камера — та же сессия запускается снова
        XCTAssertEqual(runner.runs, 2)
        camera.shutdown()                     // урок закрыт: сразу
        XCTAssertEqual(runner.halts, 2)
        XCTAssertEqual(camera.users, 0)
        XCTAssertEqual(runner.detaches, 1, "получатель кадров отцеплен: нет цикла ссылок вывод камеры → CameraModel")
    }

    func testWithoutPermissionCameraDoesNotRun() {
        runner = FakeRunner()
        let camera = CameraModel(runner: runner, authorization: { .denied }, schedule: { _, _ in })
        camera.attach()
        XCTAssertEqual(camera.status, .noPermission(blocked: true))
        XCTAssertEqual(runner.runs, 0)
    }

    /// Камера, у которой разрешение ещё не спрашивали; ответ на вопрос тест даёт сам.
    private func askingModel() -> (CameraModel, (Bool) -> Void) {
        runner = FakeRunner()
        var answer: ((Bool) -> Void)?
        let camera = CameraModel(runner: runner, authorization: { .notDetermined }, schedule: { _, _ in },
                                 requestPermission: { answer = $0 })
        camera.attach()
        XCTAssertEqual(camera.status, .noPermission(blocked: false))
        camera.requestAccess()
        return (camera, { granted in answer?(granted) })
    }

    /// Ответ системы приходит в главный поток асинхронно: ждём, пока он обработан.
    private func drainMain() {
        let done = expectation(description: "главный поток")
        DispatchQueue.main.async { done.fulfill() }
        wait(for: [done], timeout: 2)
    }

    func testAllowedCameraStartsWhileWindowIsShown() {
        let (camera, answer) = askingModel()
        answer(true)
        drainMain()
        XCTAssertEqual(runner.runs, 1)
        XCTAssertEqual(camera.status, .streaming)
    }

    /// Б4: пока ученик отвечал на вопрос, окно камеры ушло (урок закрыт) — камера не включается.
    func testAllowedAfterWindowLeftDoesNotStartCamera() {
        let (camera, answer) = askingModel()
        camera.shutdown()
        answer(true)
        drainMain()
        XCTAssertEqual(runner.runs, 0, "камера не включилась без окна")
        XCTAssertFalse(camera.running)
    }

    func testDeniedShowsSettingsHint() {
        let (camera, answer) = askingModel()
        answer(false)
        drainMain()
        XCTAssertEqual(camera.status, .noPermission(blocked: true))
        XCTAssertEqual(runner.runs, 0)
    }
}

/// Распознаватель-подделка: не засчитывает (как таймаут) и говорит, что рук в кадре нет или есть.
private final class FailingRecognizer: SignRecognizer, FrameQualityReporting {
    var hands = false
    var frames = 0
    var starts = 0
    func start(targetSignId: String) { starts += 1; frames = 0 }
    func submit(_ frame: FrameInput) { frames += 1 }
    func result() -> SignResult? { frames >= 10 ? SignResult(score: 0.1, passed: false, hint: "Похоже на «Б».") : nil }
    func stop() {}
    func lastFrameQuality() -> FrameQuality? { FrameQuality(hands: hands, pose: true, handCut: false, poseRequired: false) }
}

/// Распознаватель, у которого модель жеста не загрузилась: сам не засчитывает, сообщает о сбое.
private final class UnavailableRecognizer: SignRecognizer, ModelAvailabilityReporting {
    var active = false
    var stops = 0
    func start(targetSignId: String) { active = true }
    func submit(_ frame: FrameInput) {}
    func result() -> SignResult? { nil }
    func stop() { active = false; stops += 1 }
    func modelUnavailable() -> Bool { active }
}

/// Распознаватель, который «грузит модели» в submit, пока тест не отпустит.
private final class SlowRecognizer: SignRecognizer {
    let entered = DispatchSemaphore(value: 0)
    let release = DispatchSemaphore(value: 0)
    var stops = 0
    func start(targetSignId: String) {}
    func submit(_ frame: FrameInput) { entered.signal(); release.wait() }
    func result() -> SignResult? { SignResult(score: 1, passed: true) }
    func stop() { stops += 1 }
}

/// Распознаватель-счётчик: сколько раз его запускали и останавливали (вызовы из разных потоков).
private final class CountingRecognizer: SignRecognizer {
    private let lock = NSLock()
    private var startCount = 0
    private var stopCount = 0
    var starts: Int { lock.lock(); defer { lock.unlock() }; return startCount }
    var stops: Int { lock.lock(); defer { lock.unlock() }; return stopCount }
    func start(targetSignId: String) { lock.lock(); startCount += 1; lock.unlock() }
    func submit(_ frame: FrameInput) {}
    func result() -> SignResult? { nil }
    func stop() { lock.lock(); stopCount += 1; lock.unlock() }
}

/// Сколько раз выгружали модели (выгрузка идёт в фоновой очереди SignCheck).
private final class ReleaseCounter {
    private let lock = NSLock()
    private var count = 0
    var value: Int { lock.lock(); defer { lock.unlock() }; return count }
    func add(_: SignRecognizer) { lock.lock(); count += 1; lock.unlock() }
}

/// А12: модели распознавания выгружаются, когда проверки нет (урок закрыт, фон, мало памяти).
final class SignCheckReleaseTests: XCTestCase {
    private func frame() throws -> CVPixelBuffer {
        var pb: CVPixelBuffer?
        XCTAssertEqual(CVPixelBufferCreate(nil, 8, 8, kCVPixelFormatType_32BGRA, nil, &pb), kCVReturnSuccess)
        return try XCTUnwrap(pb)
    }

    func testReleaseWithoutCheckUnloadsOnce() {
        let released = ReleaseCounter()
        let check = SignCheck(CountingRecognizer(), release: released.add)
        check.releaseModels()
        check.waitForCleanup()
        XCTAssertEqual(released.value, 1)
    }

    func testReleaseDuringCheckKeepsModels() throws {
        let rec = CountingRecognizer()
        let released = ReleaseCounter()
        let check = SignCheck(rec, release: released.add)
        check.start("letter_a")
        _ = check.onFrame(try frame(), timestampMs: 0)
        check.releaseModels()
        check.waitForCleanup()
        XCTAssertEqual(released.value, 0, "идёт проверка — модели не трогаем")
        XCTAssertEqual(rec.stops, 0, "проверка не оборвана")
    }

    /// Поток камеры грузит модели внутри submit: выгрузка ждёт его выхода и не блокирует вызывающего.
    func testReleaseWaitsForSlowSubmit() throws {
        let rec = SlowRecognizer()
        let released = ReleaseCounter()
        let check = SignCheck(rec, release: released.add)
        let pixels = try frame()
        check.start("letter_a")
        let done = expectation(description: "кадр обработан")
        DispatchQueue.global().async {
            _ = check.onFrame(pixels, timestampMs: 0)
            done.fulfill()
        }
        XCTAssertEqual(rec.entered.wait(timeout: .now() + 5), .success, "поток камеры вошёл в submit")
        let t = Date()
        check.stop()
        check.releaseModels()
        XCTAssertLessThan(Date().timeIntervalSince(t), 0.5, "выгрузка не ждёт submit")
        Thread.sleep(forTimeInterval: 0.2)
        XCTAssertEqual(released.value, 0, "пока поток камеры в submit, модели не выгружаются")
        rec.release.signal()
        wait(for: [done], timeout: 5)
        check.waitForCleanup()
        XCTAssertEqual(released.value, 1, "выгружены после выхода из submit")
        XCTAssertEqual(rec.stops, 1)
    }

    /// После выгрузки следующая проверка снова запускает распознаватель (он загрузит модели заново).
    func testCheckAfterReleaseStartsRecognizerAgain() throws {
        let rec = CountingRecognizer()
        let released = ReleaseCounter()
        let check = SignCheck(rec, release: released.add)
        let pixels = try frame()
        check.start("letter_a")
        _ = check.onFrame(pixels, timestampMs: 0)
        XCTAssertEqual(rec.starts, 1)
        check.stop()
        check.releaseModels()
        check.waitForCleanup()
        XCTAssertEqual(released.value, 1)
        check.start("letter_b")
        _ = check.onFrame(pixels, timestampMs: 33)
        XCTAssertEqual(rec.starts, 2, "распознаватель запущен снова")
    }
}

/// Б7: подсказка по кадру и «плохой кадр не тратит попытку».
final class SignCheckAdviceTests: XCTestCase {
    private func pixels(_ value: UInt8) throws -> CVPixelBuffer {
        var pb: CVPixelBuffer?
        XCTAssertEqual(CVPixelBufferCreate(nil, 8, 8, kCVPixelFormatType_32BGRA, nil, &pb), kCVReturnSuccess)
        let buffer = try XCTUnwrap(pb)
        CVPixelBufferLockBaseAddress(buffer, [])
        memset(CVPixelBufferGetBaseAddress(buffer), Int32(value), CVPixelBufferGetDataSize(buffer))
        CVPixelBufferUnlockBaseAddress(buffer, [])
        return buffer
    }

    func testNoHandsFailureDoesNotSpendAttempt() throws {
        let rec = FailingRecognizer()
        let check = SignCheck(rec)
        let frame = try pixels(200)
        check.start("letter_a")
        for i in 0..<30 { XCTAssertNil(check.onFrame(frame, timestampMs: Int64(i * 33)), "без рук неудача не засчитывается") }
        XCTAssertGreaterThan(rec.starts, 1, "проверка начата заново")
        XCTAssertEqual(check.advice.hint, .showHands)
        XCTAssertTrue(check.advice.restartedForBadFrame)
    }

    func testRealMistakeWithGoodFrameIsCounted() throws {
        let rec = FailingRecognizer()
        rec.hands = true
        let check = SignCheck(rec)
        let frame = try pixels(200)
        check.start("letter_a")
        var result: CheckResult?
        for i in 0..<10 { result = check.onFrame(frame, timestampMs: Int64(i * 33))?.checkResult ?? result }
        let r = try XCTUnwrap(result, "кадр хороший — неудача засчитана")
        XCTAssertFalse(r.recognized)
        XCTAssertNil(check.advice.hint)
    }

    /// Модель не загрузилась: итог — «проверить нечем», а не «засчитано»; распознаватель остановлен.
    func testModelNotLoadedGivesAiUnavailableNotPass() throws {
        let rec = UnavailableRecognizer()
        let check = SignCheck(rec)
        let frame = try pixels(200)
        check.start("letter_a")
        XCTAssertEqual(check.onFrame(frame, timestampMs: 0), .aiUnavailable)
        XCTAssertEqual(rec.stops, 1, "распознаватель остановлен")
        for i in 1..<40 { XCTAssertNil(check.onFrame(frame, timestampMs: Int64(i * 33)), "после итога кадры не проверяются") }
    }

    /// stop() из главного потока не ждёт, пока поток камеры грузит модели внутри submit.
    func testStopDoesNotWaitForSlowSubmit() throws {
        let rec = SlowRecognizer()
        let check = SignCheck(rec)
        let frame = try pixels(200)
        check.start("letter_a")
        let done = expectation(description: "кадр обработан")
        var outcome: SignCheck.Outcome?
        DispatchQueue.global().async {
            outcome = check.onFrame(frame, timestampMs: 0)
            done.fulfill()
        }
        XCTAssertEqual(rec.entered.wait(timeout: .now() + 5), .success, "поток камеры вошёл в submit")
        let t = Date()
        check.stop()
        XCTAssertLessThan(Date().timeIntervalSince(t), 0.5, "stop не ждёт submit")
        rec.release.signal()
        wait(for: [done], timeout: 5)
        XCTAssertNil(outcome, "итог остановленной проверки не засчитывается")
        XCTAssertEqual(rec.stops, 1, "распознаватель остановлен после выхода из submit")
    }

    func testDarkFrameAsksForLightEvenBeforeCheck() throws {
        let check = SignCheck(FakeSignRecognizer())
        let dark = try pixels(8)
        for i in 0..<10 { _ = check.onFrame(dark, timestampMs: Int64(i * 300)) }
        XCTAssertEqual(check.advice.hint, .moreLight)
    }

    func testEveryHintHasTextInBothLanguages() {
        for locale in [AppLocale.ru, .en] {
            let strings = L10n(locale: locale)
            for hint in CameraHint.allCases { XCTAssertNotEqual(strings(hint.stringKey), hint.stringKey, "\(locale) \(hint)") }
            XCTAssertNotEqual(strings("camera_hint_not_counted"), "camera_hint_not_counted")
        }
    }
}
