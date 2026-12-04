import SwiftUI

// Кнопки Signify (дизайн A+C, порт ui/designsystem/Buttons.kt): «кубик» с нижней гранью.
// При нажатии лицо кнопки проседает на грань с пружинкой. Неактивная кнопка плоская, без грани.

/// Глубина грани у кнопок.
private let buttonDepth: CGFloat = 5

/// Стиль «кубика»: лицо [face] на грани [edge]. Форма — капсула или скругление [radius].
struct ChunkyStyle: ButtonStyle {
    var face: Color
    var content: Color
    var edge: Color
    var depth: CGFloat = buttonDepth
    var radius: CGFloat? = nil
    var minHeight: CGFloat = Spacing.buttonHeight
    var fullWidth = true
    var hPadding: CGFloat = Spacing.lg
    var vPadding: CGFloat = 12
    var textAlignment: TextAlignment = .center
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed && isEnabled
        let shape = RoundedRectangle(cornerRadius: radius ?? 999, style: .continuous)
        return configuration.label
            .font(SignifyFont.labelLarge())
            .multilineTextAlignment(textAlignment)
            .foregroundStyle(isEnabled ? content : SignifyColor.onDisabled)
            .padding(.horizontal, hPadding)
            .padding(.vertical, vPadding)
            .frame(maxWidth: fullWidth ? .infinity : nil, minHeight: minHeight)
            .background(shape.fill(isEnabled ? face : SignifyColor.disabledContainer))
            .contentShape(shape)
            .offset(y: pressed ? depth : 0)
            .background(alignment: .top) {
                if isEnabled { shape.fill(edge).offset(y: depth) }
            }
            .padding(.bottom, depth)
            .animation(Motion.bouncy, value: pressed)
    }
}

/// Главная кнопка экрана: коралловый «кубик» с гранью. Одна на экран.
struct PrimaryButton: View {
    let title: String
    var face: Color = SignifyColor.primary
    var content: Color = SignifyColor.onPrimary
    var edge: Color? = nil
    let action: () -> Void

    init(_ title: String, face: Color = SignifyColor.primary, content: Color = SignifyColor.onPrimary, edge: Color? = nil, action: @escaping () -> Void) {
        self.title = title; self.face = face; self.content = content; self.edge = edge; self.action = action
    }

    var body: some View {
        Button(title, action: action)
            .buttonStyle(ChunkyStyle(face: face, content: content, edge: edge ?? SignifyColor.primaryEdge))
    }
}

/// Второстепенное действие: мягкий персиковый «кубик».
struct SecondaryButton: View {
    let title: String
    let action: () -> Void
    init(_ title: String, action: @escaping () -> Void) { self.title = title; self.action = action }
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        Button(title, action: action)
            .buttonStyle(ChunkyStyle(face: scheme == .dark ? SignifyColor.surfaceContainerHigh : SignifyColor.primaryContainer,
                                     content: SignifyColor.onSurface, edge: SignifyColor.softEdge))
    }
}

/// Тихое действие: «Пропустить», «Позже».
struct QuietButton: View {
    let title: String
    let action: () -> Void
    init(_ title: String, action: @escaping () -> Void) { self.title = title; self.action = action }

    var body: some View {
        Button(action: action) {
            Text(title).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.accentText)
                .frame(minHeight: Spacing.touchTarget).padding(.horizontal, Spacing.sm)
        }
        .buttonStyle(.plain)
    }
}

/// Круглая кнопка 44 pt с гранью: «закрыть».
struct RoundIconButton: View {
    let systemImage: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage).font(.system(size: 18, weight: .bold))
                .frame(width: 44, height: 44)
        }
        .buttonStyle(ChunkyStyle(face: SignifyColor.surfaceContainer, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge,
                                 depth: 3, minHeight: 44, fullWidth: false, hPadding: 0, vPadding: 0))
        .accessibilityLabel(label)
    }
}

extension View {
    /// Объёмная грань снизу (cardEdge на Android) для любой формы.
    func cardEdge<S: Shape>(_ shape: S, edge: Color = SignifyColor.cardEdge, depth: CGFloat = 4) -> some View {
        background(alignment: .top) { shape.fill(edge).offset(y: depth) }
            .padding(.bottom, depth)
    }
}
