import AVFoundation
import RecognitionCore
import SwiftUI
import UIKit

/// Состояние камеры (CameraStatus на Android).
enum CameraStatus: Equatable { case noPermission(blocked: Bool), starting, streaming, failed }

/// Запуск и остановка AVCaptureSession (в тестах — подделка без камеры).
protocol CameraRunner: AnyObject {
    var session: AVCaptureSession { get }
    /// Настроить сессию (один раз) и запустить; `done(true)` в главном потоке, если камера пошла.
    func run(delegate: AVCaptureVideoDataOutputSampleBufferDelegate, done: @escaping (Bool) -> Void)
    func halt()
    /// Отцепить получателя кадров (урок закрыт): вывод камеры больше не держит CameraModel.
    func detachDelegate()
}

/// Настоящая фронтальная камера. Кадры для распознавания прямые (portrait) и без зеркала, как на Android.
/// Две очереди: на sessionQueue настройка, startRunning и stopRunning, на frameQueue — кадры. Распознаватель
/// грузит модели в первом кадре проверки (секунды), и остановка камеры (halt) не ждёт этого.
final class AVCameraRunner: CameraRunner {
    let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "signify.camera.session")
    private let frameQueue = DispatchQueue(label: "signify.camera.frames")
    // Только на sessionQueue.
    private var output: AVCaptureVideoDataOutput?

    func run(delegate: AVCaptureVideoDataOutputSampleBufferDelegate, done: @escaping (Bool) -> Void) {
        sessionQueue.async { [weak self] in
            guard let self else { return }
            if self.output == nil {
                guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front)
                        ?? AVCaptureDevice.default(for: .video),
                      let input = try? AVCaptureDeviceInput(device: device), self.session.canAddInput(input) else {
                    DispatchQueue.main.async { done(false) }
                    return
                }
                self.session.beginConfiguration()
                self.session.sessionPreset = .high
                self.session.addInput(input)
                let output = AVCaptureVideoDataOutput()
                output.alwaysDiscardsLateVideoFrames = true
                // MediaPipe на iOS принимает BGRA.
                output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
                if self.session.canAddOutput(output) { self.session.addOutput(output) }
                // Кадр прямой и не зеркальный: rotationDegrees = 0, mirrored = false (как вход модели на Android).
                if let c = output.connection(with: .video) {
                    if c.isVideoOrientationSupported { c.videoOrientation = .portrait }
                    if c.isVideoMirroringSupported { c.automaticallyAdjustsVideoMirroring = false; c.isVideoMirrored = false }
                }
                self.session.commitConfiguration()
                self.output = output
            }
            // Получатель кадров ставится при каждом запуске: после detachDelegate камеру можно запустить снова.
            self.output?.setSampleBufferDelegate(delegate, queue: self.frameQueue)
            if !self.session.isRunning { self.session.startRunning() }
            let running = self.session.isRunning
            DispatchQueue.main.async { done(running) }
        }
    }

    func halt() {
        sessionQueue.async { [session] in if session.isRunning { session.stopRunning() } }
    }

    func detachDelegate() {
        sessionQueue.async { [weak self] in self?.output?.setSampleBufferDelegate(nil, queue: nil) }
    }
}

