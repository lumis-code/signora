import XCTest
@testable import RecognitionCore

/// Выбор подсказки в камере по флагам MediaPipe и яркости (Б7).
final class FrameAdviceTests: XCTestCase {
    private let good = FrameQuality(hands: true, pose: true, handCut: false, poseRequired: false)
    private let noHands = FrameQuality(hands: false, pose: true, handCut: false, poseRequired: false)
    private let cut = FrameQuality(hands: true, pose: false, handCut: true, poseRequired: false)

    /// `n` кадров по 33 мс начиная с `from`.
    private func feed(_ a: FrameAdvisor, _ q: FrameQuality?, brightness: Float? = 0.5, n: Int = 30, from: Int64 = 0) {
        for i in 0..<n { a.onFrame(timestampMs: from + Int64(i) * 33, brightness: brightness, quality: q) }
    }

    func testGoodFrameHasNoHint() {
        let a = FrameAdvisor()
        feed(a, good)
        XCTAssertNil(a.hint)
        XCTAssertFalse(a.attemptWasBadFrame)
    }

    func testNoHandsAsksToShowHands() {
        let a = FrameAdvisor()
        feed(a, noHands)
        XCTAssertEqual(a.hint, .showHands)
        XCTAssertTrue(a.attemptWasBadFrame)
    }

    func testHandAtEdgeAsksToStepBack() {
        let a = FrameAdvisor()
        feed(a, cut)
        XCTAssertEqual(a.hint, .stepBack)
    }

    func testNoShouldersAsksToStepBackOnlyIfModelNeedsThem() {
        let optional = FrameAdvisor()
        feed(optional, FrameQuality(hands: true, pose: false, handCut: false, poseRequired: false))
        XCTAssertNil(optional.hint, "модели плечи не нужны — кадр хороший")
        let required = FrameAdvisor()
        feed(required, FrameQuality(hands: true, pose: false, handCut: false, poseRequired: true))
        XCTAssertEqual(required.hint, .stepBack)
    }

    func testDarkFrameAsksForLightFirst() {
        let a = FrameAdvisor()
        feed(a, noHands, brightness: 0.05)
        XCTAssertEqual(a.hint, .moreLight, "в темноте рук и не видно: сначала свет")
    }

    func testLightHintWorksWithoutMediaPipeFlags() {
        // До «Я готов» MediaPipe кадры не разбирает: подсказка только про свет.
        let a = FrameAdvisor()
        feed(a, nil, brightness: 0.05)
        XCTAssertEqual(a.hint, .moreLight)
        let b = FrameAdvisor()
        feed(b, nil, brightness: 0.6)
        XCTAssertNil(b.hint)
        XCTAssertFalse(b.attemptWasBadFrame, "кадры без разбора попытку не портят")
    }

    func testFewBadFramesDoNotBlink() {
        // Рука пропала на 3 кадра из 30 — подсказку не показываем.
        let a = FrameAdvisor()
        feed(a, good, n: 27)
        feed(a, noHands, n: 3, from: 27 * 33)
        XCTAssertNil(a.hint)
        XCTAssertFalse(a.attemptWasBadFrame)
    }

    func testTooFewFramesGiveNoHandHint() {
        let a = FrameAdvisor()
        feed(a, noHands, n: 4)
        XCTAssertNil(a.hint, "меньше 5 кадров — рано судить")
    }

    func testHintFollowsRecentFramesAndAttemptResets() {
        let a = FrameAdvisor()
        feed(a, noHands)
        XCTAssertEqual(a.hint, .showHands)
        feed(a, good, n: 60, from: 2_000) // руки в кадре 2 секунды: старые кадры ушли из окна
        XCTAssertNil(a.hint)
        XCTAssertFalse(a.attemptWasBadFrame, "30 плохих из 90 — меньше половины")
        a.resetAttempt()
        XCTAssertFalse(a.attemptWasBadFrame)
        feed(a, noHands, n: 10, from: 5_000)
        XCTAssertTrue(a.attemptWasBadFrame)
    }

    func testQualityFlagsFromMediaPipeFrame() {
        func hand(_ x: Float) -> RawHand {
            RawHand(points: (0..<63).map { $0 % 3 == 0 ? x + Float($0 / 3) * 0.01 : ($0 % 3 == 1 ? 0.5 : 0) }, label: "Right", score: 0.9)
        }
        let pose = [Float](repeating: 0.5, count: 33 * 4)
        XCTAssertEqual(FrameQuality.of(RawFrame(hands: [hand(0.3)], pose: pose), poseRequired: true),
                       FrameQuality(hands: true, pose: true, handCut: false, poseRequired: true))
        XCTAssertEqual(FrameQuality.of(RawFrame(hands: [hand(0.9)], pose: nil), poseRequired: false),
                       FrameQuality(hands: true, pose: false, handCut: true, poseRequired: false), "кисть за правым краем")
        XCTAssertEqual(FrameQuality.of(RawFrame(hands: [], pose: nil), poseRequired: false),
                       FrameQuality(hands: false, pose: false, handCut: false, poseRequired: false))
    }

    func testBrightnessOfBgraPixels() {
        // 4×2 пикселя BGRA, в строке 20 байт (с выравниванием): чёрная и белая половины.
        var bytes = [UInt8](repeating: 0, count: 40)
        for y in 0..<2 { for x in 2..<4 { for c in 0..<4 { bytes[y * 20 + x * 4 + c] = 255 } } }
        let mean = bytes.withUnsafeBytes { FrameBrightness.meanLuma(bgra: $0.baseAddress!, width: 4, height: 2, bytesPerRow: 20) }
        XCTAssertEqual(mean, 0.5, accuracy: 1e-3)
        let dark = [UInt8](repeating: 10, count: 40)
        XCTAssertLessThan(dark.withUnsafeBytes { FrameBrightness.meanLuma(bgra: $0.baseAddress!, width: 4, height: 2, bytesPerRow: 20) }, 0.05)
    }
}
