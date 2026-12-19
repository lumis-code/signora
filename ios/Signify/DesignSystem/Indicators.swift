import SwiftUI

// Индикаторы (порт ui/designsystem/Indicators.kt и Common.kt).

/// Толстая скруглённая полоса прогресса с пружинной анимацией и бегущим бликом.
struct SignifyProgressBar: View {
    let progress: Double
    var height: CGFloat = 12
    var color: Color = SignifyColor.primary
    var track: Color = SignifyColor.surfaceContainerHighest
    var shine = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shineX: CGFloat = -0.4

    var body: some View {
        let p = min(max(progress, 0), 1)
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(track)
                if p > 0 {
                    Capsule().fill(color)
                        .overlay(alignment: .top) {
                            // Блик сверху делает полосу «объёмной».
                            Capsule().fill(.white.opacity(0.3)).frame(height: height / 4)
                                .padding(.horizontal, height / 2).padding(.top, height / 5)
                        }
                        .overlay {
                            if shine && !reduceMotion {
                                GeometryReader { g in
                                    LinearGradient(colors: [.clear, .white.opacity(0.55), .clear], startPoint: .leading, endPoint: .trailing)
                                        .frame(width: g.size.width * 0.3)
                                        .offset(x: g.size.width * shineX)
                                }
                                .clipShape(Capsule())
                            }
                        }
                        .frame(width: geo.size.width * p)
                }
            }
        }
        .frame(height: height)
        .animation(Motion.gentle, value: p)
        .onAppear {
            guard shine, !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: false)) { shineX = 1.2 }
        }
        .accessibilityElement()
        .accessibilityValue("\(Int(p * 100))%")
    }
}

/// Кольцо прогресса (дневная цель).
struct ProgressRing<Content: View>: View {
    let progress: Double
    let size: CGFloat
    var stroke: CGFloat = 8
    var color: Color = SignifyColor.primary
    var track: Color = SignifyColor.surfaceContainerHighest
    @ViewBuilder var content: () -> Content

    var body: some View {
        let p = min(max(progress, 0), 1)
        ZStack {
            Circle().stroke(track, style: StrokeStyle(lineWidth: stroke, lineCap: .round)).padding(stroke / 2)
            Circle().trim(from: 0, to: p).stroke(color, style: StrokeStyle(lineWidth: stroke, lineCap: .round))
                .rotationEffect(.degrees(-90)).padding(stroke / 2)
            content()
        }
        .frame(width: size, height: size)
        .animation(Motion.gentle, value: p)
    }
}

/// Маленький показатель: иконка + число (серия, XP).
struct StatChip: View {
    let systemImage: String
    let value: String
    let tint: Color
    let description: String

    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: systemImage).font(.system(size: 16, weight: .bold)).foregroundStyle(tint)
            Text(value).font(SignifyFont.titleSmall()).foregroundStyle(SignifyColor.onSurface)
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
        .background(Capsule().fill(SignifyColor.surfaceContainer))
        .cardEdge(Capsule(), depth: 3)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }
}

/// Плашка статуса: «Скоро», «Пройден», «ДЕМО».
struct StatusBadge: View {
    let text: String
    let color: Color
    /// Строк у метки: 1 для коротких («Скоро», «ДЕМО»), 2 — для длинных («+100 XP за достижения»).
    var lines = 1
    var body: some View {
        // Короткая метка: в одну строку; с крупным шрифтом на узком месте уменьшается, а не вылезает за край.
        // Приоритет выше соседнего текста: переносится сосед, а не плашка.
        Text(text).font(SignifyFont.labelMedium()).lineLimit(lines).minimumScaleFactor(0.7).multilineTextAlignment(.center)
            .foregroundStyle(color)
            .padding(.horizontal, 10).padding(.vertical, 3)
            .background(Capsule().fill(color.opacity(0.16)))
            .layoutPriority(1)
    }
}

/// Плашка «ДЕМО»: всё, что помечено MOCK DATA, не является эталоном жеста.
struct MockBadge: View {
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        StatusBadge(text: env.strings("demo"), color: SignifyColor.warning)
            .accessibilityLabel(env.strings("demo_cd"))
    }
}

/// Видео жеста. Пока записей носителей нет ("placeholder"), рисуем мягкую плашку
/// и честно пишем «Обучающее видео скоро появится». Позже здесь будет AVPlayer, экраны не изменятся.
struct SignVideo: View {
    let video: String
    let label: String
    var mock = false
    /// Наименьшая высота; без неё — не ниже пропорции 4:3. С крупным шрифтом блок растёт по тексту, а не обрезает его.
    var height: CGFloat? = nil
    /// Подсказка, пока видео нет: без видео ответ можно только угадать.
    var noVideoHint: String? = nil
    /// Описание для VoiceOver вместо «Видео жеста …» (область слова без видео).
    var accessibilityText: String? = nil
    @EnvironmentObject private var env: AppEnvironment

