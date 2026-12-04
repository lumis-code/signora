import CoreVideo
import Foundation
import MediaPipeTasksVision
import RecognitionCore
import UIKit

// Перенос Android LandmarkDetector.kt: кадр -> сырые точки MediaPipe (Hand + Pose Landmarker, режим VIDEO).
// Те же модели, что в ml/landmarks/extract.py: hand_landmarker, pose_landmarker_full.
// Кадры обрабатываются только на телефоне.
public final class LandmarkDetector {
    private let hands: HandLandmarker
    private let pose: PoseLandmarker
    private var lastTimestamp = Int.min

    public struct Detection { public let frame: RawFrame; public let aspect: Double }

    public init(handModel: URL, poseModel: URL) throws {
        let h = HandLandmarkerOptions()
        h.baseOptions.modelAssetPath = handModel.path
        h.runningMode = .video
        h.numHands = 2
        hands = try HandLandmarker(options: h)

        let p = PoseLandmarkerOptions()
        p.baseOptions.modelAssetPath = poseModel.path
        p.runningMode = .video
        p.numPoses = 1
        pose = try PoseLandmarker(options: p)
    }

    /// rotationDegrees: на сколько повернуть кадр по часовой, чтобы он стал прямым (как CameraX на Android).
    public func detect(_ pixels: CVPixelBuffer, rotationDegrees: Int, timestampMs: Int64) throws -> Detection {
        let d = ((rotationDegrees % 360) + 360) % 360
        let orientation: UIImage.Orientation = d == 90 ? .right : d == 180 ? .down : d == 270 ? .left : .up
        let image = try MPImage(pixelBuffer: pixels, orientation: orientation)
        // MediaPipe в режиме VIDEO требует строго растущее время.
        let ts = max(Int(timestampMs), lastTimestamp &+ 1)
        lastTimestamp = ts

        let handResult = try hands.detect(videoFrame: image, timestampInMilliseconds: ts)
        var rawHands: [RawHand] = []
        for (lms, cats) in zip(handResult.landmarks, handResult.handedness) {
            guard lms.count == FeatureFormat.handPoints, let cat = cats.first else { continue }
            rawHands.append(RawHand(points: Self.points(lms, withVisibility: false), label: cat.categoryName ?? "", score: cat.score))
        }
        let poseResult = try pose.detect(videoFrame: image, timestampInMilliseconds: ts)
        let rawPose = poseResult.landmarks.first.flatMap {
            $0.count == FeatureFormat.mediapipePosePoints ? Self.points($0, withVisibility: true) : nil
        }

        let w = Double(CVPixelBufferGetWidth(pixels)), h = Double(CVPixelBufferGetHeight(pixels))
        let aspect = (d == 90 || d == 270) ? h / w : w / h // ширина / высота после поворота
        return Detection(frame: RawFrame(hands: rawHands, pose: rawPose), aspect: aspect)
    }

    private static func points(_ lms: [NormalizedLandmark], withVisibility: Bool) -> [Float] {
        let stride = withVisibility ? 4 : 3
        var out = [Float](repeating: 0, count: lms.count * stride)
        for (i, p) in lms.enumerated() {
            out[i * stride] = p.x
            out[i * stride + 1] = p.y
            out[i * stride + 2] = p.z
            if withVisibility { out[i * stride + 3] = p.visibility?.floatValue ?? 0 }
        }
        return out
    }
}
