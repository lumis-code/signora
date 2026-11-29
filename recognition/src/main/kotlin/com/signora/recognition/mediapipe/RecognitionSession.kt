package com.signora.recognition.mediapipe

import com.signora.recognition.SignResult

/** Модель: окно [frames][204] -> вероятности классов. На телефоне это TFLite, в тестах подделка. */
fun interface Classifier {
    fun predict(window: Array<FloatArray>): FloatArray
}

/** Настройки решения. Значения по умолчанию подобраны под модель алфавита v1. */
data class SessionConfig(
    /** Сколько последних миллисекунд кадров смотрит модель (жест в Bukva длится ~1.5 с). */
    val windowMs: Long = 1600,
    /** Как часто спрашивать модель. */
    val evalEveryMs: Long = 200,
    /**
     * Минимум кадров с рукой в окне, чтобы спрашивать модель. Небольшой, потому что на медленных
     * телефонах MediaPipe успевает 3–4 кадра в секунду; окно всё равно приводится к 32 кадрам.
     */
    val minHandFrames: Int = 4,
    /**
     * Минимум кадров с позой (плечами) в окне. Модель училась только на видео, где человек
     * виден по пояс; без плеч признаки другие, и ответы модели случайны.
     */
    val minPoseFrames: Int = 3,
    /** Модель умеет работать без плеч (labels.json: pose_optional): тогда позу не требуем. */
    val poseOptional: Boolean = false,
    /** Сколько проверок подряд score должен быть >= порога. */
    val passStreak: Int = 2,
    /** Через сколько миллисекунд без успеха вернуть passed=false. */
    val timeoutMs: Long = 10_000,
    /**
     * Перерыв между кадрами длиннее этого в таймаут не засчитывается. Камера может отдать
     * первым старый кадр из буфера (на эмуляторе на 6 с старше следующего), и тогда
     * на жест оставалось бы меньше 4 секунд.
     */
    val maxFrameGapMs: Long = 1_000,
    /** Число кадров на входе модели (labels.json: frames). */
    val modelFrames: Int = 32,
)

/**
 * Одна проверка «тот ли жест?» для известной цели.
 *
 * Логика: храним кадры последних [SessionConfig.windowMs], раз в [SessionConfig.evalEveryMs]
 * нормализуем окно, приводим к 32 кадрам и спрашиваем модель для кадра и его зеркала (левши).
 * score = вероятность целевого класса. Засчитываем, когда score >= threshold
 * [SessionConfig.passStreak] раз подряд. По таймауту возвращаем passed=false с подсказкой.
 */
class RecognitionSession(
    private val targetIndex: Int,
    private val classes: List<String>,
    private val threshold: Float,
    private val classifier: Classifier,
    private val config: SessionConfig = SessionConfig(),
    /** Для отладки: вызывается после каждой проверки моделью. */
    private val onEvaluate: ((Evaluation) -> Unit)? = null,
) {
    /** Что увидела модель при одной проверке. */
    data class Evaluation(
        val score: Float,
        val top: String,
        val topProb: Float,
        val mirrored: Boolean,
        val handFrames: Int,
        val windowFrames: Int,
        val streak: Int,
    )

    private class Item(val timestampMs: Long, val frame: RawFrame, val aspect: Double)

    private val window = ArrayDeque<Item>()
    private var lastFrameMs: Long? = null
    private var elapsedMs = 0L
    private var lastEvalMs: Long? = null
    private var streak = 0
    private var bestScore = 0f
    private var handSeen = 0
    private var poseSeen = 0
    private var framesSeen = 0
    private var lastProbs: FloatArray? = null
    private var result: SignResult? = null

    fun result(): SignResult? = result

    fun onFrame(timestampMs: Long, frame: RawFrame, aspect: Double) {
        if (result != null) return
        lastFrameMs?.let { elapsedMs += (timestampMs - it).coerceIn(0, config.maxFrameGapMs) }
        lastFrameMs = timestampMs
        framesSeen++
        if (frame.hasHands) handSeen++
        if (frame.pose != null) poseSeen++

        window.addLast(Item(timestampMs, frame, aspect))
        while (window.isNotEmpty() && timestampMs - window.first().timestampMs > config.windowMs) window.removeFirst()

        val dueForEval = lastEvalMs.let { it == null || timestampMs - it >= config.evalEveryMs }
        val enoughHands = window.count { it.frame.hasHands } >= config.minHandFrames
        val enoughPose = config.poseOptional || window.count { it.frame.pose != null } >= config.minPoseFrames
        if (dueForEval && enoughHands && enoughPose) {
            lastEvalMs = timestampMs
            evaluate()
        }
        if (result == null && elapsedMs >= config.timeoutMs) {
            result = SignResult(score = bestScore, passed = false, hint = failureHint())
        }
    }

    private fun evaluate() {
        val aspect = window.last().aspect
        val hands = window.map { HandAssigner.assign(it.frame, aspect) }
        val features = FeatureNormalizer.normalize(
            hands.map { it.first }, hands.map { it.second }, window.map { it.frame.pose }, aspect,
        )
        val input = Sequences.resample(features, config.modelFrames)
        val probs = classifier.predict(input)
        val mirrored = classifier.predict(Array(input.size) { Sequences.mirror(input[it]) })
        val useMirror = mirrored[targetIndex] > probs[targetIndex]
        val use = if (useMirror) mirrored else probs
        lastProbs = use
        val score = use[targetIndex]
        bestScore = maxOf(bestScore, score)
        streak = if (score >= threshold) streak + 1 else 0
        onEvaluate?.let { report ->
            val top = use.indices.maxBy { use[it] }
            report(Evaluation(score, classes.getOrElse(top) { "?" }, use[top], useMirror,
                window.count { it.frame.hasHands }, window.size, streak))
        }
        if (streak >= config.passStreak) result = SignResult(score = score, passed = true, hint = null)
    }

    /** Подсказка на русском: что, скорее всего, пошло не так. */
    private fun failureHint(): String {
        if (framesSeen == 0 || handSeen < framesSeen / 4) {
            return "Руку почти не видно. Поднимите руку в кадр, чтобы была видна вся кисть."
        }
        if (!config.poseOptional && poseSeen < framesSeen / 4) {
            return "Отодвиньтесь от камеры: в кадре должны быть лицо, плечи и рука."
        }
        val probs = lastProbs ?: return "Покажите жест чуть медленнее, держите руку в кадре."
        val top = probs.indices.maxBy { probs[it] }
        val name = classes.getOrNull(top)
        if (top != targetIndex && name != null && name != NO_EVENT && probs[top] >= 0.4f) {
            return "Похоже на «$name». Сравните форму кисти и положение пальцев с образцом."
        }
        return "Не получилось узнать жест. Покажите его чуть медленнее, кисть целиком в кадре."
    }

    companion object {
        const val NO_EVENT = "no_event"
    }
}

/**
 * Для жестов, которых модель не знает (например, слова): ведём себя как FakeSignRecognizer,
 * чтобы уроки не ломались, пока для них нет модели.
 */
class FallbackSession(private val framesToPass: Int = 30) {
    private var frames = 0

    fun onFrame() {
        frames++
    }

    fun result(): SignResult? = if (frames >= framesToPass) SignResult(score = 1f, passed = true) else null
}
