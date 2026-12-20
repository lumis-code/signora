import Foundation
import RecognitionAPI

// Перенос 1:1 из Android recognition/.../RecognitionSession.kt: окно кадров, проверка моделью,
// решение «засчитано / нет» и подсказка на русском. Без iOS: проверяется на Linux.

/// Модель: окно [кадр][204] -> вероятности классов. На телефоне это TFLite, в тестах подделка.
public protocol Classifier: AnyObject {
    func predict(_ window: [[Float]]) -> [Float]
}

/// Настройки решения. Значения по умолчанию — как на Android.
public struct SessionConfig: Equatable, Sendable {
    /// Сколько последних миллисекунд кадров смотрит модель (жест в Bukva длится ~1.5 с).
    public var windowMs: Int64 = 1600
    /// Как часто спрашивать модель.
    public var evalEveryMs: Int64 = 200
    /// Минимум кадров с рукой в окне, чтобы спрашивать модель.
    public var minHandFrames = 4
    /// Минимум кадров с позой (плечами) в окне.
    public var minPoseFrames = 3
    /// Модель умеет работать без плеч (labels.json: pose_optional): тогда позу не требуем.
    public var poseOptional = false
    /// Сколько проверок подряд score должен быть >= порога.
    public var passStreak = 2
    /// Через сколько миллисекунд без успеха вернуть passed=false.
    public var timeoutMs: Int64 = 10_000
    /// Перерыв между кадрами длиннее этого в таймаут не засчитывается (старый кадр из буфера камеры).
    public var maxFrameGapMs: Int64 = 1_000
    /// Число кадров на входе модели (labels.json: frames).
    public var modelFrames = 32
    /// Сглаживание по времени (labels.json: pass_votes, vote_window): засчитать, когда из последних
    /// `voteWindow` проверок не меньше `passVotes` выше порога. 0 — как на Android: `passStreak` подряд.
    public var passVotes = 0
    public var voteWindow = 0

    public init(windowMs: Int64 = 1600, evalEveryMs: Int64 = 200, minHandFrames: Int = 4, minPoseFrames: Int = 3,
                poseOptional: Bool = false, passStreak: Int = 2, timeoutMs: Int64 = 10_000, maxFrameGapMs: Int64 = 1_000,
                modelFrames: Int = 32, passVotes: Int = 0, voteWindow: Int = 0) {
        self.windowMs = windowMs; self.evalEveryMs = evalEveryMs; self.minHandFrames = minHandFrames
        self.minPoseFrames = minPoseFrames; self.poseOptional = poseOptional; self.passStreak = passStreak
        self.timeoutMs = timeoutMs; self.maxFrameGapMs = maxFrameGapMs; self.modelFrames = modelFrames
        self.passVotes = passVotes; self.voteWindow = voteWindow
    }

    /// Сколько проверок выше порога нужно и из скольких последних. Без голосования — passStreak из passStreak,
    /// то есть ровно «passStreak проверок подряд», как на Android.
    public var votes: (needed: Int, window: Int) {
        passVotes > 0 ? (passVotes, max(voteWindow, passVotes)) : (passStreak, passStreak)
    }
}

/// Индекс наибольшего числа; при равенстве — первый (как maxBy в Kotlin).
public func argmax(_ a: [Float]) -> Int {
    var best = 0
    for i in a.indices where a[i] > a[best] { best = i }
    return best
}

/// Одна проверка «тот ли жест?» для известной цели.
/// Храним кадры последних windowMs, раз в evalEveryMs нормализуем окно, приводим к 32 кадрам и спрашиваем
/// модель для кадра и его зеркала (левши). score = вероятность целевого класса. Засчитываем, когда
/// score >= threshold passStreak раз подряд (или, если в labels.json задано голосование, passVotes раз
/// из последних voteWindow проверок). По таймауту — passed=false с подсказкой.
public final class RecognitionSession {
    public static let noEvent = "no_event"

    /// Что увидела модель при одной проверке (для отладки).
    public struct Evaluation: Equatable, Sendable {
        public let score: Float, top: String, topProb: Float, mirrored: Bool
        public let handFrames: Int, windowFrames: Int, streak: Int
    }

    private struct Item { let timestampMs: Int64; let frame: RawFrame; let aspect: Double }

    private let targetIndex: Int
    private let classes: [String]
    private let threshold: Float
    private let classifier: Classifier
    private let config: SessionConfig
    private let onEvaluate: ((Evaluation) -> Void)?

    private var window: [Item] = []
    private var lastFrameMs: Int64?
    private var elapsedMs: Int64 = 0
    private var lastEvalMs: Int64?
    private var streak = 0
    /// Последние проверки: была ли каждая выше порога (не длиннее окна голосования).
    private var recent: [Bool] = []
    private var bestScore: Float = 0
    private var handSeen = 0
    private var poseSeen = 0
    private var framesSeen = 0
    private var lastProbs: [Float]?
    private var decided: SignResult?

