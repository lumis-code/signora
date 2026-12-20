import CoreVideo
import Foundation
import RecognitionAPI
import RecognitionCore
import SignifyCore

/// Адаптер между камерой урока и распознавателем Алихана (перенос Android SignCheck.kt).
/// Экран урока знает только SignCheck и CheckResult; распознаватель выбирается в RecognizerProvider.
///
/// Ещё SignCheck следит за кадром (Б7): яркость считает сам, кисти и плечи берёт у распознавателя
/// (FrameQualityReporting, если он умеет). По ним — подсказка в камере («Включи свет», «Покажи руки в кадре»,
/// «Отойди чуть дальше»). Если неудача пришла, когда кадр почти всю попытку был плохим, это не ошибка
/// ученика: попытка не тратится, проверка начинается заново.
final class SignCheck {
    /// Что показать в камере: подсказка по кадру и была ли попытка начата заново из-за плохого кадра.
    struct Advice: Equatable {
        var hint: CameraHint?
        var restartedForBadFrame = false
    }

    /// Как часто мерить яркость кадра (мс): чаще не нужно, свет меняется медленно.
    static let brightnessEveryMs: Int64 = 250

    private let recognizer: SignRecognizer
    private let lock = NSLock()
    private var active = false
    private var signId: String?
    private var advisor = FrameAdvisor()
    private var lastBrightnessMs: Int64?
    private var restarted = false

    init(_ recognizer: SignRecognizer) { self.recognizer = recognizer }

    func start(_ signId: String) {
        lock.lock(); defer { lock.unlock() }
        recognizer.start(targetSignId: signId)
        self.signId = signId
        advisor.resetAttempt()
        restarted = false
        active = true
    }

    /// Кадр с камеры (поток камеры): прямой (portrait), без зеркала. Возвращает результат, когда распознаватель решил.
    func onFrame(_ pixels: CVPixelBuffer, timestampMs: Int64) -> CheckResult? {
        lock.lock(); defer { lock.unlock() }
        let brightness = measureBrightness(pixels, timestampMs)
        guard active else {
            advisor.onFrame(timestampMs: timestampMs, brightness: brightness, quality: nil)
            return nil
        }
        recognizer.submit(FrameInput(timestampMs: timestampMs, pixels: pixels, rotationDegrees: 0, mirrored: false))
        advisor.onFrame(timestampMs: timestampMs, brightness: brightness,
                        quality: (recognizer as? FrameQualityReporting)?.lastFrameQuality())
        guard let r = recognizer.result() else { return nil }
        if !r.passed && advisor.attemptWasBadFrame, let signId {
            // Плохой кадр — не ошибка ученика: попытку не тратим, проверяем заново.
            recognizer.start(targetSignId: signId)
            advisor.resetAttempt()
            restarted = true
            return nil
        }
        stopLocked()
        return Self.toCheckResult(r)
    }

    /// Подсказка по последним кадрам (поток камеры или главный).
    var advice: Advice {
        lock.lock(); defer { lock.unlock() }
        return Advice(hint: advisor.hint, restartedForBadFrame: restarted)
    }

    func stop() {
        lock.lock(); defer { lock.unlock() }
        stopLocked()
    }

    private func stopLocked() {
        if active { recognizer.stop() }
        active = false
        signId = nil
        restarted = false
    }

    /// Средняя яркость кадра раз в brightnessEveryMs, иначе nil.
    private func measureBrightness(_ pixels: CVPixelBuffer, _ timestampMs: Int64) -> Float? {
        if let last = lastBrightnessMs, timestampMs - last < Self.brightnessEveryMs, timestampMs >= last { return nil }
        guard CVPixelBufferGetPixelFormatType(pixels) == kCVPixelFormatType_32BGRA else { return nil }
        lastBrightnessMs = timestampMs
        CVPixelBufferLockBaseAddress(pixels, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pixels, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(pixels) else { return nil }
        return FrameBrightness.meanLuma(bgra: base, width: CVPixelBufferGetWidth(pixels), height: CVPixelBufferGetHeight(pixels),
                                        bytesPerRow: CVPixelBufferGetBytesPerRow(pixels))
    }

    /// SignResult (контракт) → CheckResult (логика обучения).
    static func toCheckResult(_ r: SignResult) -> CheckResult {
        CheckResult(recognized: r.passed, confidence: min(max(r.score, 0), 1), hints: r.hint.map { [$0] } ?? [])
    }
}
