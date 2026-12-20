import SignifyCore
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
    /// Подложка подсказки поверх камеры: цвет подсказки, сквозь который чуть видно кадр.
    static let cameraHint = tooltip.opacity(0.92)
    static let heroButton = Color(light: Palette.white, dark: 0xFFF1EB)
    /// Коралловый текст на фоне: темнее коралла, 4.5:1.
    static let accentText = Color(light: 0xC6362F, dark: Palette.coralGlow)
    /// Затемнение под диалогом и всплывающей карточкой.
    static let scrim = Color.black.opacity(0.45)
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
    /// Барс на приветствии онбординга (в круге 280, как на Android) и он же при крупном шрифте.
    static let welcome: CGFloat = 230
    static let welcomeBackdrop: CGFloat = 280
    static let welcomeCompact: CGFloat = 140
    /// Барс у заголовка плана и на экране «Тест уровня появится позже».
    static let plan: CGFloat = 110
    static let placementLater: CGFloat = 180
    /// Барс в подсказке поверх камеры и он же при крупном шрифте (чтобы подсказка не вылезала за квадрат камеры).
    static let cameraHint: CGFloat = 48
    static let cameraHintCompact: CGFloat = 32
    /// Барс в карточке-заметке настроек («Уведомления запрещены»).
    static let note: CGFloat = 64
}

/// Подсказка поверх камеры при крупном шрифте (Dynamic Type accessibility): квадрат камеры на SE ~343 pt,
/// поэтому строки ограничены и при нехватке места чуть уменьшаются. Полный текст читает VoiceOver.
/// Строк по 3: на SE с AX2 ширина текста ~270 pt, и «Включи свет: в темноте камера плохо видит руки.»
/// (как и строка «попытка не потрачена») в 2 строки не влезает даже при 0.7 — было бы многоточие.
/// По высоте 3 + 3 строки при AX2 (~230 pt) остаются внутри квадрата.
enum CameraHintFit {
    static let titleLines = 3
    static let noteLines = 3
    static let minScale: CGFloat = 0.7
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
    /// Значок рядом с текстом заметки (ⓘ в онбординге): 20 pt и растёт с Dynamic Type вместе с текстом.
    static func noteIcon() -> Font { .system(.title3).weight(.semibold) }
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

// MARK: анимации

/// Кривая анимации в числах (чтобы пресеты можно было проверить тестом).
/// Пружины переведены из Compose: response = 2π / √stiffness, dampingFraction = dampingRatio.
enum MotionCurve: Equatable {
    case spring(response: Double, damping: Double)
    /// Кривая Безье, как CubicBezierEasing на Android. Y больше 1 — перелёт («отскок»).
    case bezier(Double, Double, Double, Double, duration: Double, delay: Double = 0)

    var isSpring: Bool { if case .spring = self { return true } else { return false } }

    /// Есть ли отскок: пружина с затуханием меньше 1 или кривая, которая выходит за конечное значение.
    var overshoots: Bool {
        switch self {
        case .spring(_, let damping): damping < 1
        case let .bezier(_, y1, _, y2, _, _): y1 > 1 || y2 > 1 || y1 < 0 || y2 < 0
        }
    }

