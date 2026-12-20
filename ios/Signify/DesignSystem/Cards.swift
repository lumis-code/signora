import SwiftUI

// Карточки Signify (порт ui/designsystem/Cards.kt).

/// Состояние варианта ответа или выбора.
enum OptionState { case idle, selected, correct, wrong, disabled }

extension OptionState {
    /// Ключ строки для VoiceOver: что с вариантом сейчас (nil — ничего не добавляем).
    var accessibilityKey: String? {
        switch self {
        case .selected: "option_state_selected"
        case .correct: "option_state_correct"
        case .wrong: "option_state_wrong"
        case .idle, .disabled: nil
        }
    }
}

/// Карточка-вариант: выбор ответа, темы, языка (дизайн A+C).
/// Рамка 3:1 к фону и объёмная грань снизу. Выбор, «верно» и «неверно» видны не только цветом:
/// справа значок ✓ или ✕. Неактивный вариант — пунктирная рамка без прозрачности.
struct OptionCard: View {
    let title: String
    var subtitle: String? = nil
    var systemImage: String? = nil
    var state: OptionState = .idle
    let action: () -> Void
    @Environment(\.colorScheme) private var scheme
    @EnvironmentObject private var env: AppEnvironment

    private var dark: Bool { scheme == .dark }
    private var border: Color {
        switch state {
        case .selected: SignifyColor.onSurface
        case .correct: SignifyColor.success
        case .wrong: SignifyColor.error
        default: SignifyColor.outline
        }
    }
    private var container: Color {
        switch state {
        case .selected: dark ? SignifyColor.surfaceContainerHigh : SignifyColor.primaryContainer
        case .correct: SignifyColor.successContainer
        case .wrong: SignifyColor.errorContainer
        case .disabled: SignifyColor.surfaceContainerLow
        case .idle: SignifyColor.surfaceContainer
        }
    }
    private var edge: Color {
        if dark { return SignifyColor.cardEdge }
        switch state {
        case .selected: return SignifyColor.onSurface
        case .correct: return SignifyColor.successContainer.mixed(with: SignifyColor.success, 0.3)
        case .wrong: return SignifyColor.errorContainer.mixed(with: SignifyColor.error, 0.3)
        default: return SignifyColor.cardEdge
        }
    }
    private var textColor: Color {
        switch state {
        case .disabled: SignifyColor.onSurfaceVariant
        case .correct: SignifyColor.onSuccessContainer
        case .wrong: SignifyColor.onErrorContainer
        default: SignifyColor.onSurface
        }
    }
    private var interactive: Bool { state == .idle || state == .selected }

    var body: some View {
        Button(action: action) {
            HStack(spacing: Spacing.md) {
                if let systemImage {
                    Image(systemName: systemImage).font(.system(size: 20, weight: .semibold))
                        .foregroundStyle(SignifyColor.onSurface)
                        .frame(width: 44, height: 44)
                        .background(dark ? SignifyColor.surfaceContainerHigh : SignifyColor.primaryContainer, in: RoundedRectangle(cornerRadius: 14))
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(SignifyFont.titleMedium()).foregroundStyle(textColor).paragraph()
                    if let subtitle { Text(subtitle).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph() }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                switch state {
                case .selected: StateMark(systemImage: "checkmark", bg: SignifyColor.onSurface, fg: SignifyColor.surface)
                case .correct: StateMark(systemImage: "checkmark", bg: SignifyColor.success, fg: SignifyColor.onSuccess)
                case .wrong: StateMark(systemImage: "xmark", bg: SignifyColor.error, fg: SignifyColor.onError)
                default: EmptyView()
                }
            }
            .padding(.horizontal, Spacing.md)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, minHeight: 64, alignment: .leading)
        }
        .buttonStyle(OptionStyle(container: container, border: border, edge: edge, state: state))
        .disabled(!interactive)
        .motion(.select, value: state)
        // VoiceOver слышит состояние словами («Верно», «Неверно», «Выбрано»); «выбран» — только выбранный.
        .accessibilityValue(state.accessibilityKey.map { env.strings($0) } ?? "")
        .accessibilityAddTraits(state == .selected ? .isSelected : [])
    }
}

/// Нажатие варианта: проседает на грань (как chunky на Android).
private struct OptionStyle: ButtonStyle {
    let container: Color, border: Color, edge: Color, state: OptionState

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.md, style: .continuous)
        let thick = state == .selected || state == .correct || state == .wrong
        let pressed = configuration.isPressed && (state == .idle || state == .selected)
        return configuration.label
            .background(shape.fill(container))
            .overlay {
                if state == .disabled { DashedBorder(radius: Radius.md, color: border) }
                else { shape.strokeBorder(border, lineWidth: thick ? 3 : 2) }
            }
            .contentShape(shape)
            .offset(y: pressed ? 4 : 0)
            .background(alignment: .top) { if state != .disabled { shape.fill(edge).offset(y: 4) } }
            .padding(.bottom, 4)
            .motion(.press, value: pressed)
    }
}

/// Кружок ✓ / ✕ справа у варианта.
private struct StateMark: View {
    let systemImage: String, bg: Color, fg: Color
    var body: some View {
        Image(systemName: systemImage).font(.system(size: 13, weight: .black)).foregroundStyle(fg)
            .frame(width: 28, height: 28).background(bg, in: Circle())
    }
}

/// Пунктирная рамка (неактивные карточки и варианты).
struct DashedBorder: View {
    var width: CGFloat = 2
    let radius: CGFloat
    let color: Color
    var body: some View {
        RoundedRectangle(cornerRadius: radius, style: .continuous)
            .strokeBorder(color, style: StrokeStyle(lineWidth: width, dash: [4 * width, 3 * width]))
    }
}

/// Карточка Signify: белая/тёплая поверхность, скругление 28, объёмная грань снизу.
/// С `action` — нажимается и проседает на грань.
struct SignifyCard<Content: View>: View {
    var color: Color = SignifyColor.surfaceContainer
    var alignment: HorizontalAlignment = .leading
    var action: (() -> Void)? = nil
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        let inner = VStack(alignment: alignment, spacing: 0) { content() }
            .padding(Spacing.md + 4)
            .frame(maxWidth: .infinity, alignment: Alignment(horizontal: alignment, vertical: .center))
        if let action {
            Button(action: action) { inner.foregroundStyle(SignifyColor.onSurface) }
                .buttonStyle(ChunkyStyle(face: color, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge, depth: 4,
                                         radius: Radius.lg, minHeight: 0, hPadding: 0, vPadding: 0, textAlignment: .leading))
        } else {
            inner.background(shape.fill(color)).cardEdge(shape)
        }
    }
}

/// Прямоугольник, скруглённый только сверху (панель ответа в уроке).
/// Своя форма вместо UnevenRoundedRectangle, которого нет в iOS 16.
struct TopRoundedRectangle: Shape {
    let radius: CGFloat
    func path(in rect: CGRect) -> Path {
        Path(UIBezierPath(roundedRect: rect, byRoundingCorners: [.topLeft, .topRight],
                          cornerRadii: CGSize(width: radius, height: radius)).cgPath)
    }
}
