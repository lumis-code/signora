import CoreVideo
import Foundation
import RecognitionAPI
import RecognitionCore
import SignifyCore

/// Адаптер между камерой урока и распознавателем Алихана (перенос Android SignCheck.kt).
/// Экран урока знает только SignCheck и CheckResult; распознаватель выбирается в RecognizerProvider.
///
/// Ещё SignCheck следит за кадром (Б7): яркость считает сам, кисти и плечи берёт у распознавателя
/// (FrameQualityReporting, если он умеет). По ним — подсказка в камере («Включи свет», «Покажи руки в кадре»,
/// «Отойди чуть дальше»). Если неудача пришла, когда кадр почти всю попытку был плохим, это не ошибка
/// ученика: попытка не тратится, проверка начинается заново.
final class SignCheck {
    /// Что показать в камере: подсказка по кадру и была ли попытка начата заново из-за плохого кадра.
    struct Advice: Equatable {
        var hint: CameraHint?
        var restartedForBadFrame = false
    }

    /// Чем закончилась проверка.
    enum Outcome: Equatable {
        /// Распознаватель решил: засчитан жест или нет.
        case result(CheckResult)
        /// Модель жеста не загрузилась: проверить нечем, задание идёт тренировкой без ИИ.
        case aiUnavailable

        var checkResult: CheckResult? {
            if case .result(let r) = self { return r }
            return nil
        }
    }

    /// Как часто мерить яркость кадра (мс): чаще не нужно, свет меняется медленно.
    static let brightnessEveryMs: Int64 = 250

    /// Для какой проверки запущен распознаватель (номер проверки = generation).
    private struct Started { let generation: Int }

    private let recognizer: SignRecognizer
    /// Выгрузить модели распознавателя (RecognizerProvider.release). Зовётся под frameLock, когда проверки нет.
    private let release: (SignRecognizer) -> Void
    /// Долгий замок: работа с распознавателем (submit при первом кадре грузит модели — это секунды).
    /// Берёт только поток камеры; главный поток его не ждёт (stop пробует взять без ожидания).
    private let frameLock = NSLock()
    /// Короткий замок: что хочет экран (wanted, generation) и подсказки. Под ним распознаватель не вызывается.
    private let stateLock = NSLock()
    /// Фоновая остановка распознавателя, когда поток камеры занят им (stop не блокирует главный поток).
    private let cleanup = DispatchQueue(label: "com.signora.signcheck.cleanup")

    // Под stateLock.
    /// Какой жест проверять; nil — проверки нет.
    private var wanted: String?
    /// Растёт при каждом start/stop/перезапуске: результат старой проверки не засчитывается в новой.
    private var generation = 0
    private var advisor = FrameAdvisor()
    private var restarted = false

    // Под frameLock.
    private var started: Started?
    private var lastBrightnessMs: Int64?

    init(_ recognizer: SignRecognizer, release: @escaping (SignRecognizer) -> Void = { _ in }) {
        self.recognizer = recognizer
        self.release = release
    }

    /// «Я готов» (главный поток). Распознаватель запускается с первым кадром проверки в потоке камеры.
    func start(_ signId: String) {
        stateLock.lock(); defer { stateLock.unlock() }
        wanted = signId
        generation += 1
        advisor.resetAttempt()
        restarted = false
    }

    /// Кадр с камеры (поток камеры): прямой (portrait), без зеркала. Возвращает итог, когда распознаватель решил
    /// или когда проверить нечем (модель не загрузилась).
    func onFrame(_ pixels: CVPixelBuffer, timestampMs: Int64) -> Outcome? {
        frameLock.lock(); defer { frameLock.unlock() }
        let brightness = measureBrightness(pixels, timestampMs)
        guard let current = syncRecognizerLocked() else {
            stateLock.lock(); advisor.onFrame(timestampMs: timestampMs, brightness: brightness, quality: nil); stateLock.unlock()
            return nil
        }
        recognizer.submit(FrameInput(timestampMs: timestampMs, pixels: pixels, rotationDegrees: 0, mirrored: false))
        let quality = (recognizer as? FrameQualityReporting)?.lastFrameQuality()
        let unavailable = (recognizer as? ModelAvailabilityReporting)?.modelUnavailable() == true
        let r = unavailable ? nil : recognizer.result()

        stateLock.lock()
        // Пока шёл submit, экран мог остановить или начать проверку заново: тогда этот итог уже не нужен.
        let stale = current.generation != generation
        advisor.onFrame(timestampMs: timestampMs, brightness: brightness, quality: stale ? nil : quality)
        var outcome: Outcome?
        if stale {
            // Итог старой проверки отбрасываем.
        } else if unavailable {
            outcome = .aiUnavailable
            finishLocked()
        } else if let r {
            if !r.passed && advisor.attemptWasBadFrame {
                // Плохой кадр — не ошибка ученика: попытку не тратим, проверяем заново (распознаватель перезапустится ниже).
                generation += 1
                advisor.resetAttempt()
                restarted = true
            } else {
                outcome = .result(Self.toCheckResult(r))
                finishLocked()
            }
        }
        stateLock.unlock()
        // Остановить распознаватель (решено, остановлено экраном) или перезапустить (плохой кадр).
        syncRecognizerLocked()
        return outcome
    }

