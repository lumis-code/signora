import Foundation

// Признаки жеста, формат v1 (docs/decisions.md). Перенос 1:1 из Android
// recognition/.../Features.kt, а тот — из Python (ml/landmarks/normalize.py, extract.py).
// Если меняется Python или Kotlin, меняется и этот файл; ParityTests сверяет с эталоном parity_v1.json.
// Здесь нет iOS: только числа, поэтому всё проверяется на Linux.

public enum FeatureFormat {
    public static let version = 1
    public static let handPoints = 21
    public static let posePoints = 25
    public static let mediapipePosePoints = 33
    public static let leftHand = 0
    public static let rightHand = 63
    public static let pose = 126
    public static let flags = 201
    public static let dim = 204
}

/// Кисть, как её отдал MediaPipe: 21 точка (x, y, z подряд), метка "Left"/"Right" и уверенность.
public struct RawHand: Sendable {
    public let points: [Float]
    public let label: String
    public let score: Float
    public init(points: [Float], label: String, score: Float) {
        precondition(points.count == FeatureFormat.handPoints * 3, "у кисти должно быть 21 точка × 3")
        self.points = points; self.label = label; self.score = score
    }
}

/// Кадр: найденные кисти и поза (33 точки × x, y, z, visibility) или nil.
public struct RawFrame: Sendable {
    public let hands: [RawHand]
    public let pose: [Float]?
    public init(hands: [RawHand], pose: [Float]?) {
        precondition(pose == nil || pose!.count == FeatureFormat.mediapipePosePoints * 4, "у позы должно быть 33 точки × 4")
        self.hands = hands; self.pose = pose
    }
    public var hasHands: Bool { !hands.isEmpty }
}

/// Раскладка кистей по рукам человека. Перенос assign_hands из ml/landmarks/extract.py.
public enum HandAssigner {
    public static let duplicateHandGap = 0.05
    public static let poseMinVisibility: Float = 0.5
    public static let poseMatchRadius = 0.5
    private static let lShoulder = 11, rShoulder = 12, lWrist = 15, rWrist = 16
    private static let left = 0, right = 1

    /// (левая, правая) кисть человека, каждая 21×3 или nil. Кадр обычный, не зеркальный.
    public static func assign(_ frame: RawFrame, aspect: Double) -> (left: [Float]?, right: [Float]?) {
        var hands = frame.hands
        if hands.count == 2 && meanGap(hands[0].points, hands[1].points) < duplicateHandGap {
            // maxBy в Kotlin: при равенстве — первая.
            hands = [hands[1].score > hands[0].score ? hands[1] : hands[0]]
        }

        var sides = hands.map { $0.label == "Left" ? left : right }
        if hands.count == 2 && sides[0] == sides[1] {
            let rightFirst = hands[0].points[0] < hands[1].points[0]
            sides = rightFirst ? [right, left] : [left, right]
        }

        if let pose = frame.pose {
            let byPose = hands.enumerated().map { i, h in sideFromPose(h.points, pose, aspect) ?? sides[i] }
            if byPose.count < 2 || byPose[0] != byPose[1] { sides = byPose }
        }

        var l: [Float]? = nil
        var r: [Float]? = nil
        for (i, h) in hands.enumerated() { if sides[i] == left { l = h.points } else { r = h.points } }
        return (l, r)
    }

    private static func meanGap(_ a: [Float], _ b: [Float]) -> Double {
        var sum = 0.0
        for p in 0..<FeatureFormat.handPoints {
            sum += hypot(Double(a[p * 3] - b[p * 3]), Double(a[p * 3 + 1] - b[p * 3 + 1]))
        }
        return sum / Double(FeatureFormat.handPoints)
    }

    private static func sideFromPose(_ hand: [Float], _ pose: [Float], _ aspect: Double) -> Int? {
        func px(_ i: Int) -> Double { Double(pose[i * 4]) }
        func py(_ i: Int) -> Double { Double(pose[i * 4 + 1]) }
        let shoulders = hypot((px(lShoulder) - px(rShoulder)) * aspect, py(lShoulder) - py(rShoulder))
        if shoulders < 1e-6 { return nil }
        let wx = Double(hand[0]), wy = Double(hand[1])
        var best: Int? = nil
        var bestD = poseMatchRadius * shoulders
        for (index, side) in [(lWrist, left), (rWrist, right)] {
            if pose[index * 4 + 3] < poseMinVisibility { continue }
            let d = hypot((wx - px(index)) * aspect, wy - py(index))
            if d <= bestD { best = side; bestD = d }
        }
        return best
    }
}

/// Нормализация окна кадров. Перенос normalize_sequence из ml/landmarks/normalize.py.
public enum FeatureNormalizer {
    private static let eps = 1e-6

    private struct BodyFrame { let cx: Double, cy: Double, scale: Double }

    /// lefts/rights: кисти (21×3) по кадрам, poses: поза (33×4 или 33×3) по кадрам. Возвращает [кадр][204].
    public static func normalize(lefts: [[Float]?], rights: [[Float]?], poses: [[Float]?], aspect: Double) -> [[Float]] {
        let n = poses.count
        precondition(lefts.count == n && rights.count == n, "lefts, rights и poses должны быть одной длины")

        let poseIso = poses.map { p in p.map { poseToIso($0, aspect) } }
        let own: [BodyFrame?] = poseIso.map { p in p.flatMap { bodyFrame($0) } }
        let body = fillNearest(own)
        let hasBody = body.contains { $0 != nil }

        return (0..<n).map { t in
            var out = [Float](repeating: 0, count: FeatureFormat.dim)
            for (k, pair) in [(lefts[t], FeatureFormat.leftHand), (rights[t], FeatureFormat.rightHand)].enumerated() {
                guard let hand = pair.0 else { continue }
                let iso = toIso(hand, FeatureFormat.handPoints, 3, aspect)
                guard let frame = hasBody ? body[t] : handFrame(iso) else { continue }
                write(iso, FeatureFormat.handPoints, frame, &out, pair.1)
                out[FeatureFormat.flags + k] = 1
            }
            if let pose = poseIso[t], own[t] != nil, let b = body[t] {
                write(pose, FeatureFormat.posePoints, b, &out, FeatureFormat.pose)
                out[FeatureFormat.flags + 2] = 1
            }
            return out
        }
    }

