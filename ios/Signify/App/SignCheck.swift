import CoreVideo
import Foundation
import RecognitionAPI
import SignifyCore

/// Адаптер между камерой урока и распознавателем Алихана (перенос Android SignCheck.kt).
/// Экран урока знает только SignCheck и CheckResult; распознаватель выбирается в RecognizerProvider.
final class SignCheck {
    private let recognizer: SignRecognizer
    private let lock = NSLock()
    private var active = false

    init(_ recognizer: SignRecognizer) { self.recognizer = recognizer }

    func start(_ signId: String) {
        lock.lock(); defer { lock.unlock() }
        recognizer.start(targetSignId: signId)
        active = true
    }

    /// Кадр с камеры (поток камеры): прямой (portrait), без зеркала. Возвращает результат, когда распознаватель решил.
    func onFrame(_ pixels: CVPixelBuffer, timestampMs: Int64) -> CheckResult? {
        lock.lock(); defer { lock.unlock() }
        guard active else { return nil }
        recognizer.submit(FrameInput(timestampMs: timestampMs, pixels: pixels, rotationDegrees: 0, mirrored: false))
        guard let r = recognizer.result() else { return nil }
        stopLocked()
        return Self.toCheckResult(r)
    }

    func stop() {
        lock.lock(); defer { lock.unlock() }
        stopLocked()
    }

    private func stopLocked() {
        if active { recognizer.stop() }
        active = false
    }

    /// SignResult (контракт) → CheckResult (логика обучения).
    static func toCheckResult(_ r: SignResult) -> CheckResult {
        CheckResult(recognized: r.passed, confidence: min(max(r.score, 0), 1), hints: r.hint.map { [$0] } ?? [])
    }
}
