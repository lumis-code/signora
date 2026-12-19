import XCTest
import RecognitionAPI
@testable import RecognitionCore

// Перенос recognition/src/test/.../RecognitionSessionTest.kt (Android) один к одному.

/// Подделка модели: отдаёт то, что вернёт замыкание.
private final class FakeClassifier: Classifier {
    let body: () -> [Float]
    init(_ body: @escaping () -> [Float]) { self.body = body }
    func predict(_ window: [[Float]]) -> [Float] { body() }
}

final class RecognitionSessionTests: XCTestCase {
    private let classes = ["А", "Б", "Т", "no_event"]

    /// Кадр с позой (плечи на месте) и одной кистью у правого запястья.
    private func frameWithHand() -> RawFrame {
        var pose = (0..<(33 * 4)).map { $0 % 4 == 3 ? Float(1) : Float(0.5) }
        pose[11 * 4] = 0.6; pose[12 * 4] = 0.4
        pose[16 * 4] = 0.35; pose[16 * 4 + 1] = 0.6
        let hand: [Float] = (0..<63).map { i in
            i % 3 == 0 ? 0.35 + Float(i / 3) * 0.003 : (i % 3 == 1 ? 0.6 - Float(i / 3) * 0.004 : 0)
        }
        return RawFrame(hands: [RawHand(points: hand, label: "Right", score: 0.9)], pose: pose)
    }

    private let noHands = RawFrame(hands: [], pose: nil)

    private func session(_ threshold: Float = 0.3, _ config: SessionConfig = SessionConfig(),
                         _ body: @escaping () -> [Float]) -> RecognitionSession {
        RecognitionSession(targetIndex: 0, classes: classes, threshold: threshold,
                           classifier: FakeClassifier(body), config: config)
    }

    private func run(_ s: RecognitionSession, _ frame: RawFrame, _ seconds: Double, fps: Int = 30) {
        let n = Int(seconds * Double(fps))
        for i in 0..<n {
            s.onFrame(timestampMs: Int64(i) * 1000 / Int64(fps), frame: frame, aspect: 0.75)
            if s.result() != nil { return }
        }
    }

    func testPassesWhenTargetIsConfident() throws {
        let s = session { [0.8, 0.1, 0.05, 0.05] }
        run(s, frameWithHand(), 3)
        let r = try XCTUnwrap(s.result())
        XCTAssertTrue(r.passed)
        XCTAssertEqual(r.score, 0.8, accuracy: 1e-6)
    }

    func testOneConfidentWindowIsNotEnough() throws {
        var calls = 0
        // Каждая проверка = 2 вызова (кадр и зеркало). Уверенно только в первой проверке.
        let s = session(0.3, SessionConfig(timeoutMs: 2_000)) {
            calls += 1
            return calls <= 2 ? [0.9, 0, 0, 0.1] : [0.1, 0.8, 0, 0.1]
        }
        run(s, frameWithHand(), 3)
        XCTAssertFalse(try XCTUnwrap(s.result()).passed)
    }

    func testMirroredInputCountsForLeftHanders() throws {
        var call = 0
        let s = session {
            call += 1
            return call % 2 == 0 ? [0.7, 0.1, 0.1, 0.1] : [0.05, 0.85, 0.05, 0.05]
        }
        run(s, frameWithHand(), 3)
        XCTAssertTrue(try XCTUnwrap(s.result()).passed)
    }

    func testTimeoutSaysWhichLetterItLooksLike() throws {
        let s = session(0.3, SessionConfig(timeoutMs: 3_000)) { [0.05, 0.05, 0.85, 0.05] }
        run(s, frameWithHand(), 4)
        let r = try XCTUnwrap(s.result())
        XCTAssertFalse(r.passed)
        XCTAssertTrue(r.hint?.contains("«Т»") == true, r.hint ?? "nil")
    }

    func testTimeoutWithoutHandsAsksToRaiseHand() throws {
        var asked = false
        let s = session(0.3, SessionConfig(timeoutMs: 2_000)) { asked = true; return [1, 0, 0, 0] }
        run(s, noHands, 3)
        let r = try XCTUnwrap(s.result())
        XCTAssertFalse(asked, "без рук модель не спрашиваем")
        XCTAssertFalse(r.passed)
        XCTAssertTrue(r.hint?.contains("Руку") == true, r.hint ?? "nil")
    }

    func testWithoutShouldersModelIsNotAskedAndHintSaysMoveBack() throws {
        var asked = false
        let handOnly = RawFrame(hands: frameWithHand().hands, pose: nil) // рука крупно, плеч нет
        let s = session(0.3, SessionConfig(timeoutMs: 2_000)) { asked = true; return [1, 0, 0, 0] }
        run(s, handOnly, 3)
        let r = try XCTUnwrap(s.result())
        XCTAssertFalse(asked, "без плеч модель не спрашиваем")
        XCTAssertFalse(r.passed)
        XCTAssertTrue(r.hint?.contains("Отодвиньтесь") == true, r.hint ?? "nil")
    }

    func testPoseOptionalModelIsAskedWithoutShoulders() throws {
        let handOnly = RawFrame(hands: frameWithHand().hands, pose: nil)
        let s = session(0.3, SessionConfig(poseOptional: true)) { [0.8, 0.1, 0.05, 0.05] }
        run(s, handOnly, 3)
        XCTAssertTrue(try XCTUnwrap(s.result()).passed)
    }

    func testStaleFirstFrameDoesNotEatTheTimeout() throws {
        // Камера отдала первым кадр из буфера на 6 с старше остальных.
        let s = session { [0.1, 0.6, 0.2, 0.1] }
        s.onFrame(timestampMs: 0, frame: frameWithHand(), aspect: 0.75)
        for i in 0..<(5 * 30) { s.onFrame(timestampMs: 6_000 + Int64(i) * 1000 / 30, frame: frameWithHand(), aspect: 0.75) }
        XCTAssertNil(s.result(), "прошло 5 с показа, а не 11")
        for i in 150..<(11 * 30) { s.onFrame(timestampMs: 6_000 + Int64(i) * 1000 / 30, frame: frameWithHand(), aspect: 0.75) }
        XCTAssertFalse(try XCTUnwrap(s.result()).passed)
    }

    func testNoResultBeforeDecision() {
        let s = session { [0.1, 0.6, 0.2, 0.1] }
        run(s, frameWithHand(), 1)
        XCTAssertNil(s.result())
    }

    func testFallbackPassesAfter30Frames() throws {
        let f = FallbackSession()
        for _ in 0..<29 { f.onFrame() }
        XCTAssertNil(f.result())
        f.onFrame()
        XCTAssertTrue(try XCTUnwrap(f.result()).passed)
    }

    func testArgmaxTakesFirstOfEqual() {
        XCTAssertEqual(argmax([0.2, 0.5, 0.5, 0.1]), 1)
    }
}
