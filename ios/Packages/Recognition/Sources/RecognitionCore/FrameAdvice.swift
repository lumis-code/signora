import Foundation

// Подсказки в камере по качеству кадра: «Включи свет», «Покажи руки в кадре», «Отойди чуть дальше».
// Часть неудач на телефоне не от модели, а от кадра. MediaPipe уже говорит, найдены ли кисти и плечи
// (флаги «найдено» в признаках), яркость считает приложение по кадру. Без iOS: проверяется на Linux.

/// Что MediaPipe нашёл в одном кадре.
public struct FrameQuality: Equatable, Sendable {
    /// Найдена хотя бы одна кисть.
    public var hands: Bool
    /// Найдены плечи (поза).
    public var pose: Bool
    /// Кисть выходит за край кадра: человек слишком близко или рука у края.
    public var handCut: Bool
    /// Модели нужны плечи в кадре (labels.json: pose_optional = false).
    public var poseRequired: Bool

    public init(hands: Bool, pose: Bool, handCut: Bool, poseRequired: Bool) {
        self.hands = hands; self.pose = pose; self.handCut = handCut; self.poseRequired = poseRequired
    }

    /// Отступ от края кадра (доля стороны), ближе которого точка кисти считается «у края».
    public static let edgeMargin: Float = 0.01

    /// Флаги по кадру MediaPipe (точки нормированы к кадру 0..1; за кадром — меньше 0 или больше 1).
    public static func of(_ frame: RawFrame, poseRequired: Bool) -> FrameQuality {
        let lo = edgeMargin, hi = 1 - edgeMargin
        let cut = frame.hands.contains { hand in
            (0..<FeatureFormat.handPoints).contains { p in
                let x = hand.points[p * 3], y = hand.points[p * 3 + 1]
                return x < lo || x > hi || y < lo || y > hi
            }
        }
        return FrameQuality(hands: frame.hasHands, pose: frame.pose != nil, handCut: cut, poseRequired: poseRequired)
    }

    /// Плохой кадр: модель по нему почти наверняка не узнает жест.
    var isBad: Bool { !hands || handCut || (poseRequired && !pose) }
}

/// Подсказка в камере. Порядок важности: свет, руки, расстояние.
public enum CameraHint: String, Equatable, Sendable, CaseIterable {
    case moreLight, showHands, stepBack
}

/// Распознаватель, который умеет сказать, что он нашёл в последнем кадре (не часть контракта SignRecognizer).
public protocol FrameQualityReporting: AnyObject {
    /// Флаги последнего кадра, переданного в submit; nil — кадр не разбирался (жест без модели, модель не загрузилась).
    func lastFrameQuality() -> FrameQuality?
}

/// Распознаватель, который умеет сказать, что модель для текущего жеста есть, но не загрузилась
/// (не часть контракта SignRecognizer). Тогда он не засчитывает жест сам (result() остаётся nil),
/// а приложение переводит задание в тренировку без проверки ИИ.
/// «Модель не знает жест» — другое: такой жест и так идёт тренировкой.
public protocol ModelAvailabilityReporting: AnyObject {
    /// true — проверка начата, модель для цели есть, но MediaPipe или TFLite не загрузились.
    func modelUnavailable() -> Bool
}

/// Выбор подсказки по последним кадрам. Смотрит не на один кадр, а на последние `windowMs`,
/// чтобы подсказка не мигала. Ещё считает, был ли плохим кадр за всю попытку: тогда неудача
/// не тратит попытку ученика.
public final class FrameAdvisor {
    public struct Config: Equatable, Sendable {
        /// За сколько последних миллисекунд смотреть кадры.
        public var windowMs: Int64 = 1_500
        /// Меньше кадров с флагами MediaPipe — про руки и расстояние не говорим.
        public var minFrames = 5
        /// Средняя яркость (0..1) ниже этой — темно.
        public var darkBelow: Float = 0.15
        /// Доля кадров без рук, с которой просим показать руки.
        public var handlessShare = 0.7
        /// Доля кадров с кистью у края (среди кадров с кистью), с которой просим отойти.
        public var cutShare = 0.5
        /// Доля кадров без плеч, с которой просим отойти (только если модели нужны плечи).
        public var poselessShare = 0.7

        public init() {}
    }

    private struct Sample { let timestampMs: Int64; let brightness: Float?; let quality: FrameQuality? }

    private let config: Config
    private var samples: [Sample] = []
    private var attemptFrames = 0
    private var attemptBad = 0

    public init(config: Config = Config()) { self.config = config }

    /// Кадр камеры: яркость 0..1 (nil — не мерили в этом кадре) и флаги MediaPipe (nil — кадр не разбирали).
    public func onFrame(timestampMs: Int64, brightness: Float?, quality: FrameQuality?) {
        samples.append(Sample(timestampMs: timestampMs, brightness: brightness, quality: quality))
        samples.removeAll { timestampMs - $0.timestampMs > config.windowMs }
        if let quality {
            attemptFrames += 1
            if quality.isBad || isDark { attemptBad += 1 }
        }
    }

    /// Новая попытка (ученик нажал «Я готов» или попытка началась заново).
    public func resetAttempt() {
        attemptFrames = 0
        attemptBad = 0
    }

    /// Не меньше половины кадров попытки были плохими: неудачу не засчитываем, это не ошибка ученика.
    public var attemptWasBadFrame: Bool { attemptFrames > 0 && attemptBad * 2 >= attemptFrames }

    /// Подсказка по последним кадрам или nil, если кадр в порядке.
    public var hint: CameraHint? {
        if isDark { return .moreLight }
        let flags = samples.compactMap(\.quality)
        guard flags.count >= config.minFrames else { return nil }
        let total = Double(flags.count)
        let withHands = flags.filter(\.hands)
        if Double(flags.count - withHands.count) / total >= config.handlessShare { return .showHands }
        if !withHands.isEmpty, Double(withHands.filter(\.handCut).count) / Double(withHands.count) >= config.cutShare { return .stepBack }
        if flags.last?.poseRequired == true, Double(flags.filter { !$0.pose }.count) / total >= config.poselessShare { return .stepBack }
        return nil
    }

    private var isDark: Bool {
        let b = samples.compactMap(\.brightness)
        guard !b.isEmpty else { return false }
        return b.reduce(0, +) / Float(b.count) < config.darkBelow
    }
}

/// Средняя яркость кадра (0..1) по сетке точек: на кадр уходит доля миллисекунды.
public enum FrameBrightness {
    /// Пиксели BGRA (как отдаёт камера iPhone), `grid` × `grid` точек. Яркость по формуле Rec. 601.
    public static func meanLuma(bgra base: UnsafeRawPointer, width: Int, height: Int, bytesPerRow: Int, grid: Int = 32) -> Float {
        guard width > 0, height > 0, grid > 0 else { return 0 }
        let px = base.assumingMemoryBound(to: UInt8.self)
        let nx = min(grid, width), ny = min(grid, height)
        var sum: Float = 0
        for j in 0..<ny {
            let y = (j * 2 + 1) * height / (ny * 2)
            for i in 0..<nx {
                let x = (i * 2 + 1) * width / (nx * 2)
                let o = y * bytesPerRow + x * 4
                sum += 0.114 * Float(px[o]) + 0.587 * Float(px[o + 1]) + 0.299 * Float(px[o + 2])
            }
        }
        return sum / Float(nx * ny) / 255
    }
}
