import SignifyData
import SwiftUI
import UIKit
import CoreText

// Токены дизайн-системы Signify — один в один с Android (app/.../ui/theme/Theme.kt).
// Руками цвета на экранах не пишем: только эти токены. Меняешь токен — поменяй и на Android.

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: 1)
    }
    /// Цвет для светлой и тёмной темы.
    init(light: UInt32, dark: UInt32) {
        self.init(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(Color(hex: dark)) : UIColor(Color(hex: light)) })
    }
}

/// Сырые цвета бренда (SignifyPalette).
enum Palette {
    static let coralRed: UInt32 = 0xF4675B, deepCoral: UInt32 = 0xE05351, softCoral: UInt32 = 0xFD8275, blush: UInt32 = 0xFDAEA3
    static let warmCream: UInt32 = 0xFBF0EA, peach: UInt32 = 0xFDE4D9, apricot: UInt32 = 0xFDB297, cocoa: UInt32 = 0x9D4641
    static let darkBrown: UInt32 = 0x3B1F1B, midBrown: UInt32 = 0x7A5450, white: UInt32 = 0xFFFFFF
    static let night: UInt32 = 0x1C1412, nightSurface: UInt32 = 0x261B18, nightCard: UInt32 = 0x30231F, nightHigh: UInt32 = 0x3C2C27
    static let nightText: UInt32 = 0xF8EAE4, nightMuted: UInt32 = 0xC9AFA8, coralGlow: UInt32 = 0xFF8579
    static let leaf: UInt32 = 0x2E9E6B, leafLight: UInt32 = 0x6FD3A2
}

/// Цвета со смыслом: Material-схема Android + SignifyColors.
enum SignifyColor {
    static let primary = Color(light: Palette.coralRed, dark: Palette.coralGlow)
    /// Текст на коралле — тёмно-коричневый (контраст 5.0:1), не белый. Решение 2026-11-29.
    static let onPrimary = Color(light: Palette.darkBrown, dark: 0x3A0F0B)
    static let primaryContainer = Color(light: Palette.peach, dark: 0x5A2621)
    static let onPrimaryContainer = Color(light: Palette.darkBrown, dark: 0xFFDAD4)
    static let secondary = Color(light: Palette.softCoral, dark: Palette.blush)
    static let secondaryContainer = Color(light: 0xFFEDE6, dark: 0x4A2A25)
    static let onSecondaryContainer = Color(light: Palette.darkBrown, dark: Palette.nightText)
    static let surface = Color(light: Palette.warmCream, dark: Palette.night)
    static let onSurface = Color(light: Palette.darkBrown, dark: Palette.nightText)
    static let surfaceContainerLowest = Color(light: Palette.white, dark: 0x160F0D)
    static let surfaceContainerHighest = Color(light: Palette.peach, dark: 0x473530)
    static let onError = Color(light: Palette.white, dark: 0x410002)
    static let tertiary = Color(light: Palette.apricot, dark: Palette.apricot)
    static let background = Color(light: Palette.warmCream, dark: Palette.night)
    static let onBackground = Color(light: Palette.darkBrown, dark: Palette.nightText)
    static let surfaceVariant = Color(light: Palette.peach, dark: Palette.nightHigh)
    static let onSurfaceVariant = Color(light: Palette.midBrown, dark: Palette.nightMuted)
    static let surfaceContainer = Color(light: Palette.white, dark: Palette.nightCard)
    static let surfaceContainerLow = Color(light: 0xFFF7F3, dark: Palette.nightSurface)
    static let surfaceContainerHigh = Color(light: 0xFFF1EB, dark: Palette.nightHigh)
    /// Рамки вариантов и полей: 3:1 к фону (дизайн A+C).
    static let outline = Color(light: 0xA8857E, dark: 0x8A6F69)
    static let outlineVariant = Color(light: 0xEFDCD4, dark: 0x4A3833)
    static let error = Color(light: 0xC6362F, dark: 0xFF8A80)