    var animation: Animation {
        switch self {
        case let .spring(response, damping): .spring(response: response, dampingFraction: damping)
        case let .bezier(x1, y1, x2, y2, duration, delay): .timingCurve(x1, y1, x2, y2, duration: duration).delay(delay)
        }
    }
}

/// Все анимации приложения — только эти пресеты (SignifyMotion и эффекты Effects.kt на Android).
/// При «Уменьшить движение» каждый пресет становится спокойным: без пружин и отскоков.
enum MotionPreset: CaseIterable {
    /// Кнопка и карточка проседают на грань (chunky, SignifyMotion.bouncy).
    case press
    /// Полоса и кольцо прогресса доезжают до значения (SignifyMotion.gentle).
    case settle
    /// Вариант ответа меняет цвет: выбран, верно, неверно.
    case select
    /// «+XP», значок ответа, медаль: 0.6 → 1.12 → 1 (popIn).
    case pop
    /// Стикер «шлёпается» в альбом (slapIn).
    case slap
    /// Панель ответа выезжает снизу с пружинкой.
    case panelIn
    /// Панель ответа уезжает.
    case panelOut
    /// Новое задание урока проявляется (чуть позже, чем гаснет старое).
    case swapIn
    /// Прошлое задание урока гаснет.
    case swapOut
    /// Карточка знакомства с буквой проявляется.
    case pageIn
    /// Прошлая карточка знакомства гаснет.
    case pageOut
    /// Итог урока, новая глава, окно достижения появляются.
    case appear
    /// Диалог появляется и исчезает.
    case dialog
    /// Бегущий счётчик XP и минут (AnimatedNumber).
    case count
    /// Прокрутка к пояснениям ответа.
    case scroll
    /// Шаг онбординга сменяется: новый въезжает сбоку, старый уезжает (250 мс, как на Android).
    case step
    /// Приветствие онбординга проявляется и поднимается (420 мс).
    case intro

    /// Кривая: как на Android; при «Уменьшить движение» — спокойная, без пружин.
    func curve(reduceMotion: Bool) -> MotionCurve {
        let full = fullCurve
        guard reduceMotion, full.isSpring || full.overshoots else { return full }
        switch self {
        case .settle, .appear: return Motion.easing(Motion.standard)
        default: return Motion.easing(Motion.quick)
        }
    }

    func animation(reduceMotion: Bool) -> Animation { curve(reduceMotion: reduceMotion).animation }

    private var fullCurve: MotionCurve {
        switch self {
        case .press: Motion.bouncy
        case .settle, .dialog: Motion.gentle
        case .select: Motion.easing(Motion.quick)
        case .pop: .bezier(0.3, 1.6, 0.5, 1, duration: 0.6)
        case .slap: .bezier(0.3, 1.5, 0.5, 1, duration: 0.7)
        case .panelIn: .spring(response: Motion.response(stiffness: 400), damping: 0.62)
        case .panelOut, .swapOut: Motion.easing(Motion.quick)
        case .swapIn: Motion.easing(0.2, delay: 0.06)
        case .pageIn: Motion.easing(0.18)
        case .pageOut: Motion.easing(0.12)
        case .appear, .scroll: Motion.easing(Motion.standard)
        case .count: Motion.easing(Motion.slow * 2)
        case .step: Motion.easing(Motion.step)
        case .intro: Motion.easing(Motion.intro)
        }
    }
}

/// Числа движения (SignifyMotion на Android) и правила «Уменьшить движение».
enum Motion {
    /// Spring.DampingRatioNoBouncy + StiffnessMediumLow.
    static let gentle = MotionCurve.spring(response: Motion.response(stiffness: 400), damping: 1)
    /// Spring.DampingRatioMediumBouncy + StiffnessMedium.
    static let bouncy = MotionCurve.spring(response: Motion.response(stiffness: 1500), damping: 0.5)
    static let quick = 0.15, standard = 0.28, slow = 0.45
    /// Смена шага онбординга (STEP_MS на Android) и появление приветствия.
    static let step = 0.25, intro = 0.42

    /// Период плавания барса и пузыря «Старт!» туда и обратно (gentleFloat: 2 с в одну сторону).
    static let floatPeriod = 4.0
    /// Блик бежит по полосе прогресса.
    static let shinePeriod = 2.2
    /// Волна вокруг текущего уровня на карте.
    static let pulsePeriod = 1.8
    /// Конфетти летит один раз.
    static let confettiDuration = 2.6
    /// Повторяющимся украшениям (плавание, блик, пульс) хватает 30 кадров в секунду: меньше расход батареи.
    static let loopFrameInterval = 1.0 / 30

