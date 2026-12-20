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
    @Environment(\.displayScale) private var displayScale

    init(_ pose: MascotPose, size: CGFloat = 160, animated: Bool = true) {
        self.pose = pose; self.size = size; self.animated = animated
    }

    /// Старое имя параметра (каркас).
    init(pose: MascotPose, height: CGFloat) { self.init(pose, size: height) }

    var body: some View {
        let w = pose.aspect >= 1 ? size : size * pose.aspect
        let h = pose.aspect >= 1 ? size / pose.aspect : size
        // Картинки лежат в бандле файлами (не в каталоге ассетов). Уменьшенная копия под размер на экране
        // готовится один раз и берётся из кеша: большой PNG не масштабируется при каждом кадре плавания.
        Image(uiImage: MascotImages.image(pose.rawValue, size: CGSize(width: w, height: h), scale: displayScale))
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: w, height: h)
            .gentleFloat(animated)
            .accessibilityLabel(env.strings(pose.descriptionKey))
    }
}

/// Картинки барса нужного размера. PNG барса до 640 px по большей стороне, а на экране он бывает и 56 pt:
/// такую картинку уменьшаем один раз под пиксели экрана и кладём в кеш.
enum MascotImages {
    private static let cache = NSCache<NSString, UIImage>()

    /// Уменьшать, только если картинка заметно больше места на экране.
    static func needsDownscale(sourcePixels: CGFloat, targetPixels: CGFloat) -> Bool { sourcePixels > targetPixels * 1.25 }

    static func image(_ name: String, size: CGSize, scale: CGFloat) -> UIImage {
        let px = CGSize(width: (size.width * scale).rounded(.up), height: (size.height * scale).rounded(.up))
        let key = "\(name)@\(Int(px.width))x\(Int(px.height))" as NSString
        if let cached = cache.object(forKey: key) { return cached }
        guard let source = UIImage(named: name) else { return UIImage() }
        let sourcePx = max(source.size.width, source.size.height) * source.scale
        guard size.width > 0, size.height > 0, needsDownscale(sourcePixels: sourcePx, targetPixels: max(px.width, px.height)) else {
            return source
        }
        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        format.opaque = false
        let small = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            ctx.cgContext.interpolationQuality = .high
            source.draw(in: CGRect(origin: .zero, size: size))
        }
        cache.setObject(small, forKey: key)
        return small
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

/// Надпись Signify без плитки (BrandWordmark на Android): приветствие онбординга.
struct BrandWordmark: View {
    var height: CGFloat = 48
    var body: some View {
        Image(uiImage: UIImage(named: "brand_wordmark") ?? UIImage()).resizable().interpolation(.high).scaledToFit()
            .frame(width: height * 412 / 150, height: height)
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