    static let success = Color(light: 0x23845A, dark: Palette.leafLight)
    static let onSuccess = Color(light: Palette.white, dark: 0x0E3A26)
    static let successContainer = Color(light: 0xDDF4E8, dark: 0x173A2A)
    static let onSuccessContainer = Color(light: 0x0E4A30, dark: 0xCFF3E0)
    static let errorContainer = Color(light: 0xFFE1DD, dark: 0x5C1C17)
    static let onErrorContainer = Color(light: 0x6B1410, dark: 0xFFDAD4)
    static let warning = Color(light: 0xB8651E, dark: 0xF4B26B)
    /// XP, серии, награды.
    static let reward = Color(light: 0xE8833A, dark: Palette.apricot)
    static let illustrationBackdrop = Color(light: Palette.peach, dark: Palette.nightHigh)
    static let shadow = Color(light: 0x9D4641, dark: 0x000000)
    static let hero = Color(light: Palette.coralRed, dark: Palette.coralGlow)
    static let onHero = Color(light: Palette.darkBrown, dark: 0x3A0F0B)
    static let freeze = Color(light: 0x2B6A8E, dark: 0x9FD3F0)
    static let freezeContainer = Color(light: 0xDCEFFA, dark: 0x1E3442)
    /// Нижние «грани» объёмных кнопок и карточек (A+C).
    static let primaryEdge = Color(light: 0xC9483E, dark: 0xA9483F)
    static let successEdge = Color(light: 0x17603F, dark: 0x3F9A6E)
    static let errorEdge = Color(light: 0x8F231E, dark: 0xB0524A)
    static let softEdge = Color(light: 0xEBC6B7, dark: 0x0D0807)
    static let cardEdge = Color(light: 0xEFDCD4, dark: 0x0D0807)
    static let disabledContainer = Color(light: 0xEFDCD4, dark: Palette.nightHigh)
    static let onDisabled = Color(light: Palette.midBrown, dark: 0xA08A84)
    static let tooltip = Color(light: Palette.darkBrown, dark: Palette.nightText)
    static let onTooltip = Color(light: Palette.warmCream, dark: Palette.night)
    static let heroButton = Color(light: Palette.white, dark: 0xFFF1EB)
    /// Коралловый текст на фоне: темнее коралла, 4.5:1.
    static let accentText = Color(light: 0xC6362F, dark: Palette.coralGlow)
}

/// Отступы: шаг 4 pt (как Spacing на Android).
enum Spacing {
    static let xs: CGFloat = 4, sm: CGFloat = 8, md: CGFloat = 16, lg: CGFloat = 24, xl: CGFloat = 32, xxl: CGFloat = 48
    /// Минимальный размер нажимаемых элементов. На iOS — 44 pt (HIG), на Android 48 dp.
    static let touchTarget: CGFloat = 44
    static let buttonHeight: CGFloat = 56
    static let contentMaxWidth: CGFloat = 600
}

/// Размеры барса (большая сторона картинки, как на Android).
enum MascotSize {
    /// Барс в большой карточке главной.
    static let hero: CGFloat = 150
    /// Он же при крупном шрифте (Dynamic Type accessibility): меньше, чтобы тексту и «Продолжить» хватило места.
    static let heroCompact: CGFloat = 104
    /// Какую часть ширины барса текст карточки оставляет свободной справа (барс немного заходит на край).
    static let heroTextInset: CGFloat = 0.8
}

/// Скругления (Shapes на Android).
enum Radius { static let xs: CGFloat = 8, sm: CGFloat = 12, md: CGFloat = 20, lg: CGFloat = 28, xl: CGFloat = 36 }

/// Шрифт Nunito (SIL OFL), тот же переменный файл, что на Android. Насыщенность задаём осью wght
/// (по умолчанию в файле ExtraLight). Размеры масштабируются с Dynamic Type, как sp на Android.
enum SignifyFont {
    static let family = "Nunito"
    private static let wghtAxis = 0x7767_6874 // 'wght'
    private static let postScriptName: String? = UIFont.fontNames(forFamilyName: family).first

