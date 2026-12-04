import Foundation
import os
import RecognitionAPI
import RecognitionCore

// Перенос Android MediaPipeSignRecognizer.kt: кадр -> MediaPipe -> признаки v1 -> модель TFLite -> SignResult.
//
// Подключение в приложении — одна строка в RecognizerProvider.create(): `MediaPipeSignRecognizer(signsCsv:)`.
// Тяжёлые модели загружаются при первом кадре в потоке камеры, не в главном потоке.
// Если модель не знает жест (например, слово) или что-то не загрузилось,
// ведём себя как FakeSignRecognizer, чтобы урок не ломался.
//
// start/stop вызываются из главного потока, submit/result — из потока камеры.
//
// Модель alphabet_v2 обучена на Bukva: только для тестов, в релиз не идёт (см. README.md).
public final class MediaPipeSignRecognizer: SignRecognizer {
    public static let modelName = "alphabet_v2"

    private let signsCsv: URL
    private let models: URL?
    private var config: SessionConfig
    private let lock = NSLock()
    private let log = Logger(subsystem: "com.signora.recognition", category: "SignRecognizer")

    private var detector: LandmarkDetector?
    private var classifier: TfliteClassifier?
    private lazy var labels: ModelLabels? = {
        do { return try ModelLabels.parse(Data(contentsOf: try modelFile("\(Self.modelName).labels.json"))) }
        catch { log.error("не прочитать labels.json: \(String(describing: error))"); return nil }
    }()
    private lazy var catalog: SignCatalog = {
        do { return try SignCatalog.parseCsv(String(contentsOf: signsCsv, encoding: .utf8)) }
        catch { log.error("не прочитать signs.csv: \(String(describing: error))"); return SignCatalog([:]) }
    }()
    private var loadFailed = false

    private var session: RecognitionSession?
    private var fallback: FallbackSession?
    private var targetSignId: String?

    /// signsCsv: content/signs.csv из бандла приложения (связь signId -> класс модели).
    public init(signsCsv: URL, config: SessionConfig = SessionConfig()) {
        self.signsCsv = signsCsv
        self.config = config
        self.models = Bundle.module.url(forResource: "Models", withExtension: nil)
    }

    public func start(targetSignId: String) {
        lock.lock(); defer { lock.unlock() }
        self.targetSignId = targetSignId
        session = nil
        fallback = nil
    }

    public func submit(_ frame: FrameInput) {
        lock.lock(); defer { lock.unlock() }
        guard let target = targetSignId else { return }
        if session == nil && fallback == nil { begin(target) }
        if let fallback { fallback.onFrame(); return }
        guard let detector, let session else { return }
        do {
            let d = try detector.detect(frame.pixels, rotationDegrees: frame.rotationDegrees, timestampMs: frame.timestampMs)
            session.onFrame(timestampMs: frame.timestampMs, frame: d.frame, aspect: d.aspect)
        } catch {
            log.error("MediaPipe не обработал кадр: \(String(describing: error))")
        }
    }

    public func result() -> SignResult? {
        lock.lock(); defer { lock.unlock() }
        return session?.result() ?? fallback?.result()
    }

    public func stop() {
        lock.lock(); defer { lock.unlock() }
        targetSignId = nil
        session = nil
        fallback = nil
    }

    /// Освободить модели (например, при закрытии экрана). После этого можно снова вызвать start.
    public func close() {
        stop()
        lock.lock(); defer { lock.unlock() }
        detector = nil
        classifier = nil
    }

    /// Знает ли модель этот жест (для отладки и тестов).
    public func knows(_ signId: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard let labels else { return false }
        return catalog.classIndex(signId, labels) != nil
    }

    private func begin(_ target: String) {
        let index = labels.flatMap { catalog.classIndex(target, $0) }
        guard let labels, let index, ensureModels(labels), let classifier else {
            if labels != nil && index == nil { log.info("модель не знает жест \(target), засчитываем как заглушка") }
            fallback = FallbackSession()
            return
        }
        var c = config
        c.modelFrames = labels.frames
        c.poseOptional = labels.pose_optional
        let name = labels.classes[index]
        session = RecognitionSession(targetIndex: index, classes: labels.classes, threshold: labels.threshold,
                                     classifier: classifier, config: c) { [log] e in
            log.debug("цель=\(name) score=\(e.score) top=\(e.top)(\(e.topProb))\(e.mirrored ? " зеркало" : "") рука \(e.handFrames)/\(e.windowFrames), подряд \(e.streak)")
        }
        log.info("проверяем \(target) -> «\(name)», порог \(labels.threshold)")
    }

    private func ensureModels(_ labels: ModelLabels) -> Bool {
        if detector != nil && classifier != nil { return true }
        if loadFailed { return false }
        do {
            if detector == nil {
                detector = try LandmarkDetector(handModel: try modelFile("hand_landmarker.task"),
                                                poseModel: try modelFile("pose_landmarker_full.task"))
            }
            if classifier == nil {
                classifier = try TfliteClassifier(modelURL: try modelFile("\(Self.modelName).tflite"),
                                                  frames: labels.frames, numClasses: labels.classes.count)
            }
            return true
        } catch {
            loadFailed = true
            log.error("не загрузились модели, работаем как заглушка: \(String(describing: error))")
            return false
        }
    }

    private func modelFile(_ name: String) throws -> URL {
        guard let url = models?.appendingPathComponent(name), FileManager.default.fileExists(atPath: url.path) else {
            throw RecognitionError.missingResource(name)
        }
        return url
    }
}

/// Файлы моделей внутри пакета (для тестов и отладки).
public enum RecognitionModels {
    public static func url(_ name: String) -> URL? {
        Bundle.module.url(forResource: "Models", withExtension: nil)?.appendingPathComponent(name)
    }
}
