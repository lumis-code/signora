import XCTest
@testable import RecognitionAPI

final class FakeSignRecognizerTests: XCTestCase {
    #if canImport(CoreVideo)
    private func frame(_ t: Int64) -> FrameInput {
        var pb: CVPixelBuffer?
        CVPixelBufferCreate(nil, 2, 2, kCVPixelFormatType_32BGRA, nil, &pb)
        return FrameInput(timestampMs: t, pixels: pb!)
    }
    #else
    private func frame(_ t: Int64) -> FrameInput { FrameInput(timestampMs: t, pixels: FramePixels(width: 1, height: 1, rgba: [0, 0, 0, 255])) }
    #endif

    func testPassesAfterFramesOnlyWhileActive() {
        let r = FakeSignRecognizer(framesToPass: 3)
        r.submit(frame(0))
        XCTAssertNil(r.result(), "без start ничего не считается")
        r.start(targetSignId: "letter_a")
        (1...2).forEach { r.submit(frame(Int64($0))) }
        XCTAssertNil(r.result())
        r.submit(frame(3))
        XCTAssertEqual(r.result(), SignResult(score: 1, passed: true))
        r.stop()
        XCTAssertNil(r.result())
    }
}
