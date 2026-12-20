import SwiftUI

// Анимации и эффекты Signify (порт ui/designsystem/Effects.kt и Stickers.kt).
// Кривые — только пресеты MotionPreset (Theme.swift). При «Уменьшить движение» (signifyReduceMotion)
// нет пружин, конфетти, блика, плавания и пульса: элементы просто появляются.

/// Повторяющаяся анимация по часам: `phase` идёт 0 → 1 за `period` секунд и начинается заново.
/// Идёт, только пока вид на экране и движение не уменьшено; иначе стоит в покое (phase = 0).
/// От перерисовок не перезапускается: фаза считается от времени, а не от состояния.
struct Looping<Content: View>: View {
    let period: Double
    var enabled = true
    @ViewBuilder let content: (Double) -> Content
    @Environment(\.signifyReduceMotion) private var reduceMotion
    @State private var visible = false
    @State private var start = Date()

    var body: some View {
        let running = enabled && visible && Motion.decorations(reduceMotion: reduceMotion)
        TimelineView(.animation(minimumInterval: Motion.loopFrameInterval, paused: !running)) { timeline in
            content(running ? Self.phase(timeline.date.timeIntervalSince(start), period: period) : 0)
        }
        .onAppear { visible = true }
        .onDisappear { visible = false }
    }

    static func phase(_ elapsed: Double, period: Double) -> Double {
        guard period > 0 else { return 0 }
        let r = elapsed.truncatingRemainder(dividingBy: period) / period
        return r < 0 ? r + 1 : r
    }
}

/// Плавное покачивание (маскот дышит, пузырь «Старт!»): вверх на 5 pt за 2 с и обратно.
struct GentleFloat: ViewModifier {
    var enabled = true
    @ViewBuilder func body(content: Content) -> some View {
        if enabled {
            Looping(period: Motion.floatPeriod) { phase in
                let there = phase * 2
                content.offset(y: -5 * Motion.fastOutSlowIn(there < 1 ? there : 2 - there))
            }
        } else {
            content
        }
    }
}

/// Появление с отскоком: 0.6 → 1.12 → 1 («+XP», значок ответа). Без движения — сразу на месте.
struct PopIn: ViewModifier {
    var delay: Double = 0
    @Environment(\.signifyReduceMotion) private var reduceMotion
    @State private var shown = false
    func body(content: Content) -> some View {
        content
            .scaleEffect(shown || reduceMotion ? 1 : 0.6)
            .onAppear {
                guard !shown else { return }
                withAnimation(MotionPreset.pop.animation(reduceMotion: reduceMotion).delay(delay)) { shown = true }
            }
    }
}

/// Стикер «шлёпается» в альбом: падает крупным и с поворотом, потом встаёт на место.
/// Без движения — просто проявляется.
struct SlapIn: ViewModifier {
    var delay: Double = 0
    @Environment(\.signifyReduceMotion) private var reduceMotion
    @State private var k: Double = 0
    func body(content: Content) -> some View {
        let m = reduceMotion ? 1 : k
        content
            .scaleEffect(1.6 - 0.6 * m)
            .rotationEffect(.degrees(-20 * (1 - m)))
            .opacity(min(k * 1.5, 1))
            .onAppear {
                guard k == 0 else { return }
                withAnimation(MotionPreset.slap.animation(reduceMotion: reduceMotion).delay(delay)) { k = 1 }
            }
    }
}

extension View {
    func gentleFloat(_ enabled: Bool = true) -> some View { modifier(GentleFloat(enabled: enabled)) }
    func popIn(delay: Double = 0) -> some View { modifier(PopIn(delay: delay)) }
    func slapIn(delay: Double = 0) -> some View { modifier(SlapIn(delay: delay)) }
}

/// Конфетти один раз при успехе (итог урока, новая глава, достижение).
/// Кадры идут только 2,6 с и только пока конфетти на экране; потом часы останавливаются.
struct Confetti: View {
    @Environment(\.signifyReduceMotion) private var reduceMotion
    @State private var start = Date()
    @State private var running = false
    private let parts: [Piece]
    private static let colors: [Color] = [SignifyColor.primary, SignifyColor.secondary, SignifyColor.tertiary, SignifyColor.success, SignifyColor.reward]

    private struct Piece { let x0, delay, drift, speed, angle: Double; let color: Int }

    init(pieces: Int = 70) {
        var rng = SplitMix(seed: 7)
        parts = (0..<pieces).map { _ in
            Piece(x0: rng.next(), delay: rng.next() * 0.3, drift: (rng.next() - 0.5) * 0.6, speed: 0.6 + rng.next() * 0.8,
                  angle: rng.next() * 360, color: Int(rng.next() * 5) % 5)
        }
    }

    var body: some View {
        if !Motion.decorations(reduceMotion: reduceMotion) { EmptyView() } else {
            TimelineView(.animation(minimumInterval: nil, paused: !running)) { timeline in
                let p = running ? timeline.date.timeIntervalSince(start) / Motion.confettiDuration : 1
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
                        c.fill(Path(rect), with: .color(Self.colors[part.color].opacity(1 - t * 0.6)))
                    }
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .task {
                // Один полёт: запускаем при появлении и останавливаем часы, когда конфетти упало.
                guard Date().timeIntervalSince(start) < Motion.confettiDuration else { return }
                running = true
                let left = Motion.confettiDuration - Date().timeIntervalSince(start)
                try? await Task.sleep(nanoseconds: UInt64(max(left, 0) * 1_000_000_000))
                running = false
            }
            .onDisappear { running = false }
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
            .contentTransition(.numericText())
            .motion(.count, value: value)
    }
}