    /// Заглушка вместо записи носителя.
    static let placeholder = "placeholder"

    /// Подпись под кнопкой: у заглушки — строка Android `video_soon`, у настоящего видео подписи нет.
    static func captionKey(_ video: String) -> String? { video == placeholder ? "video_soon" : nil }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        let caption = Self.captionKey(video).map { env.strings($0) } ?? video
        let content = VStack(spacing: Spacing.sm) {
            Image(systemName: "play.fill").font(.system(size: 22, weight: .bold)).foregroundStyle(SignifyColor.primary)
                .frame(width: 56, height: 56).background(Circle().fill(SignifyColor.surfaceContainer))
            Text(caption)
                .font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center)
                .paragraph()
            if video == Self.placeholder, let noVideoHint {
                Text(noVideoHint).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.onSurface)
                    .multilineTextAlignment(.center)
                    .paragraph()
            }
        }
        .padding(Spacing.md)
        .frame(maxWidth: .infinity)
        Group {
            if let height { content.frame(maxWidth: .infinity, minHeight: height) } else { content.minAspectRatio(4 / 3) }
        }
        .overlay(alignment: .topTrailing) {
            if mock { MockBadge().padding(Spacing.sm + 4) }
        }
        .background(shape.fill(SignifyColor.illustrationBackdrop))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityText ?? env.strings("video_cd", label))
    }
}

/// Область видео жеста слова. Видео ещё нет — та же заглушка, что у букв, с подписью
/// «Обучающее видео скоро появится»: сам жест не рисуем и ничего за него не выдаём.
struct GestureVideoArea: View {
    let video: String?
    let label: String
    var height: CGFloat? = nil
    @EnvironmentObject private var env: AppEnvironment

    /// Что показать: запись носителя или заглушку.
    static func shownVideo(_ video: String?) -> String { video ?? SignVideo.placeholder }

    var body: some View {
        SignVideo(video: Self.shownVideo(video), label: label, height: height,
                  accessibilityText: video == nil ? env.strings("word_video_cd", label) : nil)
    }
}

/// Крупная буква. Буква без материала — приглушённая.
struct BigLetter: View {
    let char: String
    var available = true
    var size: CGFloat = 112

    var body: some View {
        Text(char)
            .font(size >= 100 ? SignifyFont.displayLarge() : SignifyFont.displaySmall())
            // Плитка постоянного размера: с крупным шрифтом буква уменьшается, а не обрезается.
            .lineLimit(1).minimumScaleFactor(0.5)
            .foregroundStyle(available ? SignifyColor.onPrimaryContainer : SignifyColor.onSurfaceVariant)
            .frame(width: size, height: size)
            .background(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous)
                .fill(available ? SignifyColor.primaryContainer : SignifyColor.surfaceContainerHighest))
            .accessibilityAddTraits(.isHeader)
    }
}

/// Заголовок секции в стиле Android (titleMedium, приглушённый).
struct SectionTitle: View {
    let text: String
    var body: some View {
        Text(text).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
            .padding(.top, Spacing.md).padding(.bottom, 2)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

extension View {
    /// Ширина контента не больше 600 pt (как ContentWidth на Android), фон темы.
    func contentWidth() -> some View {
        frame(maxWidth: Spacing.contentMaxWidth).frame(maxWidth: .infinity)
    }

    /// Абзац: переносится на сколько угодно строк и не обрезается многоточием, даже если соседям тесно.
    func paragraph() -> some View {
        fixedSize(horizontal: false, vertical: true)
    }

    /// Не ниже пропорции `ratio` (ширина / высота), но выше, если содержимому нужно больше места
    /// (крупный шрифт). Фон вешать после этого модификатора: тогда он закрывает весь блок.
    func minAspectRatio(_ ratio: CGFloat) -> some View {
        ZStack {
            Color.clear.aspectRatio(ratio, contentMode: .fit)
            self
        }
    }
}

/// Ряд, который сам становится столбцом, если в ширину не помещается (крупный шрифт, узкий экран, длинный перевод).
/// Для рядов кнопок и пар «текст + плашка». Spacer внутри не ставить: в столбце он станет пустой строкой.
struct AdaptiveStack<Content: View>: View {
    var spacing: CGFloat = Spacing.sm
    var rowAlignment: VerticalAlignment = .center
    var columnAlignment: HorizontalAlignment = .leading
    @ViewBuilder let content: () -> Content

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(alignment: rowAlignment, spacing: spacing) { content() }
            VStack(alignment: columnAlignment, spacing: spacing) { content() }
        }
    }
}
