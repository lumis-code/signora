import SwiftUI

// Диалоги Signify (порт Dialogs.kt): карточка по центру поверх затемнения, маскот по желанию.

extension View {
    /// Показать диалог Signify, пока `isPresented`. Нажатие на затемнение — `onDismiss`.
    func signifyDialog<Content: View>(isPresented: Bool, onDismiss: @escaping () -> Void, @ViewBuilder content: @escaping () -> Content) -> some View {
        modifier(SignifyDialog(isPresented: isPresented, onDismiss: onDismiss, dialogContent: content))
    }
}

private struct SignifyDialog<DialogContent: View>: ViewModifier {
    let isPresented: Bool
    let onDismiss: () -> Void
    @ViewBuilder let dialogContent: () -> DialogContent
    @Environment(\.signifyReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.overlay {
            ZStack {
                if isPresented {
                    Color.black.opacity(0.45).ignoresSafeArea()
                        .onTapGesture(perform: onDismiss)
                        .transition(.opacity)
                    // Крупный шрифт на маленьком экране: диалог прокручивается, кнопки не уходят за край.
                    ViewThatFits(in: .vertical) {
                        VStack(spacing: Spacing.sm) { dialogContent() }.padding(Spacing.lg)
                        ScrollView { VStack(spacing: Spacing.sm) { dialogContent() }.padding(Spacing.lg) }
                    }
                    .frame(maxWidth: 420)
                    .background(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous).fill(SignifyColor.surfaceContainer))
                    .padding(Spacing.lg)
                    .transition(MotionTransition.dialog(reduceMotion: reduceMotion))
                    .accessibilityAddTraits(.isModal)
                }
            }
            .motion(.dialog, value: isPresented)
        }
    }
}

/// Диалог: маскот (по желанию), заголовок, текст, главная кнопка и тихая кнопка.
struct SignifyDialogContent: View {
    let title: String
    let text: String
    let dismiss: String
    let onDismiss: () -> Void
    var confirm: String = ""
    var onConfirm: () -> Void = {}
    var pose: MascotPose? = nil

    var body: some View {
        if let pose { Mascot(pose, size: 110, animated: false) }
        Text(title).font(SignifyFont.headlineSmall()).multilineTextAlignment(.center)
            .paragraph()
        Text(text).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center)
            .paragraph()
        PrimaryButton(dismiss, action: onDismiss).padding(.top, Spacing.sm)
        if !confirm.isEmpty { QuietButton(confirm, action: onConfirm) }
    }
}

// MARK: стикеры (Stickers.kt)

/// Буква в альбоме: `collected` — уровень с ней пройден.
struct StickerSlot: Hashable { let char: String; let collected: Bool }

private let tilts: [Double] = [-5, 3, -2, 4]

/// Стикер: цветной квадрат с белой каймой, слегка наклонён. Пустой — пунктир.
struct Sticker: View {
    let char: String
    let index: Int
    let size: CGFloat
    var collected = true
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.colorScheme) private var scheme

    private var colors: (Color, Color) {
        switch index % 4 {
        case 0: (SignifyColor.successContainer, SignifyColor.onSuccessContainer)
        case 1: (SignifyColor.freezeContainer, SignifyColor.freeze)
        case 2: (SignifyColor.primaryContainer, SignifyColor.onPrimaryContainer)
        default: (SignifyColor.secondaryContainer, SignifyColor.onSecondaryContainer)
        }
    }

    var body: some View {
        let outer = RoundedRectangle(cornerRadius: size * 0.31, style: .continuous)
        let inner = RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
        Text(char)
            .font(SignifyFont.make(size * 0.46, 800, .title2))
            .lineLimit(1).minimumScaleFactor(0.5)
            .foregroundStyle(collected ? colors.1 : SignifyColor.onSurfaceVariant)
            .frame(width: size, height: size)
            .background {
                if collected {
                    outer.fill(colors.0)
                        .overlay(inner.inset(by: 2).strokeBorder(scheme == .dark ? SignifyColor.surface : .white, lineWidth: size * 0.06))
                        .overlay(outer.strokeBorder(SignifyColor.onSurface, lineWidth: 2))
                } else {
                    outer.fill(SignifyColor.surfaceContainerLow).overlay(DashedBorder(radius: size * 0.31, color: SignifyColor.outline))
                }
            }
            .rotationEffect(.degrees(collected ? tilts[index % 4] : 0))
            .accessibilityLabel(env.strings(collected ? "sticker_cd" : "sticker_empty_cd", char))
    }
}

/// Альбом стикеров (экран «Прогресс»).
struct StickerAlbum: View {
    let slots: [StickerSlot]
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let got = slots.filter(\.collected).count
        SignifyCard {
            HStack(alignment: .firstTextBaseline) {
                Text(env.strings("stickers_album")).font(SignifyFont.titleMedium())
                Spacer()
                Text(env.strings("stickers_count", got, slots.count)).font(SignifyFont.titleMedium()).fixedSize()
            }
            .padding(.bottom, Spacing.sm)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 52, maximum: 52), spacing: 10)], alignment: .leading, spacing: 10) {
                ForEach(Array(slots.enumerated()), id: \.offset) { i, s in Sticker(char: s.char, index: i, size: 52, collected: s.collected) }
            }
            .accessibilityHidden(true)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(env.strings("stickers_album_cd", got, slots.count))
    }
}
