// Порт domain/check/CheckResult.kt: результат проверки жеста камерой для логики обучения.

public enum SignCriterion: String, CaseIterable, Hashable, Sendable {
    case handshape = "HANDSHAPE", location = "LOCATION", movement = "MOVEMENT", orientation = "ORIENTATION", nonManual = "NON_MANUAL"
}

public struct CheckResult: Equatable, Sendable {
    public var recognized: Bool
    public var confidence: Float
    public var criteria: [SignCriterion: Float]
    /// Подсказки ученику на русском, самая важная первой.
    public var hints: [String]

    public init(recognized: Bool, confidence: Float, criteria: [SignCriterion: Float] = [:], hints: [String] = []) {
        self.recognized = recognized; self.confidence = confidence; self.criteria = criteria; self.hints = hints
    }

    /// Самый слабый параметр.
    public var weakest: SignCriterion? { criteria.min { $0.value < $1.value }?.key }
}
