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
 * Моделей несколько (буквы, слова). Жест проверяет первая модель, у которой есть его класс
 * (gloss_ru из signs.csv = имя класса; буква «Я» и слово «я» различаются регистром).
 * Тяжёлые модели загружаются при первом кадре в потоке камеры, не в главном потоке.
 * Если ни одна модель не знает жест, ведём себя как FakeSignRecognizer, чтобы урок не ломался
 * (в приложении такой жест и так идёт тренировкой). Если модель жеста есть, но не загрузилась,
 * жест сам не засчитываем: result() = null, а modelUnavailable() = true ([ModelAvailabilityReporting]) —
 * приложение переводит задание в тренировку без ИИ. Так же на iOS.
 *
 * start/stop вызываются из главного потока, submit/result из потока камеры.
 */
class MediaPipeSignRecognizer internal constructor(
    private val loader: ModelLoader,
    /** Модели по порядку проверки: первая — основная. */
    models: List<ModelFiles>,
    private val config: SessionConfig,
) : SignRecognizer, ModelAvailabilityReporting {
    constructor(
        context: Context,
        modelAsset: String = ALPHABET.model,
        labelsAsset: String = ALPHABET.labels,
        /** Модели после основной; по умолчанию слова главы 2. */
        extraModels: List<ModelFiles> = listOf(WORDS),
        config: SessionConfig = SessionConfig(),
    ) : this(AssetModelLoader(context.applicationContext), listOf(ModelFiles(modelAsset, labelsAsset)) + extraModels, config)

    /** Пара файлов модели в assets. */
    data class ModelFiles(val model: String, val labels: String)

    /** Модель и её состояние: labels читаются один раз, классификатор при первом жесте этой модели. */
    private inner class Slot(val files: ModelFiles) {
        val labels: ModelLabels? by lazy {
            runCatching { ModelLabels.parse(loader.readText(files.labels)) }
                .onFailure { Log.e(TAG, "не прочитать ${files.labels}", it) }.getOrNull()
        }
        var classifier: LoadedClassifier? = null
        var loadFailed = false
    }

    private val slots = models.map { Slot(it) }
    private var detector: FrameDetector? = null
    private var detectorFailed = false
    private val catalog: SignCatalog by lazy {
        runCatching { SignCatalog.parseCsv(loader.readText("signs.csv")) }
            .onFailure { Log.e(TAG, "не прочитать signs.csv", it) }.getOrDefault(SignCatalog(emptyMap()))
    }
    private var lastDetectMs = 0L
    private var lastFrameInfo = ""

    private var session: RecognitionSession? = null
    private var fallback: FallbackSession? = null
    private var targetSignId: String? = null
    /** Модель текущего жеста есть, но не загрузилась: проверять нечем. */
    private var unavailable = false

    @Synchronized
    override fun start(targetSignId: String) {
        this.targetSignId = targetSignId
        session = null
        fallback = null
        unavailable = false
    }

    @Synchronized
    override fun submit(frame: FrameInput) {
        val target = targetSignId ?: return
        if (unavailable) return
        if (session == null && fallback == null) begin(target)
        fallback?.let { it.onFrame(); return }
        if (session == null) return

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
        unavailable = false
    }

    @Synchronized
    override fun modelUnavailable(): Boolean = unavailable

    /** Освободить модели (например, при закрытии экрана). После этого можно снова вызвать start. */
    @Synchronized
    fun close() {
        stop()
        detector?.close()
        detector = null
        slots.forEach { it.classifier?.close(); it.classifier = null }
    }

    private fun begin(target: String) {
        val found = slots.firstNotNullOfOrNull { slot ->
            slot.labels?.let { labels -> catalog.classIndex(target, labels)?.let { Triple(slot, labels, it) } }
        }
        if (found == null) {
            Log.i(TAG, "ни одна модель не знает жест $target, засчитываем как заглушка")
            fallback = FallbackSession()
            return
        }
        val (slot, labels, index) = found
        if (!ensureModels(slot, labels)) {
            Log.e(TAG, "модель ${slot.files.model} не загрузилась: жест $target без проверки ИИ")
            unavailable = true
            return
        }
        session = RecognitionSession(index, labels.classes, labels.thresholdFor(index), slot.classifier!!,
            config.copy(modelFrames = labels.frames, poseOptional = labels.pose_optional)) { e ->
            // Отладка: adb logcat -s SignRecognizer
            Log.d(TAG, "цель=${labels.classes[index]} score=%.2f top=%s(%.2f)%s рука %d/%d кадров, подряд %d, MediaPipe %d мс | %s"
                .format(e.score, e.top, e.topProb, if (e.mirrored) " зеркало" else "", e.handFrames, e.windowFrames,
                    e.streak, lastDetectMs, lastFrameInfo))
        }
        Log.i(TAG, "проверяем $target -> «${labels.classes[index]}» (${slot.files.model}), порог ${labels.thresholdFor(index)}")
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

    private fun ensureModels(slot: Slot, labels: ModelLabels): Boolean {
        if (detector != null && slot.classifier != null) return true
        if (detectorFailed || slot.loadFailed) return false
        if (detector == null) {
            detector = runCatching { loader.detector() }
                .onFailure { detectorFailed = true; Log.e(TAG, "не загрузился MediaPipe, проверка ИИ недоступна", it) }
                .getOrNull() ?: return false
        }
        slot.classifier = runCatching { loader.classifier(slot.files.model, labels.classes.size) }
            .onFailure { slot.loadFailed = true; Log.e(TAG, "не загрузилась ${slot.files.model}, проверка ИИ недоступна", it) }
            .getOrNull()
        return slot.classifier != null
    }

    companion object {
        private const val TAG = "SignRecognizer"

        /** Буквы дактиля (Bukva + Slovo). */
        val ALPHABET = ModelFiles("models/alphabet_v2.tflite", "models/alphabet_v2.labels.json")

        /**
         * 13 слов главы 2 (Б8: Slovo, предобучение на буквах Bukva, ансамбль двух моделей; ml/datasets/slovo_words.csv).
         * «нет» и «спасибо» в Slovo нет — модель их не знает, в уроке это тренировка без проверки ИИ.
         */
        val WORDS = ModelFiles("models/words_v2.tflite", "models/words_v2.labels.json")

        /** Все модели по умолчанию, в порядке проверки (для покрытия в app/). */
        val DEFAULT_MODELS = listOf(ALPHABET, WORDS)
    }
}