/// Камера урока: фронтальная, кадры остаются на телефоне. Одна на весь урок (LessonScreen), а не на задание:
/// при смене задания с камерой на задание с камерой сессия не пересоздаётся и не останавливается (Н4).
/// Окна камеры в заданиях вызывают attach/detach; камера гаснет, только когда окон нет дольше stopDelay
/// (переход между заданиями короче), и сразу — при закрытии урока (shutdown).
/// МЕСТО ИНТЕГРАЦИИ РАСПОЗНАВАНИЯ: `onFrame` получает каждый кадр (CVPixelBuffer BGRA + время).
/// Кадры идут в SignCheck только во время проверки (LessonFlow.startCheck → cameraResult).
final class CameraModel: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    /// Сколько ждать после ухода последнего окна камеры, прежде чем её выключить.
    static let stopDelay: TimeInterval = 0.6

    @Published private(set) var status: CameraStatus = .starting
    /// Подсказка по кадру (Б7): обновляется из потока камеры через publish(_:).
    @Published private(set) var advice = SignCheck.Advice()
    var session: AVCaptureSession { runner.session }
    /// Вызывается в потоке камеры.
    var onFrame: ((CVPixelBuffer, Int64) -> Void)?

    private let runner: CameraRunner
    private let authorization: () -> AVAuthorizationStatus
    private let schedule: (TimeInterval, DispatchWorkItem) -> Void
    /// Системный вопрос о камере (в тестах — подделка).
    private let requestPermission: (@escaping @Sendable (Bool) -> Void) -> Void
    /// Сколько окон камеры сейчас на экране.
    private(set) var users = 0
    /// Камера запущена или запускается.
    private(set) var running = false
    private var pendingStop: DispatchWorkItem?
    /// Последняя отправленная подсказка (только поток камеры).
    private var sentAdvice = SignCheck.Advice()

    init(runner: CameraRunner = AVCameraRunner(),
         authorization: @escaping () -> AVAuthorizationStatus = { AVCaptureDevice.authorizationStatus(for: .video) },
         schedule: @escaping (TimeInterval, DispatchWorkItem) -> Void = { DispatchQueue.main.asyncAfter(deadline: .now() + $0, execute: $1) },
         requestPermission: @escaping (@escaping @Sendable (Bool) -> Void) -> Void = { AVCaptureDevice.requestAccess(for: .video, completionHandler: $0) }) {
        self.runner = runner
        self.authorization = authorization
        self.schedule = schedule
        self.requestPermission = requestPermission
    }

    /// Окно камеры появилось на экране (главный поток).
    func attach() {
        users += 1
        pendingStop?.cancel()
        pendingStop = nil
        start()
    }

    /// Окно камеры ушло с экрана. Камеру гасим с задержкой: следующее задание может снова её показать.
    func detach() {
        users = max(users - 1, 0)
        guard users == 0, running else { return }
        let work = DispatchWorkItem { [weak self] in
            guard let self, self.users == 0 else { return }
            self.stopNow()
        }
        pendingStop?.cancel()
        pendingStop = work
        schedule(Self.stopDelay, work)
    }

    /// Урок закрыт: выключить камеру сразу.
    func shutdown() {
        pendingStop?.cancel()
        pendingStop = nil
        users = 0
        stopNow()
        // Вывод камеры держит получателя кадров: отцепляем, чтобы CameraModel ушёл вместе с уроком.
        runner.detachDelegate()
    }

    func start() {
        switch authorization() {
        case .authorized: run()
        case .notDetermined: status = .noPermission(blocked: false)
        default: status = .noPermission(blocked: true)
        }
    }

    func requestAccess() {
        requestPermission { [weak self] granted in
            DispatchQueue.main.async { self?.accessAnswered(granted) }
        }
    }

    /// Ответ на вопрос о камере (главный поток). Пока ученик отвечал, окно камеры могло уйти (урок закрыт,
    /// задание пропущено): тогда камеру не включаем — её включит следующее окно.
    func accessAnswered(_ granted: Bool) {
        guard granted else {
            status = .noPermission(blocked: true)
            return
        }
        if users > 0 { run() }
    }

    func retry() {
        running = false
        run()
    }

    private func run() {
        guard !running else { return }
        running = true
        status = .starting
        runner.run(delegate: self) { [weak self] ok in
            guard let self, self.running else { return }
            self.status = ok ? .streaming : .failed
            if !ok { self.running = false }
        }
    }

    private func stopNow() {
        pendingStop = nil
        guard running else { return }
        running = false
        status = .starting
        runner.halt()
    }

    /// Режим просмотра: подсказка сразу, без кадров (CameraModel.preview).
    func showPreview(_ advice: SignCheck.Advice) {
        self.advice = advice
    }

    /// Подсказка по кадру из потока камеры: в главный поток уходит, только если поменялась.
    func publish(_ advice: SignCheck.Advice) {
        guard advice != sentAdvice else { return }
        sentAdvice = advice
        DispatchQueue.main.async { [weak self] in self?.advice = advice }
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let onFrame, let pixels = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let t = CMSampleBufferGetPresentationTimeStamp(sampleBuffer)
        onFrame(pixels, Int64(CMTimeGetSeconds(t) * 1000))
    }
}

/// Превью камеры (AVCaptureVideoPreviewLayer).
private struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession
    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var preview: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }
    func makeUIView(context: Context) -> PreviewView {
        let v = PreviewView()
        v.preview.session = session
        v.preview.videoGravity = .resizeAspectFill
        return v
    }
    func updateUIView(_ uiView: PreviewView, context: Context) {}
}

/// Окно камеры в задании: разрешение, запуск, ошибка — с понятными действиями (SignCameraView.kt).
struct SignCameraView: View {
    @ObservedObject var camera: CameraModel
    let onSkip: (() -> Void)?
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.openURL) private var openURL
    @Environment(\.signifyReduceMotion) private var reduceMotion

    var body: some View {
        Group {
            switch camera.status {
            case .streaming:
                // Кадр камеры — строго квадрат.
                ZStack(alignment: .bottom) {
                    SignifyColor.surfaceContainerHigh
                    CameraPreview(session: camera.session).accessibilityLabel(env.strings("camera_preview_cd"))
                    if let hint = camera.advice.hint {
                        CameraHintBanner(hint: hint, notCounted: camera.advice.restartedForBadFrame)
                            .padding(Spacing.sm)
                            .transition(MotionTransition.appear(reduceMotion: reduceMotion))
                    }
                }
                .aspectRatio(1, contentMode: .fit)
                .animation(MotionPreset.appear.animation(reduceMotion: reduceMotion), value: camera.advice.hint)
            case .starting:
                VStack(spacing: Spacing.sm) {
                    ProgressView().tint(SignifyColor.primary)
                    Text(env.strings("camera_starting")).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
                }
                .padding(Spacing.md)
                .frame(maxWidth: .infinity)
                .minAspectRatio(1)
            case .failed:
                message(env.strings("camera_failed"), primary: (env.strings("camera_retry"), camera.retry))
            case .noPermission(let blocked):
                message(env.strings(blocked ? "camera_blocked" : "camera_ask"),
                        primary: blocked ? (env.strings("camera_open_settings"), {
                            if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                        }) : (env.strings("camera_allow"), camera.requestAccess))
            }
        }
        .background(SignifyColor.surfaceContainerHigh)
        .clipShape(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous))
        // Камера одна на урок: окно только сообщает, что оно на экране (Н4).
        .onAppear(perform: camera.attach)
        .onDisappear(perform: camera.detach)
    }

    /// Сообщение с действиями. Не ниже квадрата, а с крупным шрифтом блок растёт, и кнопки не обрезаются.
    private func message(_ text: String, primary: (String, () -> Void)) -> some View {
        VStack(spacing: Spacing.sm) {
            Text(text).multilineTextAlignment(.center).foregroundStyle(SignifyColor.onSurface).paragraph()
            PrimaryButton(primary.0, action: primary.1)
            if let onSkip { QuietButton(env.strings("camera_skip_task"), action: onSkip) }
        }
        .padding(Spacing.md)
        .frame(maxWidth: .infinity)
        .minAspectRatio(1)
    }
}