    /// Точки в одинаковых единицах по осям: x и z умножаются на ширину / высоту.
    private static func toIso(_ src: [Float], _ points: Int, _ stride: Int, _ aspect: Double) -> [Double] {
        var out = [Double](repeating: 0, count: points * 3)
        for i in 0..<points {
            out[i * 3] = Double(src[i * stride]) * aspect
            out[i * 3 + 1] = Double(src[i * stride + 1])
            out[i * 3 + 2] = Double(src[i * stride + 2]) * aspect
        }
        return out
    }

    private static func poseToIso(_ pose: [Float], _ aspect: Double) -> [Double] {
        toIso(pose, FeatureFormat.posePoints, pose.count / FeatureFormat.mediapipePosePoints, aspect)
    }

    private static func bodyFrame(_ pose: [Double]) -> BodyFrame? {
        let lx = pose[11 * 3], ly = pose[11 * 3 + 1]
        let rx = pose[12 * 3], ry = pose[12 * 3 + 1]
        let scale = hypot(lx - rx, ly - ry)
        if scale < eps { return nil }
        return BodyFrame(cx: (lx + rx) / 2, cy: (ly + ry) / 2, scale: scale)
    }

    private static func handFrame(_ hand: [Double]) -> BodyFrame? {
        let scale = hypot(hand[9 * 3] - hand[0], hand[9 * 3 + 1] - hand[1])
        if scale < eps { return nil }
        return BodyFrame(cx: hand[0], cy: hand[1], scale: scale)
    }

    /// Кадры без позы берут центр и масштаб ближайшего кадра с позой (при равенстве — более раннего).
    private static func fillNearest(_ frames: [BodyFrame?]) -> [BodyFrame?] {
        let valid = frames.indices.filter { frames[$0] != nil }
        if valid.isEmpty { return frames }
        return frames.indices.map { i in
            if let f = frames[i] { return f }
            var best = valid[0]
            for v in valid where abs(v - i) < abs(best - i) { best = v } // valid по возрастанию: при равенстве остаётся ранний
            return frames[best]
        }
    }

    private static func write(_ points: [Double], _ count: Int, _ f: BodyFrame, _ out: inout [Float], _ offset: Int) {
        for i in 0..<count {
            out[offset + i * 3] = Float((points[i * 3] - f.cx) / f.scale)
            out[offset + i * 3 + 1] = Float((points[i * 3 + 1] - f.cy) / f.scale)
            out[offset + i * 3 + 2] = Float(points[i * 3 + 2] / f.scale)
        }
    }
}

/// Приведение окна к фиксированному числу кадров и зеркало. Перенос из ml/train/data.py.
public enum Sequences {
    /// Индексы кадров как у numpy: rint(linspace(0, n-1, frames)), 0.5 округляется к чётному.
    public static func nearestIndex(n: Int, frames: Int) -> [Int] {
        if n <= 0 { return [Int](repeating: 0, count: frames) }
        if frames == 1 { return [0] }
        let step = Double(n - 1) / Double(frames - 1)
        return (0..<frames).map { i in i == frames - 1 ? n - 1 : Int((Double(i) * step).rounded(.toNearestOrEven)) }
    }

    public static func resample(_ window: [[Float]], frames: Int) -> [[Float]] {
        if window.isEmpty { return [[Float]](repeating: [Float](repeating: 0, count: FeatureFormat.dim), count: frames) }
        return nearestIndex(n: window.count, frames: frames).map { window[$0] }
    }

    private static let poseMirrorPairs = [(1, 4), (2, 5), (3, 6), (7, 8), (9, 10), (11, 12), (13, 14),
                                          (15, 16), (17, 18), (19, 20), (21, 22), (23, 24)]

    /// Зеркальное отражение признаков: левая и правая руки меняются местами, x меняет знак (для левшей).
    public static func mirror(_ frame: [Float]) -> [Float] {
        var out = frame
        let h = FeatureFormat.handPoints * 3
        out.replaceSubrange(FeatureFormat.leftHand..<FeatureFormat.leftHand + h, with: frame[FeatureFormat.rightHand..<FeatureFormat.rightHand + h])
        out.replaceSubrange(FeatureFormat.rightHand..<FeatureFormat.rightHand + h, with: frame[FeatureFormat.leftHand..<FeatureFormat.leftHand + h])
        out[FeatureFormat.flags] = frame[FeatureFormat.flags + 1]
        out[FeatureFormat.flags + 1] = frame[FeatureFormat.flags]
        for (a, b) in poseMirrorPairs {
            for c in 0..<3 {
                out[FeatureFormat.pose + a * 3 + c] = frame[FeatureFormat.pose + b * 3 + c]
                out[FeatureFormat.pose + b * 3 + c] = frame[FeatureFormat.pose + a * 3 + c]
            }
        }
        for i in stride(from: 0, to: FeatureFormat.flags, by: 3) { out[i] = -out[i] }
        return out
    }
}