    public init(targetIndex: Int, classes: [String], threshold: Float, classifier: Classifier,
                config: SessionConfig = SessionConfig(), onEvaluate: ((Evaluation) -> Void)? = nil) {
        self.targetIndex = targetIndex; self.classes = classes; self.threshold = threshold
        self.classifier = classifier; self.config = config; self.onEvaluate = onEvaluate
    }

    public func result() -> SignResult? { decided }

    public func onFrame(timestampMs: Int64, frame: RawFrame, aspect: Double) {
        if decided != nil { return }
        if let last = lastFrameMs { elapsedMs += min(max(timestampMs - last, 0), config.maxFrameGapMs) }
        lastFrameMs = timestampMs
        framesSeen += 1
        if frame.hasHands { handSeen += 1 }
        if frame.pose != nil { poseSeen += 1 }

        window.append(Item(timestampMs: timestampMs, frame: frame, aspect: aspect))
        while let first = window.first, timestampMs - first.timestampMs > config.windowMs { window.removeFirst() }

        let dueForEval = lastEvalMs.map { timestampMs - $0 >= config.evalEveryMs } ?? true
        let enoughHands = window.filter { $0.frame.hasHands }.count >= config.minHandFrames
        let enoughPose = config.poseOptional || window.filter { $0.frame.pose != nil }.count >= config.minPoseFrames
        if dueForEval && enoughHands && enoughPose {
            lastEvalMs = timestampMs
            evaluate()
        }
        if decided == nil && elapsedMs >= config.timeoutMs {
            decided = SignResult(score: bestScore, passed: false, hint: failureHint())
        }
    }

    private func evaluate() {
        let aspect = window[window.count - 1].aspect
        let hands = window.map { HandAssigner.assign($0.frame, aspect: aspect) }
        let features = FeatureNormalizer.normalize(lefts: hands.map(\.left), rights: hands.map(\.right),
                                                   poses: window.map(\.frame.pose), aspect: aspect)
        let input = Sequences.resample(features, frames: config.modelFrames)
        let probs = classifier.predict(input)
        let mirrored = classifier.predict(input.map(Sequences.mirror))
        // Модель вернула меньше классов, чем ждали (сбой TFLite): проверку пропускаем, без падения.
        guard probs.count > targetIndex, mirrored.count > targetIndex else { return }
        let useMirror = mirrored[targetIndex] > probs[targetIndex]
        let use = useMirror ? mirrored : probs
        lastProbs = use
        let score = use[targetIndex]
        bestScore = max(bestScore, score)
        let above = score >= threshold
        streak = above ? streak + 1 : 0
        let votes = config.votes
        recent.append(above)
        if recent.count > votes.window { recent.removeFirst(recent.count - votes.window) }
        if let onEvaluate {
            let top = argmax(use)
            onEvaluate(Evaluation(score: score, top: top < classes.count ? classes[top] : "?", topProb: use[top], mirrored: useMirror,
                                  handFrames: window.filter { $0.frame.hasHands }.count, windowFrames: window.count, streak: streak))
        }
        if recent.filter({ $0 }).count >= votes.needed { decided = SignResult(score: score, passed: true, hint: nil) }
    }

    /// Подсказка на русском (как на Android): что, скорее всего, пошло не так.
    private func failureHint() -> String {
        if framesSeen == 0 || handSeen < framesSeen / 4 {
            return "Руку почти не видно. Поднимите руку в кадр, чтобы была видна вся кисть."
        }
        if !config.poseOptional && poseSeen < framesSeen / 4 {
            return "Отодвиньтесь от камеры: в кадре должны быть лицо, плечи и рука."
        }
        guard let probs = lastProbs else { return "Покажите жест чуть медленнее, держите руку в кадре." }
        let top = argmax(probs)
        if top != targetIndex, top < classes.count, classes[top] != Self.noEvent, probs[top] >= 0.4 {
            return "Похоже на «\(classes[top])». Сравните форму кисти и положение пальцев с образцом."
        }
        return "Не получилось узнать жест. Покажите его чуть медленнее, кисть целиком в кадре."
    }
}

/// Для жестов, которых модель не знает: ведём себя как FakeSignRecognizer, чтобы уроки не ломались.
/// Это не проверка ИИ: приложение такие жесты (их нет в покрытии моделей) показывает тренировкой.
/// Если модель жеста есть, но не загрузилась, FallbackSession не используется (см. ModelAvailabilityReporting).
public final class FallbackSession {
    private let framesToPass: Int
    private var frames = 0
    public init(framesToPass: Int = 30) { self.framesToPass = framesToPass }
    public func onFrame() { frames += 1 }
    public func result() -> SignResult? { frames >= framesToPass ? SignResult(score: 1, passed: true) : nil }
}
