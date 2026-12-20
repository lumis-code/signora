import Foundation
import os
import RecognitionAPI
import RecognitionCore

// Перенос Android MediaPipeSignRecognizer.kt: кадр -> MediaPipe -> признаки v1 -> модель TFLite -> SignResult.
//
// Подключение в приложении — одна строка в RecognizerProvider.create(): `MediaPipeSignRecognizer(signsCsv:)`.
// Моделей несколько (буквы, слова, список — SignModels.all). Жест проверяет первая модель, у которой есть его класс
// (gloss_ru из signs.csv = имя класса; буква «Я» и слово «я» различаются регистром). Классы, порог каждого класса
// (class_thresholds) и сглаживание — из labels.json модели.
// Тяжёлые модели загружаются при первом кадре в потоке камеры, не в главном потоке.
// Если ни одна модель не знает жест, ведём себя как FakeSignRecognizer, чтобы урок не ломался (в приложении такой
// жест и так идёт тренировкой). Если модель жеста есть, но не загрузилась, жест сам не засчитываем: result() = nil,
// а modelUnavailable() = true (ModelAvailabilityReporting) — приложение переводит задание в тренировку без ИИ.
//
// Все методы под одним замком; submit/result вызываются из потока камеры.
//
// Модели alphabet_v2 (Bukva) и words_v2 (Slovo) только для тестов, в релиз не идут (см. README.md).
public final class MediaPipeSignRecognizer: SignRecognizer, FrameQualityReporting, ModelAvailabilityReporting {
    /// Модель и её состояние: labels читаются один раз, классификатор — при первом жесте этой модели.
    private final class Slot {
        let name: String
        var labels: ModelLabels?
        var classifier: TfliteClassifier?
        var loadFailed = false
        init(name: String, labels: ModelLabels?) { self.name = name; self.labels = labels }
    }

    private let signsCsv: URL
    private let models: URL?
    private let config: SessionConfig
    private let lock = NSLock()
    private let log = Logger(subsystem: "com.signora.recognition", category: "SignRecognizer")

    private var detector: LandmarkDetector?
    private var detectorFailed = false
    private let modelNames: [String]
    private lazy var slots: [Slot] = modelNames.map { name in
        do { return Slot(name: name, labels: try ModelLabels.parse(Data(contentsOf: try modelFile(SignModels.labelsFile(name))))) }
        catch { log.error("не прочитать \(SignModels.labelsFile(name)): \(String(describing: error))"); return Slot(name: name, labels: nil) }
    }
    private lazy var catalog: SignCatalog = {
        do { return try SignCatalog.parseCsv(String(contentsOf: signsCsv, encoding: .utf8)) }
        catch { log.error("не прочитать signs.csv: \(String(describing: error))"); return SignCatalog([:]) }
    }()

    private var session: RecognitionSession?
    private var fallback: FallbackSession?
    private var targetSignId: String?
    private var poseRequired = false
    private var lastQuality: FrameQuality?
    /// Модель текущего жеста есть, но не загрузилась: проверять нечем.
    private var unavailable = false

    /// signsCsv: content/signs.csv из бандла приложения (связь signId -> класс модели).
    /// modelNames: модели по порядку проверки (по умолчанию буквы, потом слова — как на Android).
    public init(signsCsv: URL, modelNames: [String] = SignModels.all, config: SessionConfig = SessionConfig()) {
        self.signsCsv = signsCsv
        self.modelNames = modelNames
        self.config = config
        self.models = Bundle.module.url(forResource: "Models", withExtension: nil)
    }

    public func start(targetSignId: String) {
        lock.lock(); defer { lock.unlock() }
        self.targetSignId = targetSignId
        session = nil
        fallback = nil
        lastQuality = nil
        unavailable = false
    }

    public func submit(_ frame: FrameInput) {
        lock.lock(); defer { lock.unlock() }
        lastQuality = nil
        guard let target = targetSignId, !unavailable else { return }
        if session == nil && fallback == nil { begin(target) }
        if let fallback { fallback.onFrame(); return }
        guard let detector, let session else { return }
        do {
            let d = try detector.detect(frame.pixels, rotationDegrees: frame.rotationDegrees, timestampMs: frame.timestampMs)
            lastQuality = FrameQuality.of(d.frame, poseRequired: poseRequired)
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
        lastQuality = nil
        unavailable = false
    }

    public func modelUnavailable() -> Bool {
        lock.lock(); defer { lock.unlock() }
        return unavailable
    }

    /// Что MediaPipe нашёл в последнем кадре (для подсказок в камере); nil — кадр не разбирали.
    public func lastFrameQuality() -> FrameQuality? {
        lock.lock(); defer { lock.unlock() }
        return lastQuality
    }

    /// Освободить модели (например, при закрытии экрана). После этого можно снова вызвать start.
    public func close() {
        stop()
        lock.lock(); defer { lock.unlock() }
        detector = nil
        slots.forEach { $0.classifier = nil }
    }

    /// Знает ли какая-нибудь модель этот жест (для отладки и тестов).
    public func knows(_ signId: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        return catalog.pick(signId, slots.map(\.labels)) != nil
    }

    /// Какая модель проверяет жест (имя модели) или nil — тренировка без ИИ.
    public func model(for signId: String) -> String? {
        lock.lock(); defer { lock.unlock() }
        return catalog.pick(signId, slots.map(\.labels)).map { slots[$0.model].name }
    }

    private func begin(_ target: String) {
        guard let found = catalog.pick(target, slots.map(\.labels)) else {
            log.info("ни одна модель не знает жест \(target), засчитываем как заглушка")
            fallback = FallbackSession()
            return
        }
        let slot = slots[found.model]
        guard let labels = slot.labels, ensureModels(slot, labels), let classifier = slot.classifier else {
            log.error("модель \(slot.name) не загрузилась: жест \(target) без проверки ИИ")
            unavailable = true
            return
        }
        let index = found.index
        let c = labels.sessionConfig(config)
        poseRequired = !c.poseOptional
        let name = labels.classes[index]
        let threshold = labels.thresholdFor(index)
        session = RecognitionSession(targetIndex: index, classes: labels.classes, threshold: threshold,
                                     classifier: classifier, config: c) { [log] e in
            log.debug("цель=\(name) score=\(e.score) top=\(e.top)(\(e.topProb))\(e.mirrored ? " зеркало" : "") рука \(e.handFrames)/\(e.windowFrames), подряд \(e.streak)")
        }
        log.info("проверяем \(target) -> «\(name)» (\(self.slots[found.model].name)), порог \(threshold)")
    }

    private func ensureModels(_ slot: Slot, _ labels: ModelLabels) -> Bool {
        if detector != nil && slot.classifier != nil { return true }
        if detectorFailed || slot.loadFailed { return false }
        if detector == nil {
            do {
                detector = try LandmarkDetector(handModel: try modelFile("hand_landmarker.task"),
                                                poseModel: try modelFile("pose_landmarker_full.task"))
            } catch {
                detectorFailed = true
                log.error("не загрузился MediaPipe, проверка ИИ недоступна: \(String(describing: error))")
                return false
            }
        }
        do {
            slot.classifier = try TfliteClassifier(modelURL: try modelFile(SignModels.modelFile(slot.name)),
                                                   frames: labels.frames, numClasses: labels.classes.count)
            return true
        } catch {
            slot.loadFailed = true
            log.error("не загрузилась \(SignModels.modelFile(slot.name)), проверка ИИ недоступна: \(String(describing: error))")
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
