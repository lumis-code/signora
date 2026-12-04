import SwiftUI

// Анимации и эффекты Signify (порт ui/designsystem/Effects.kt и Stickers.kt).
// Все бесконечные анимации выключаются при «Уменьшить движение».

/// Плавное покачивание (маскот дышит, пузырь «Старт!»).
struct GentleFloat: ViewModifier {
    var enabled = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var up = false
    func body(content: Content) -> some View {
        content
            .offset(y: up ? -5 : 0)
            .onAppear {
                guard enabled, !reduceMotion else { return }
                withAnimation(.easeInOut(duration: 2).repeatForever(autoreverses: true)) { up = true }
            }
    }
}

/// Появление с отскоком: 0.6 → 1.12 → 1 («+XP», значок ответа).
struct PopIn: ViewModifier {
    var delay: Double = 0
    @State private var shown = false
    func body(content: Content) -> some View {
        content
            .scaleEffect(shown ? 1 : 0.6)
            .onAppear { withAnimation(.spring(response: 0.45, dampingFraction: 0.5).delay(delay)) { shown = true } }
    }
}

/// Стикер «шлёпается» в альбом: падает крупным и с поворотом, потом встаёт на место.
struct SlapIn: ViewModifier {
    var delay: Double = 0
    @State private var k: Double = 0
    func body(content: Content) -> some View {
        content
            .scaleEffect(1.6 - 0.6 * k)
            .rotationEffect(.degrees(-20 * (1 - k)))
            .opacity(min(k * 1.5, 1))
            .onAppear { withAnimation(.spring(response: 0.55, dampingFraction: 0.55).delay(delay)) { k = 1 } }
    }
}

extension View {
    func gentleFloat(_ enabled: Bool = true) -> some View { modifier(GentleFloat(enabled: enabled)) }
    func popIn(delay: Double = 0) -> some View { modifier(PopIn(delay: delay)) }
    func slapIn(delay: Double = 0) -> some View { modifier(SlapIn(delay: delay)) }
}

/// Конфетти один раз при успехе (итог урока, новая глава, достижение).
struct Confetti: View {
    var pieces = 70
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()
    private let colors: [Color] = [SignifyColor.primary, SignifyColor.secondary, SignifyColor.tertiary, SignifyColor.success, SignifyColor.reward]

    private struct Piece { let x0, delay, drift, speed, angle: Double; let color: Int }
    private var parts: [Piece] {
        var rng = SplitMix(seed: 7)
        return (0..<pieces).map { _ in
            Piece(x0: rng.next(), delay: rng.next() * 0.3, drift: (rng.next() - 0.5) * 0.6, speed: 0.6 + rng.next() * 0.8,
                  angle: rng.next() * 360, color: Int(rng.next() * 5) % 5)
        }
    }

    var body: some View {
        if reduceMotion { EmptyView() } else {
            TimelineView(.animation) { timeline in
                let p = timeline.date.timeIntervalSince(start) / 2.6
                Canvas { ctx, size in
                    guard p < 1 else { return }
                    for part in parts {
                        let t = min(max((p - part.delay) / (1 - part.delay), 0), 1)
                        guard t > 0 else { continue }
                        let x = size.width * (part.x0 + part.drift * t + 0.03 * sin(t * 12 + part.angle))
                        let y = size.height * (-0.05 + t * part.speed)
                        var c = ctx
                        c.translateBy(x: x, y: y)
                        c.rotate(by: .degrees(part.angle + t * 540))
                        let rect = CGRect(x: -6, y: -3, width: 12, height: 6 + 4 * cos(t * 9))
                        c.fill(Path(rect), with: .color(colors[part.color].opacity(1 - t * 0.6)))
                    }
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}

/// Детерминированный генератор для конфетти (одинаковая картинка каждый раз).
private struct SplitMix {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> Double {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        z ^= z >> 31
        return Double(z >> 11) / Double(1 << 53)
    }
}

/// Бегущий счётчик (XP, минуты): число «докручивается» до нового значения.
struct AnimatedNumber: View {
    let value: Int
    var suffix = ""
    var font: Font = SignifyFont.titleLarge()
    var body: some View {
        Text("\(value)\(suffix)").font(font)
            .contentTransition(.numericText(value: Double(value)))
            .animation(.easeOut(duration: Motion.slow * 2), value: value)
    }
}
