package com.signora.recognition.mediapipe

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Признаки жеста, формат v1 (docs/decisions.md). Это перенос 1:1 из Python:
 * ml/landmarks/normalize.py (нормализация) и ml/landmarks/extract.py (раскладка рук).
 * Если меняется Python, меняется и этот файл; тест ParityTest сверяет их на эталоне.
 *
 * Здесь нет Android: только числа, чтобы всё проверялось обычными JVM-тестами.
 */
object FeatureFormat {
    const val VERSION = 1
    const val HAND_POINTS = 21
    const val POSE_POINTS = 25
    const val MEDIAPIPE_POSE_POINTS = 33
    const val LEFT_HAND = 0
    const val RIGHT_HAND = 63
    const val POSE = 126
    const val FLAGS = 201
    const val DIM = 204
}

/** Кисть, как её отдал MediaPipe: 21 точка (x, y, z подряд), метка "Left"/"Right" и уверенность. */
class RawHand(val points: FloatArray, val label: String, val score: Float) {
    init {
        require(points.size == FeatureFormat.HAND_POINTS * 3) { "у кисти должно быть 21 точка × 3" }
    }
}

/** Кадр: найденные кисти и поза (33 точки × x, y, z, visibility) или null. */
class RawFrame(val hands: List<RawHand>, val pose: FloatArray?) {
    init {
        require(pose == null || pose.size == FeatureFormat.MEDIAPIPE_POSE_POINTS * 4) { "у позы должно быть 33 точки × 4" }
    }

    val hasHands: Boolean get() = hands.isNotEmpty()
}

/** Раскладка кистей по рукам человека. Перенос assign_hands из ml/landmarks/extract.py. */
object HandAssigner {
    const val DUPLICATE_HAND_GAP = 0.05
    const val POSE_MIN_VISIBILITY = 0.5
    const val POSE_MATCH_RADIUS = 0.5
    private const val L_SHOULDER = 11
    private const val R_SHOULDER = 12
    private const val L_WRIST = 15
    private const val R_WRIST = 16

    /** Возвращает (левая, правая) кисть человека, каждая 21×3 или null. Кадр обычный, не зеркальный. */
    fun assign(frame: RawFrame, aspect: Double): Pair<FloatArray?, FloatArray?> {
        var hands = frame.hands
        if (hands.size == 2 && meanGap(hands[0].points, hands[1].points) < DUPLICATE_HAND_GAP) {
            hands = listOf(hands.maxBy { it.score })
        }

        var sides = hands.map { if (it.label == "Left") LEFT else RIGHT }
        if (hands.size == 2 && sides[0] == sides[1]) {
            val rightFirst = hands[0].points[0] < hands[1].points[0]
            sides = if (rightFirst) listOf(RIGHT, LEFT) else listOf(LEFT, RIGHT)
        }

        val pose = frame.pose
        if (pose != null) {
            val byPose = hands.mapIndexed { i, h -> sideFromPose(h.points, pose, aspect) ?: sides[i] }
            if (byPose.size < 2 || byPose[0] != byPose[1]) sides = byPose
        }

        var left: FloatArray? = null
        var right: FloatArray? = null
        hands.forEachIndexed { i, h -> if (sides[i] == LEFT) left = h.points else right = h.points }
        return left to right
    }

    private const val LEFT = 0
    private const val RIGHT = 1

    private fun meanGap(a: FloatArray, b: FloatArray): Double {
        var sum = 0.0
        for (p in 0 until FeatureFormat.HAND_POINTS) {
            sum += hypot((a[p * 3] - b[p * 3]).toDouble(), (a[p * 3 + 1] - b[p * 3 + 1]).toDouble())
        }
        return sum / FeatureFormat.HAND_POINTS
    }

    private fun sideFromPose(hand: FloatArray, pose: FloatArray, aspect: Double): Int? {
        fun px(i: Int) = pose[i * 4].toDouble()
        fun py(i: Int) = pose[i * 4 + 1].toDouble()
        val shoulders = hypot((px(L_SHOULDER) - px(R_SHOULDER)) * aspect, py(L_SHOULDER) - py(R_SHOULDER))
        if (shoulders < 1e-6) return null
        val wx = hand[0].toDouble()
        val wy = hand[1].toDouble()
        var best: Int? = null
        var bestD = POSE_MATCH_RADIUS * shoulders
        for ((index, side) in listOf(L_WRIST to LEFT, R_WRIST to RIGHT)) {
            if (pose[index * 4 + 3] < POSE_MIN_VISIBILITY) continue
            val d = hypot((wx - px(index)) * aspect, wy - py(index))
            if (d <= bestD) {
                best = side
                bestD = d
            }
        }
        return best
    }
}

/** Нормализация окна кадров. Перенос normalize_sequence из ml/landmarks/normalize.py. */
object FeatureNormalizer {
    private const val EPS = 1e-6

    private class BodyFrame(val cx: Double, val cy: Double, val scale: Double)

