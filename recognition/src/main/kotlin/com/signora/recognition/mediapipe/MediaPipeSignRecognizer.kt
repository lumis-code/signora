package com.signora.recognition.mediapipe

import android.content.Context
import android.util.Log
import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import com.signora.recognition.SignResult

/**
 * Настоящий распознаватель: кадр -> MediaPipe -> признаки v1 -> модель TFLite -> SignResult.
 *
 * Подключение в app/ (RecognizerProvider): `MediaPipeSignRecognizer(context)`.
 * Тяжёлые модели загружаются при первом кадре в потоке камеры, не в главном потоке.
 * Если модель не знает жест (например, слово) или что-то не загрузилось,
 * ведём себя как FakeSignRecognizer, чтобы урок не ломался.
 *
 * start/stop вызываются из главного потока, submit/result из потока камеры.
 */
class MediaPipeSignRecognizer(
    context: Context,
    private val modelAsset: String = "models/alphabet_v2.tflite",
    private val labelsAsset: String = "models/alphabet_v2.labels.json",
    private val config: SessionConfig = SessionConfig(),
) : SignRecognizer {
    private val appContext = context.applicationContext

    private var detector: LandmarkDetector? = null
    private var classifier: TfliteClassifier? = null
    private val labels: ModelLabels? by lazy {
        runCatching { ModelLabels.parse(appContext.assets.open(labelsAsset).bufferedReader().use { it.readText() }) }
            .onFailure { Log.e(TAG, "не прочитать $labelsAsset", it) }.getOrNull()
    }
    private val catalog: SignCatalog by lazy {
        runCatching { SignCatalog.parseCsv(appContext.assets.open("signs.csv").bufferedReader().use { it.readText() }) }
            .onFailure { Log.e(TAG, "не прочитать signs.csv", it) }.getOrDefault(SignCatalog(emptyMap()))
    }
    private var loadFailed = false
    private var lastDetectMs = 0L
    private var lastFrameInfo = ""

    private var session: RecognitionSession? = null
    private var fallback: FallbackSession? = null
    private var targetSignId: String? = null

    @Synchronized
    override fun start(targetSignId: String) {
        this.targetSignId = targetSignId
        session = null
        fallback = null
    }

    @Synchronized
    override fun submit(frame: FrameInput) {
        val target = targetSignId ?: return
        if (session == null && fallback == null) begin(target)
        fallback?.let { it.onFrame(); return }

        val started = System.nanoTime()
        val detection = runCatching { detector!!.detect(frame.bitmap, frame.rotationDegrees, frame.timestampMs) }
            .getOrElse {
                Log.e(TAG, "MediaPipe не обработал кадр", it)
                return
            }
        lastDetectMs = (System.nanoTime() - started) / 1_000_000
        lastFrameInfo = "${frame.bitmap.width}x${frame.bitmap.height} rot=${frame.rotationDegrees} " +
            "кисти=${detection.frame.hands.map { it.label }} поза=${detection.frame.pose != null}"
        session?.onFrame(frame.timestampMs, detection.frame, detection.aspect)
        logSpeed(frame.timestampMs, detection)
    }

    @Synchronized
    override fun result(): SignResult? = session?.result() ?: fallback?.result()

    @Synchronized
    override fun stop() {
        targetSignId = null
        session = null
        fallback = null
    }

    /** Освободить модели (например, при закрытии экрана). После этого можно снова вызвать start. */
    @Synchronized
    fun close() {
        stop()
        detector?.close()
        classifier?.close()
        detector = null
        classifier = null
    }

    private fun begin(target: String) {
        val labels = labels
        val index = labels?.let { catalog.classIndex(target, it) }
        if (labels == null || index == null || !ensureModels(labels)) {
            if (labels != null && index == null) Log.i(TAG, "модель не знает жест $target, засчитываем как заглушка")
            fallback = FallbackSession()
            return
        }
        session = RecognitionSession(index, labels.classes, labels.thresholdFor(index), classifier!!,
            config.copy(modelFrames = labels.frames, poseOptional = labels.pose_optional)) { e ->
            // Отладка: adb logcat -s SignRecognizer
            Log.d(TAG, "цель=${labels.classes[index]} score=%.2f top=%s(%.2f)%s рука %d/%d кадров, подряд %d, MediaPipe %d мс | %s"
                .format(e.score, e.top, e.topProb, if (e.mirrored) " зеркало" else "", e.handFrames, e.windowFrames,
                    e.streak, lastDetectMs, lastFrameInfo))
        }
        Log.i(TAG, "проверяем $target -> «${labels.classes[index]}», порог ${labels.thresholdFor(index)}")
    }

    private var statFrom = 0L
    private var statFrames = 0
    private var statHands = 0
    private var statPose = 0
    private var statDetectMs = 0L

    /** Раз в 2 секунды: сколько кадров успеваем, сколько мс на кадр, как часто видны рука и плечи. */
    private fun logSpeed(timestampMs: Long, d: LandmarkDetector.Detection) {
        if (statFrames == 0) statFrom = timestampMs
        statFrames++
        if (d.frame.hasHands) statHands++
        if (d.frame.pose != null) statPose++
        statDetectMs += lastDetectMs
        val span = timestampMs - statFrom
        if (span >= 2000) {
            Log.d(TAG, "скорость: %.1f кадр/с, MediaPipe %d мс, рука %d%%, плечи %d%% | %s".format(
                statFrames * 1000f / span, statDetectMs / statFrames, 100 * statHands / statFrames,
                100 * statPose / statFrames, lastFrameInfo))
            statFrames = 0; statHands = 0; statPose = 0; statDetectMs = 0
        }
    }

    private fun ensureModels(labels: ModelLabels): Boolean {
        if (detector != null && classifier != null) return true
        if (loadFailed) return false
        return runCatching {
            detector = detector ?: LandmarkDetector(appContext)
            classifier = classifier ?: TfliteClassifier(appContext, modelAsset, labels.classes.size)
        }.onFailure {
            loadFailed = true
            Log.e(TAG, "не загрузились модели, работаем как заглушка", it)
        }.isSuccess
    }

    private companion object {
        const val TAG = "SignRecognizer"
    }
}
