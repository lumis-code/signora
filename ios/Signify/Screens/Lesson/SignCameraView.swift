import AVFoundation
import SwiftUI
import UIKit

/// Состояние камеры (CameraStatus на Android).
enum CameraStatus: Equatable { case noPermission(blocked: Bool), starting, streaming, failed }

/// Камера урока: фронтальная, кадры остаются на телефоне.
/// МЕСТО ИНТЕГРАЦИИ РАСПОЗНАВАНИЯ: `onFrame` получает каждый кадр (CVPixelBuffer BGRA + время).
/// Кадры для распознавания прямые (portrait) и без зеркала, как на Android; превью при этом зеркальное.
/// Кадры идут в SignCheck только во время проверки (LessonFlow.startCheck → cameraResult).
final class CameraModel: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    @Published private(set) var status: CameraStatus = .starting
    let session = AVCaptureSession()
    var onFrame: ((CVPixelBuffer, Int64) -> Void)?
    private let queue = DispatchQueue(label: "signify.camera")
    private var configured = false

    func start() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: run()
        case .notDetermined:
            status = .noPermission(blocked: false)
        default:
            status = .noPermission(blocked: true)
        }
    }

    func requestAccess() {
        AVCaptureDevice.requestAccess(for: .video) { granted in
            DispatchQueue.main.async { granted ? self.run() : (self.status = .noPermission(blocked: true)) }
        }
    }

    func retry() { status = .starting; run() }

    private func run() {
        status = .starting
        queue.async { [weak self] in
            guard let self else { return }
            if !self.configured {
                guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front)
                        ?? AVCaptureDevice.default(for: .video),
                      let input = try? AVCaptureDeviceInput(device: device), self.session.canAddInput(input) else {
                    DispatchQueue.main.async { self.status = .failed }
                    return
                }
                self.session.beginConfiguration()
                self.session.sessionPreset = .high
                self.session.addInput(input)
                let output = AVCaptureVideoDataOutput()
                output.alwaysDiscardsLateVideoFrames = true
                // MediaPipe на iOS принимает BGRA.
                output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
                output.setSampleBufferDelegate(self, queue: self.queue)
                if self.session.canAddOutput(output) { self.session.addOutput(output) }
                // Кадр прямой и не зеркальный: rotationDegrees = 0, mirrored = false (как вход модели на Android).
                if let c = output.connection(with: .video) {
                    if c.isVideoOrientationSupported { c.videoOrientation = .portrait }
                    if c.isVideoMirroringSupported { c.automaticallyAdjustsVideoMirroring = false; c.isVideoMirrored = false }
                }
                self.session.commitConfiguration()
                self.configured = true
            }
            self.session.startRunning()
            let running = self.session.isRunning
            DispatchQueue.main.async { self.status = running ? .streaming : .failed }
        }
    }

    func stop() {
        queue.async { [session] in if session.isRunning { session.stopRunning() } }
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

    var body: some View {
        Group {
            switch camera.status {
            case .streaming:
                // Кадр камеры — строго квадрат.
                ZStack {
                    SignifyColor.surfaceContainerHigh
                    CameraPreview(session: camera.session).accessibilityLabel(env.strings("camera_preview_cd"))
                }
                .aspectRatio(1, contentMode: .fit)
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
        .onAppear(perform: camera.start)
        .onDisappear(perform: camera.stop)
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
