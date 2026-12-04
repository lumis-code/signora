import SwiftUI
import UIKit

/// Позы барса. Картинки — те же PNG, что на Android (app/src/main/res/drawable-nodpi), в бандле без копий.
/// Пропорции — из Android (MascotPose.aspect): рамка повторяет картинку, ничего не обрезается и не растягивается.
enum MascotPose: String, CaseIterable {
    case hello = "mascot_hello", reading = "mascot_reading", sleeping = "mascot_sleeping", cheer = "mascot_cheer"
    case thinking = "mascot_thinking", question = "mascot_question", judging = "mascot_judging", mindBlown = "mascot_mindblown"
    case sad = "mascot_sad", oops = "mascot_oops", finger = "mascot_finger", cry = "mascot_cry", sleepy = "mascot_sleepy"

    /// Описание для VoiceOver: та же строка, что на Android.
    var descriptionKey: String { rawValue }

    /// Ширина / высота картинки.
    var aspect: CGFloat {
        switch self {
        case .hello: 523 / 640
        case .reading: 348 / 360
        case .sleeping: 521 / 277
        case .cheer: 529 / 640
        case .thinking: 441 / 640
        case .question: 446 / 640
        case .judging: 469 / 640
        case .mindBlown: 500 / 640
        case .sad: 498 / 640
        case .oops: 472 / 640
        case .sleepy: 464 / 640
        case .finger: 493 / 640
        case .cry: 614 / 640
        }
    }
}

/// Маскот. `size` — большая сторона картинки (как на Android). По умолчанию спокойно «дышит».
struct Mascot: View {
    let pose: MascotPose
    var size: CGFloat = 160
    var animated = true
    @EnvironmentObject private var env: AppEnvironment

    init(_ pose: MascotPose, size: CGFloat = 160, animated: Bool = true) {
        self.pose = pose; self.size = size; self.animated = animated
    }

    /// Старое имя параметра (каркас).
    init(pose: MascotPose, height: CGFloat) { self.init(pose, size: height) }

    var body: some View {
        let w = pose.aspect >= 1 ? size : size * pose.aspect
        let h = pose.aspect >= 1 ? size / pose.aspect : size
        // Картинки лежат в бандле файлами (не в каталоге ассетов), поэтому через UIImage(named:).
        Image(uiImage: UIImage(named: pose.rawValue) ?? UIImage())
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: w, height: h)
            .gentleFloat(animated)
            .accessibilityLabel(env.strings(pose.descriptionKey))
    }
}

/// Логотип Signify: плитка + надпись (BrandLogo на Android). Картинки — из Android, пропорции сохранены.
struct BrandLogo: View {
    var height: CGFloat = 36
    var body: some View {
        HStack(spacing: height / 4) {
            Image(uiImage: UIImage(named: "brand_logo_tile") ?? UIImage()).resizable().interpolation(.high).scaledToFit()
                .frame(width: height * 296 / 302, height: height)
            Image(uiImage: UIImage(named: "brand_wordmark") ?? UIImage()).resizable().interpolation(.high).scaledToFit()
                .frame(width: height * 0.8 * 412 / 150, height: height * 0.8)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Signify")
    }
}

/// Три состояния экрана с данными: загрузка, ошибка, пусто (States.kt).
struct LoadingView: View {
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.md) {
            Mascot(.thinking, size: 140)
            ProgressView().tint(SignifyColor.primary)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(env.strings("loading"))
    }
}

struct EmptyStateView: View {
    let text: String
    var body: some View {
        VStack(spacing: Spacing.md) {
            Mascot(.question, size: 140, animated: false)
            Text(text).font(SignifyFont.titleMedium()).multilineTextAlignment(.center)
        }
        .padding(Spacing.lg)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct ErrorStateView: View {
    let retry: (() -> Void)?
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            Mascot(.cry, size: 140, animated: false)
            Text(env.strings("error_title")).font(SignifyFont.titleLarge()).multilineTextAlignment(.center).padding(.top, Spacing.sm)
            Text(env.strings("error_load_failed")).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center)
            if let retry { PrimaryButton(env.strings("action_retry"), action: retry).padding(.top, Spacing.md) }
        }
        .padding(Spacing.lg)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