    /**
     * lefts/rights: кисти (21×3) по кадрам, poses: поза (33×4 или 33×3) по кадрам.
     * Возвращает признаки [кадр][204].
     */
    fun normalize(lefts: List<FloatArray?>, rights: List<FloatArray?>, poses: List<FloatArray?>, aspect: Double): Array<FloatArray> {
        val n = poses.size
        require(lefts.size == n && rights.size == n) { "lefts, rights и poses должны быть одной длины" }

        val poseIso = poses.map { p -> p?.let { poseToIso(it, aspect) } }
        val own = poseIso.map { p -> p?.let { bodyFrame(it) } }
        val body = fillNearest(own)
        val hasBody = body.any { it != null }

        return Array(n) { t ->
            val out = FloatArray(FeatureFormat.DIM)
            listOf(lefts[t] to FeatureFormat.LEFT_HAND, rights[t] to FeatureFormat.RIGHT_HAND).forEachIndexed { k, (hand, offset) ->
                if (hand == null) return@forEachIndexed
                val iso = toIso(hand, FeatureFormat.HAND_POINTS, 3, aspect)
                val frame = if (hasBody) body[t] else handFrame(iso) ?: return@forEachIndexed
                write(iso, FeatureFormat.HAND_POINTS, frame!!, out, offset)
                out[FeatureFormat.FLAGS + k] = 1f
            }
            val pose = poseIso[t]
            if (pose != null && own[t] != null) {
                write(pose, FeatureFormat.POSE_POINTS, body[t]!!, out, FeatureFormat.POSE)
                out[FeatureFormat.FLAGS + 2] = 1f
            }
            out
        }
    }

    /** Точки в одинаковых единицах по осям: x и z умножаются на ширину / высоту. */
    private fun toIso(src: FloatArray, points: Int, stride: Int, aspect: Double): DoubleArray {
        val out = DoubleArray(points * 3)
        for (i in 0 until points) {
            out[i * 3] = src[i * stride] * aspect
            out[i * 3 + 1] = src[i * stride + 1].toDouble()
            out[i * 3 + 2] = src[i * stride + 2] * aspect
        }
        return out
    }

    private fun poseToIso(pose: FloatArray, aspect: Double): DoubleArray {
        val stride = pose.size / FeatureFormat.MEDIAPIPE_POSE_POINTS
        return toIso(pose, FeatureFormat.POSE_POINTS, stride, aspect)
    }

    private fun bodyFrame(pose: DoubleArray): BodyFrame? {
        val lx = pose[11 * 3]; val ly = pose[11 * 3 + 1]
        val rx = pose[12 * 3]; val ry = pose[12 * 3 + 1]
        val scale = hypot(lx - rx, ly - ry)
        if (scale < EPS) return null
        return BodyFrame((lx + rx) / 2, (ly + ry) / 2, scale)
    }

    private fun handFrame(hand: DoubleArray): BodyFrame? {
        val scale = hypot(hand[9 * 3] - hand[0], hand[9 * 3 + 1] - hand[1])
        if (scale < EPS) return null
        return BodyFrame(hand[0], hand[1], scale)
    }

    /** Кадры без позы берут центр и масштаб ближайшего кадра с позой (при равенстве — более раннего). */
    private fun fillNearest(frames: List<BodyFrame?>): List<BodyFrame?> {
        val valid = frames.indices.filter { frames[it] != null }
        if (valid.isEmpty()) return frames
        return frames.indices.map { i ->
            frames[i] ?: frames[valid.minWith(compareBy<Int> { abs(it - i) }.thenBy { it })]
        }
    }

    private fun write(points: DoubleArray, count: Int, f: BodyFrame, out: FloatArray, offset: Int) {
        for (i in 0 until count) {
            out[offset + i * 3] = ((points[i * 3] - f.cx) / f.scale).toFloat()
            out[offset + i * 3 + 1] = ((points[i * 3 + 1] - f.cy) / f.scale).toFloat()
            out[offset + i * 3 + 2] = (points[i * 3 + 2] / f.scale).toFloat()
        }
    }
}

/** Приведение окна к фиксированному числу кадров и зеркало. Перенос из ml/train/data.py. */
object Sequences {
    /** Индексы кадров как у numpy: rint(linspace(0, n-1, frames)), 0.5 округляется к чётному. */
    fun nearestIndex(n: Int, frames: Int): IntArray {
        if (n <= 0) return IntArray(frames)
        if (frames == 1) return intArrayOf(0)
        val step = (n - 1).toDouble() / (frames - 1)
        return IntArray(frames) { i -> if (i == frames - 1) n - 1 else Math.rint(i * step).toInt() }
    }

    fun resample(window: Array<FloatArray>, frames: Int): Array<FloatArray> {
        if (window.isEmpty()) return Array(frames) { FloatArray(FeatureFormat.DIM) }
        return nearestIndex(window.size, frames).map { window[it] }.toTypedArray()
    }

    private val POSE_MIRROR_PAIRS = listOf(1 to 4, 2 to 5, 3 to 6, 7 to 8, 9 to 10, 11 to 12, 13 to 14,
        15 to 16, 17 to 18, 19 to 20, 21 to 22, 23 to 24)

    /** Зеркальное отражение признаков: левая и правая руки меняются местами, x меняет знак (для левшей). */
    fun mirror(frame: FloatArray): FloatArray {
        val out = frame.copyOf()
        val h = FeatureFormat.HAND_POINTS * 3
        System.arraycopy(frame, FeatureFormat.RIGHT_HAND, out, FeatureFormat.LEFT_HAND, h)
        System.arraycopy(frame, FeatureFormat.LEFT_HAND, out, FeatureFormat.RIGHT_HAND, h)
        out[FeatureFormat.FLAGS] = frame[FeatureFormat.FLAGS + 1]
        out[FeatureFormat.FLAGS + 1] = frame[FeatureFormat.FLAGS]
        for ((a, b) in POSE_MIRROR_PAIRS) {
            for (c in 0 until 3) {
                out[FeatureFormat.POSE + a * 3 + c] = frame[FeatureFormat.POSE + b * 3 + c]
                out[FeatureFormat.POSE + b * 3 + c] = frame[FeatureFormat.POSE + a * 3 + c]
            }
        }
        for (i in 0 until FeatureFormat.FLAGS step 3) out[i] = -out[i]
        return out
    }
}