    /// Пружина Compose (масса 1) → response SwiftUI.
    static func response(stiffness: Double) -> Double { 2 * .pi / stiffness.squareRoot() }

    /// FastOutSlowIn — стандартная кривая Android (tween по умолчанию).
    static func easing(_ duration: Double, delay: Double = 0) -> MotionCurve { .bezier(0.4, 0, 0.2, 1, duration: duration, delay: delay) }

    /// Значение FastOutSlowIn в точке t (0…1) — для повторяющихся анимаций по часам.
    static func fastOutSlowIn(_ t: Double) -> Double { bezierY(0.4, 0, 0.2, 1, at: min(max(t, 0), 1)) }

    /// Y кривой Безье (0,0)–(x1,y1)–(x2,y2)–(1,1) при данном X (поиск делением пополам).
    static func bezierY(_ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double, at x: Double) -> Double {
        func coord(_ a: Double, _ b: Double, _ t: Double) -> Double { 3 * (1 - t) * (1 - t) * t * a + 3 * (1 - t) * t * t * b + t * t * t }
        var lo = 0.0, hi = 1.0, t = x
        for _ in 0..<24 {
            t = (lo + hi) / 2
            if coord(x1, x2, t) < x { lo = t } else { hi = t }
        }
        return coord(y1, y2, t)
    }

    /// Конфетти, блик, плавание и пульс — только когда движение не уменьшено.
    static func decorations(reduceMotion: Bool) -> Bool { !reduceMotion }

    /// Уменьшать ли движение: системная настройка или флаг превью для скриншотов.
    static func isReduced(system: Bool, forced: Bool) -> Bool { system || forced }

    /// Флаг превью `-reduceMotion YES`: действует только в режиме просмотра `-uiPreview`.
    static func forcedByPreview(arguments: [String]) -> Bool {
        guard arguments.contains("-uiPreview"), let i = arguments.firstIndex(of: "-reduceMotion"), i + 1 < arguments.count else { return false }
        return ["YES", "yes", "1", "true", "TRUE"].contains(arguments[i + 1])
    }

    /// Флаг превью этого запуска.
    static let previewForced = Motion.forcedByPreview(arguments: ProcessInfo.processInfo.arguments)
}

private struct ReduceMotionKey: EnvironmentKey { static let defaultValue = false }
extension EnvironmentValues {
    /// «Уменьшить движение» для экранов Signify: системная настройка или флаг превью. Читать его, а не accessibilityReduceMotion.
    var signifyReduceMotion: Bool {
        get { self[ReduceMotionKey.self] }
        set { self[ReduceMotionKey.self] = newValue }
    }
}

/// Кладёт в окружение итоговый признак «Уменьшить движение».
private struct MotionEnvironment: ViewModifier {
    let forced: Bool
    @Environment(\.accessibilityReduceMotion) private var system
    func body(content: Content) -> some View {
        content.environment(\.signifyReduceMotion, Motion.isReduced(system: system, forced: forced))
    }
}

/// Анимация из пресета при изменении `value` (вместо голых `.animation(.spring(...))`).
private struct PresetAnimation<Value: Equatable>: ViewModifier {
    let preset: MotionPreset
    let value: Value
    @Environment(\.signifyReduceMotion) private var reduceMotion
    func body(content: Content) -> some View {
        content.animation(preset.animation(reduceMotion: reduceMotion), value: value)
    }
}

extension View {
    func motion<Value: Equatable>(_ preset: MotionPreset, value: Value) -> some View {
        modifier(PresetAnimation(preset: preset, value: value))
    }
}

/// Переходы (появление и исчезновение) из пресетов. Анимация вшита в переход, поэтому соседи
/// не анимируют свои размеры: меняются только прозрачность и сдвиг самого элемента.
enum MotionTransition {
    /// Смена задания урока: старое гаснет, новое проявляется поверх (без сдвига раскладки).
    static func swap(reduceMotion: Bool) -> AnyTransition {
        .asymmetric(insertion: .opacity.animation(MotionPreset.swapIn.animation(reduceMotion: reduceMotion)),
                    removal: .opacity.animation(MotionPreset.swapOut.animation(reduceMotion: reduceMotion)))
    }

