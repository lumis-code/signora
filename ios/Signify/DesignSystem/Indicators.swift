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
    var body: some View {
        Text(text).font(SignifyFont.labelMedium()).lineLimit(1).fixedSize()
            .foregroundStyle(color)
            .padding(.horizontal, 10).padding(.vertical, 3)
            .background(Capsule().fill(color.opacity(0.16)))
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
/// и честно пишем «Видео скоро появится». Позже здесь будет AVPlayer, экраны не изменятся.
struct SignVideo: View {
    let video: String
    let label: String
    var mock = false
    /// Фиксированная высота; иначе пропорции 4:3.
    var height: CGFloat? = nil
    /// Подсказка, пока видео нет: без видео ответ можно только угадать.
    var noVideoHint: String? = nil
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        let box = ZStack(alignment: .topTrailing) {
            VStack(spacing: Spacing.sm) {
                Image(systemName: "play.fill").font(.system(size: 22, weight: .bold)).foregroundStyle(SignifyColor.primary)
                    .frame(width: 56, height: 56).background(Circle().fill(SignifyColor.surfaceContainer))
                Text(video == "placeholder" ? env.strings("video_soon") : video)
                    .font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center)
                if video == "placeholder", let noVideoHint {
                    Text(noVideoHint).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.onSurface)
                        .multilineTextAlignment(.center).padding(.horizontal, Spacing.md)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            if mock { MockBadge().padding(Spacing.sm + 4) }
        }
        .background(shape.fill(SignifyColor.illustrationBackdrop))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(env.strings("video_cd", label))
        if let height { box.frame(height: height) } else { box.aspectRatio(4 / 3, contentMode: .fit) }
    }
}

/// Область видео жеста слова. Видео нет — пустая аккуратная область того же размера.
struct GestureVideoArea: View {
    let video: String?
    let label: String
    var height: CGFloat? = nil
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        if let video {
            SignVideo(video: video, label: label, height: height)
        } else {
            let box = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous).fill(SignifyColor.illustrationBackdrop)
                .accessibilityLabel(env.strings("word_video_cd", label))
            if let height { box.frame(height: height) } else { box.aspectRatio(4 / 3, contentMode: .fit) }
        }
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
}