/// Подсказка поверх камеры с барсом: что поправить в кадре (Б7). Ключ строки — CameraHint.stringKey.
/// При крупном шрифте барс меньше, а строки ограничены (CameraHintFit): подсказка не вылезает за квадрат камеры (Н6).
struct CameraHintBanner: View {
    let hint: CameraHint
    var notCounted = false
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let compact = typeSize.isAccessibilitySize
        HStack(spacing: Spacing.sm) {
            // Барс — украшение: VoiceOver читает только подсказку.
            Mascot(hint.mascot, size: compact ? MascotSize.cameraHintCompact : MascotSize.cameraHint, animated: false)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Text(env.strings(hint.stringKey)).font(SignifyFont.titleSmall()).foregroundStyle(SignifyColor.onTooltip)
                    .lineLimit(compact ? CameraHintFit.titleLines : nil)
                    .minimumScaleFactor(compact ? CameraHintFit.minScale : 1)
                    .paragraph()
                if notCounted {
                    Text(env.strings("camera_hint_not_counted")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onTooltip)
                        .lineLimit(compact ? CameraHintFit.noteLines : nil)
                        .minimumScaleFactor(compact ? CameraHintFit.minScale : 1)
                        .paragraph()
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(Spacing.sm)
        .background(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).fill(SignifyColor.cameraHint))
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }
}

/// Режим просмотра (скриншоты в CI): подсказка поверх камеры без настоящей камеры (Н6).
/// `-route camerahint:<hands|light|distance|not_counted>` — задание с камерой и эта подсказка.
struct CameraHintPreview: Equatable {
    static let prefix = "camerahint:"
    let advice: SignCheck.Advice

    init?(route: String) {
        guard route.hasPrefix(Self.prefix) else { return nil }
        switch route.dropFirst(Self.prefix.count) {
        case "hands": advice = SignCheck.Advice(hint: .showHands)
        case "light": advice = SignCheck.Advice(hint: .moreLight)
        case "distance": advice = SignCheck.Advice(hint: .stepBack)
        // Попытка начата заново из-за плохого кадра: две строки — самая высокая подсказка.
        case "not_counted": advice = SignCheck.Advice(hint: .moreLight, restartedForBadFrame: true)
        default: return nil
        }
    }

    /// Окно камеры в задании. На SE с крупным шрифтом квадрат камеры ниже края экрана, поэтому в режиме просмотра
    /// задание прокручивается к нему, и подсказка попадает на снимок.
    static let cameraWindowId = "camera-window"
}

/// Камера режима просмотра: сразу «идёт», кадров не даёт, настоящую камеру не включает.
private final class PreviewCameraRunner: CameraRunner {
    let session = AVCaptureSession()
    func run(delegate: AVCaptureVideoDataOutputSampleBufferDelegate, done: @escaping (Bool) -> Void) { done(true) }
    func halt() {}
    func detachDelegate() {}
}

extension CameraModel {
    /// Камера для режима просмотра с готовой подсказкой (-route camerahint:…).
    static func preview(_ advice: SignCheck.Advice) -> CameraModel {
        let camera = CameraModel(runner: PreviewCameraRunner(), authorization: { .authorized })
        camera.showPreview(advice)
        return camera
    }
}

extension CameraHint {
    /// Строка подсказки (ios/strings, на Android таких строк пока нет).
    var stringKey: String {
        switch self {
        case .moreLight: "camera_hint_light"
        case .showHands: "camera_hint_hands"
        case .stepBack: "camera_hint_back"
        }
    }

    /// Барс подсказывает: поднятый палец — совет, вопрос — «где руки?».
    var mascot: MascotPose {
        switch self {
        case .moreLight: .sleepy
        case .showHands: .question
        case .stepBack: .finger
        }
    }
}