    /// Подсказка по последним кадрам (поток камеры или главный).
    var advice: Advice {
        stateLock.lock(); defer { stateLock.unlock() }
        return Advice(hint: advisor.hint, restartedForBadFrame: restarted)
    }

    /// Остановить проверку (главный поток). Не ждёт поток камеры: если тот сейчас в распознавателе
    /// (например, грузит модели), распознаватель остановится в фоне, как только замок освободится.
    func stop() {
        stateLock.lock()
        finishLocked()
        stateLock.unlock()
        if frameLock.try() {
            syncRecognizerLocked()
            frameLock.unlock()
        } else {
            cleanup.async { [weak self] in
                guard let self else { return }
                self.frameLock.lock(); defer { self.frameLock.unlock() }
                self.syncRecognizerLocked()
            }
        }
    }

    /// Освободить память моделей (урок закрыт, приложение в фоне, система просит память). Не ждёт поток камеры:
    /// выгрузка идёт в фоне, когда он выйдет из распознавателя. Если идёт проверка, модели не трогаем.
    /// Следующая проверка загрузит модели заново (распознаватель запустится с первым кадром).
    func releaseModels() {
        cleanup.async { [weak self] in
            guard let self else { return }
            self.frameLock.lock(); defer { self.frameLock.unlock() }
            // Сначала остановить распознаватель, если экран уже не проверяет; идёт проверка — выходим.
            guard self.syncRecognizerLocked() == nil else { return }
            self.release(self.recognizer)
        }
    }

    /// Дождаться фоновых остановок и выгрузок (для тестов).
    func waitForCleanup() {
        cleanup.sync {}
    }

    /// Под stateLock: проверки больше нет.
    private func finishLocked() {
        if wanted != nil { generation += 1 }
        wanted = nil
        restarted = false
    }

    /// Под frameLock: привести распознаватель к тому, что хочет экран. Возвращает текущую проверку или nil.
    @discardableResult
    private func syncRecognizerLocked() -> Started? {
        stateLock.lock()
        let want = wanted
        let gen = generation
        stateLock.unlock()
        if let s = started, s.generation == gen { return s }
        if started != nil {
            recognizer.stop()
            started = nil
        }
        guard let want else { return nil }
        recognizer.start(targetSignId: want)
        let s = Started(generation: gen)
        started = s
        return s
    }

    /// Средняя яркость кадра раз в brightnessEveryMs, иначе nil.
    private func measureBrightness(_ pixels: CVPixelBuffer, _ timestampMs: Int64) -> Float? {
        if let last = lastBrightnessMs, timestampMs - last < Self.brightnessEveryMs, timestampMs >= last { return nil }
        guard CVPixelBufferGetPixelFormatType(pixels) == kCVPixelFormatType_32BGRA else { return nil }
        lastBrightnessMs = timestampMs
        CVPixelBufferLockBaseAddress(pixels, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pixels, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(pixels) else { return nil }
        return FrameBrightness.meanLuma(bgra: base, width: CVPixelBufferGetWidth(pixels), height: CVPixelBufferGetHeight(pixels),
                                        bytesPerRow: CVPixelBufferGetBytesPerRow(pixels))
    }

    /// SignResult (контракт) → CheckResult (логика обучения).
    static func toCheckResult(_ r: SignResult) -> CheckResult {
        CheckResult(recognized: r.passed, confidence: min(max(r.score, 0), 1), hints: r.hint.map { [$0] } ?? [])
    }
}
