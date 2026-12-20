// ОБЩИЙ КОНТРАКТ. Менять только с согласия Ассема и Алихана.
// Описание: docs/contracts/sign-recognizer-swift.md (Swift-копия Android-контракта).
// СТАТУС: одобрен Ассемом и Алиханом (2026-12-04).

#if canImport(CoreVideo)
import CoreVideo
/// Кадр камеры: CVPixelBuffer (BGRA) от AVCaptureVideoDataOutput, без копирования.
public typealias FramePixels = CVPixelBuffer
#else
/// На Linux и Windows (тесты логики без Mac): простые байты RGBA.
public struct FramePixels: Sendable {
    public let width: Int
    public let height: Int
    public let rgba: [UInt8]
    public init(width: Int, height: Int, rgba: [UInt8]) { self.width = width; self.height = height; self.rgba = rgba }
}
#endif

/// Один кадр с камеры.
public struct FrameInput {
    public let timestampMs: Int64
    public let pixels: FramePixels
    /// На сколько градусов по часовой стрелке повернуть кадр, чтобы человек стоял прямо (0, 90, 180, 270).
    public let rotationDegrees: Int
    /// Кадр с фронтальной камеры. Приложение кадр не отражает: распознаватель решает сам.
    public let mirrored: Bool

    public init(timestampMs: Int64, pixels: FramePixels, rotationDegrees: Int = 0, mirrored: Bool = false) {
        self.timestampMs = timestampMs; self.pixels = pixels; self.rotationDegrees = rotationDegrees; self.mirrored = mirrored
    }
}

/// Итог проверки жеста. score от 0 до 1, hint: подсказка ученику на русском.
public struct SignResult: Equatable, Sendable {
    public let score: Float
    public let passed: Bool
    public let hint: String?
    public init(score: Float, passed: Bool, hint: String? = nil) { self.score = score; self.passed = passed; self.hint = hint }
}

/// Проверяет, показал ли ученик нужный жест.
public protocol SignRecognizer: AnyObject {
    /// Начать проверку жеста с этим signId (из content/signs.csv).
    func start(targetSignId: String)
    /// Передать очередной кадр с камеры.
    func submit(_ frame: FrameInput)
    /// Результат или nil, пока решение не принято.
    func result() -> SignResult?
    /// Закончить проверку и освободить ресурсы.
    func stop()
}

/// Заглушка: засчитывает любой жест после 30 кадров (как на Android).
/// Приложение знает, что это заглушка, и НЕ показывает «верно» как проверку ИИ.
public final class FakeSignRecognizer: SignRecognizer {
    private let framesToPass: Int
    private var frames = 0
    private var active = false

    public init(framesToPass: Int = 30) { self.framesToPass = framesToPass }

    public func start(targetSignId: String) { frames = 0; active = true }
    public func submit(_ frame: FrameInput) { if active { frames += 1 } }
    public func result() -> SignResult? { active && frames >= framesToPass ? SignResult(score: 1, passed: true) : nil }
    public func stop() { active = false }
}