    static func uiFont(_ size: CGFloat, _ weight: CGFloat, _ style: UIFont.TextStyle = .body) -> UIFont {
        guard let name = postScriptName else { return UIFont.systemFont(ofSize: size, weight: .bold) }
        let descriptor = UIFontDescriptor(fontAttributes: [.name: name])
            .addingAttributes([UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [wghtAxis: weight]])
        return UIFontMetrics(forTextStyle: style).scaledFont(for: UIFont(descriptor: descriptor, size: size))
    }

    static func make(_ size: CGFloat, _ weight: CGFloat, _ style: UIFont.TextStyle = .body) -> Font { Font(uiFont(size, weight, style)) }

    // Шкала как Typography на Android (Material 3 + Nunito).
    static func displayLarge() -> Font { make(57, 900, .largeTitle) }
    static func displayMedium() -> Font { make(45, 900, .largeTitle) }
    static func displaySmall() -> Font { make(36, 800, .largeTitle) }
    static func headlineMedium() -> Font { make(28, 800, .title1) }
    static func headlineSmall() -> Font { make(24, 800, .title2) }
    static func titleLarge() -> Font { make(22, 700, .title3) }
    static func titleMedium() -> Font { make(16, 700, .headline) }
    static func titleSmall() -> Font { make(14, 700, .subheadline) }
    static func bodyLarge() -> Font { make(17, 500, .body) }
    static func bodyMedium() -> Font { make(14, 500, .callout) }
    /// Мелкий текст не меньше 13 pt (A+C).
    static func bodySmall() -> Font { make(13, 500, .footnote) }
    static func labelLarge() -> Font { make(17, 800, .headline) }
    static func labelMedium() -> Font { make(13, 800, .footnote) }
    static func labelSmall() -> Font { make(13, 700, .footnote) }
    /// Высота строки labelMedium при обычном размере шрифта (по ней считаем место под подписи на карте курса).
    static let labelMediumLineHeight: CGFloat = 18

    // Старые имена каркаса.
    static func display() -> Font { displaySmall() }
    static func headline() -> Font { headlineSmall() }
    static func title() -> Font { titleLarge() }
    static func body() -> Font { bodyLarge() }
    static func small() -> Font { bodySmall() }
    static func label() -> Font { labelLarge() }
}

/// Анимации: пружины, как SignifyMotion на Android.
enum Motion {
    static let gentle = Animation.spring(response: 0.45, dampingFraction: 1)
    static let bouncy = Animation.spring(response: 0.35, dampingFraction: 0.55)
    static let quick = 0.15, standard = 0.28, slow = 0.45
}

extension View {
    /// Тема из настроек: как в системе, светлая или тёмная.
    func signifyTheme(_ mode: ThemeMode) -> some View {
        preferredColorScheme(mode == .light ? .light : mode == .dark ? .dark : nil)
            .tint(SignifyColor.primary)
            .font(SignifyFont.bodyLarge())
            .foregroundStyle(SignifyColor.onBackground)
            .environment(\.themeMode, mode)
    }
}

private struct ThemeModeKey: EnvironmentKey { static let defaultValue: ThemeMode = .system }
extension EnvironmentValues {
    var themeMode: ThemeMode {
        get { self[ThemeModeKey.self] }
        set { self[ThemeModeKey.self] = newValue }
    }
}

extension Color {
    /// Смешать с другим цветом (lerp на Android).
    func mixed(with other: Color, _ t: Double) -> Color {
        let a = UIColor(self), b = UIColor(other)
        return Color(uiColor: UIColor { traits in
            var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 0
            var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 0
            a.resolvedColor(with: traits).getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
            b.resolvedColor(with: traits).getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
            let k = CGFloat(t)
            return UIColor(red: r1 + (r2 - r1) * k, green: g1 + (g2 - g1) * k, blue: b1 + (b2 - b1) * k, alpha: a1 + (a2 - a1) * k)
        })
    }
}
