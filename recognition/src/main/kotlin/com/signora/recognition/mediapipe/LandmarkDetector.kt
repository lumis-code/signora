package com.signora.recognition.mediapipe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

/**
 * Кадр -> сырые точки MediaPipe (Hand + Pose Landmarker, режим VIDEO).
 * Те же модели, что в ml/landmarks/extract.py: hand_landmarker, pose_landmarker_full.
 * Кадры обрабатываются только на телефоне.
 */
class LandmarkDetector(context: Context) : AutoCloseable {
    private val hands = HandLandmarker.createFromOptions(
        context,
        HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/hand_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(2)
            .build(),
    )
    private val pose = PoseLandmarker.createFromOptions(
        context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/pose_landmarker_full.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .build(),
    )
    private var lastTimestamp = Long.MIN_VALUE

    /** Результат: точки кадра и его соотношение сторон (ширина / высота) после поворота. */
    class Detection(val frame: RawFrame, val aspect: Double)

    fun detect(bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long): Detection {
        val upright = rotate(bitmap, rotationDegrees)
        try {
            // MediaPipe в режиме VIDEO требует строго растущее время.
            val ts = maxOf(timestampMs, lastTimestamp + 1).also { lastTimestamp = it }
            val image = BitmapImageBuilder(upright).build()

            val handResult = hands.detectForVideo(image, ts)
            val rawHands = handResult.landmarks().zip(handResult.handedness()).mapNotNull { (lms, cats) ->
                if (lms.size != FeatureFormat.HAND_POINTS || cats.isEmpty()) return@mapNotNull null
                RawHand(points(lms, withVisibility = false), cats[0].categoryName(), cats[0].score())
            }
            val poseResult = pose.detectForVideo(image, ts)
            val rawPose = poseResult.landmarks().firstOrNull()
                ?.takeIf { it.size == FeatureFormat.MEDIAPIPE_POSE_POINTS }
                ?.let { points(it, withVisibility = true) }

            return Detection(RawFrame(rawHands, rawPose), upright.width.toDouble() / upright.height)
        } finally {
            // Повёрнутая копия кадра своя: освобождаем сразу (detectForVideo синхронный), не ждём сборщика.
            // Кадр камеры не трогаем — им владеет приложение.
            if (upright !== bitmap) upright.recycle()
        }
    }

    private fun points(lms: List<NormalizedLandmark>, withVisibility: Boolean): FloatArray {
        val stride = if (withVisibility) 4 else 3
        val out = FloatArray(lms.size * stride)
        lms.forEachIndexed { i, p ->
            out[i * stride] = p.x()
            out[i * stride + 1] = p.y()
            out[i * stride + 2] = p.z()
            if (withVisibility) out[i * stride + 3] = p.visibility().orElse(0f)
        }
        return out
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        val d = ((degrees % 360) + 360) % 360
        if (d == 0) return bitmap
        val m = Matrix().apply { postRotate(d.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    override fun close() {
        hands.close()
        pose.close()
    }
}