    /// Карточки знакомства с буквами.
    static func page(reduceMotion: Bool) -> AnyTransition {
        .asymmetric(insertion: .opacity.animation(MotionPreset.pageIn.animation(reduceMotion: reduceMotion)),
                    removal: .opacity.animation(MotionPreset.pageOut.animation(reduceMotion: reduceMotion)))
    }

    /// Панель ответа выезжает снизу; при «Уменьшить движение» — только проявляется.
    static func panel(reduceMotion: Bool) -> AnyTransition {
        let move: AnyTransition = reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity)
        return .asymmetric(insertion: move.animation(MotionPreset.panelIn.animation(reduceMotion: reduceMotion)),
                           removal: move.animation(MotionPreset.panelOut.animation(reduceMotion: reduceMotion)))
    }

    /// Итог урока, новая глава, окно достижения: проявляются и чуть поднимаются.
    static func appear(reduceMotion: Bool) -> AnyTransition {
        let insertion: AnyTransition = reduceMotion ? .opacity : .opacity.combined(with: .offset(y: Spacing.lg))
        return .asymmetric(insertion: insertion.animation(MotionPreset.appear.animation(reduceMotion: reduceMotion)),
                           removal: .opacity.animation(MotionPreset.swapOut.animation(reduceMotion: reduceMotion)))
    }

    /// Шаг онбординга: вперёд — новый въезжает справа на треть ширины, старый уходит влево (назад — наоборот).
    /// При «Уменьшить движение» — только смена прозрачности.
    static func step(forward: Bool, distance: CGFloat, reduceMotion: Bool) -> AnyTransition {
        let animation = MotionPreset.step.animation(reduceMotion: reduceMotion)
        guard !reduceMotion else { return AnyTransition.opacity.animation(animation) }
        let dir: CGFloat = forward ? 1 : -1
        return .asymmetric(insertion: AnyTransition.offset(x: dir * distance / 3).combined(with: .opacity).animation(animation),
                           removal: AnyTransition.offset(x: -dir * distance / 3).combined(with: .opacity).animation(animation))
    }

    /// Карточка диалога (анимацию даёт `.motion(.dialog, …)` у диалога).
    static func dialog(reduceMotion: Bool) -> AnyTransition {
        reduceMotion ? .opacity : .scale(scale: 0.9).combined(with: .opacity)
    }
}

extension View {
    /// Тема из настроек: как в системе, светлая или тёмная.
    func signifyTheme(_ mode: ThemeMode) -> some View {
        preferredColorScheme(mode == .light ? .light : mode == .dark ? .dark : nil)
            .tint(SignifyColor.primary)
            .font(SignifyFont.bodyLarge())
            .foregroundStyle(SignifyColor.onBackground)
            .environment(\.themeMode, mode)
            .modifier(MotionEnvironment(forced: Motion.previewForced))
    }
}

private struct ThemeModeKey: EnvironmentKey { static let defaultValue: ThemeMode = .system }
extension EnvironmentValues {
    var themeMode: ThemeMode {
        get { self[ThemeModeKey.self] }
        set { self[ThemeModeKey.self] = newValue }
    }
}

private struct StringsKey: EnvironmentKey { static let defaultValue = L10n(locale: .ru) }
extension EnvironmentValues {
    /// Тексты интерфейса для компонентов дизайн-системы: им не нужен весь AppEnvironment.
    /// Кладёт SignifyApp (`env.strings`); без него — русские строки.
    var signifyStrings: L10n {
        get { self[StringsKey.self] }
        set { self[StringsKey.self] = newValue }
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
