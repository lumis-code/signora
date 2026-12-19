import SignifyCore
import SwiftUI

// Карта обучения (порт ui/course/LearningPath.kt): извилистая тропа уровней, как в горах — дом снежного барса.
// Главы — баннеры с прогрессом, внутри — круглые узлы; после каждых 4 уровней и в конце главы — контрольная точка.
// Статусы — из журнала прохождений (LearningOverview). У будущих уровней только название и замок.

private let checkpointEvery = 4
private let rowHeight: CGFloat = 104
private let nodeSize: CGFloat = 76
private let currentNodeSize: CGFloat = 88
/// Ширина подписи под узлом: длинное название уменьшается, а не уходит за край экрана.
private let nodeLabelWidth: CGFloat = nodeSize * 2

private enum PathEntry: Identifiable {
    case banner(ModuleItem)
    case node(chapter: ModuleItem, index: Int, level: LessonItem, pos: Int, first: Bool, last: Bool, current: Bool)
    case checkpoint(chapter: ModuleItem, afterLevels: Int, reached: Bool, final: Bool, pos: Int, last: Bool)
    case soon(ModuleItem)

    var id: String {
        switch self {
        case .banner(let m): "banner-\(m.id)"
        case .node(_, _, let level, _, _, _, _): "node-\(level.id)"
        case .checkpoint(let m, let n, _, _, _, _): "cp-\(m.id)-\(n)"
        case .soon(let m): "soon-\(m.id)"
        }
    }
}

/// Положение точки тропы по горизонтали: −1…1 (плавная змейка).
private func wave(_ pos: Int) -> CGFloat { CGFloat(sin(Double(pos) * .pi / 4)) * 0.9 }

private func buildEntries(_ modules: [ModuleItem]) -> [PathEntry] {
    let currentId = modules.flatMap(\.lessons).first { $0.status == .next }?.id
    var out: [PathEntry] = []
    for m in modules {
        out.append(.banner(m))
        if m.stub || m.lessons.isEmpty { out.append(.soon(m)); continue }
        var points: [PathEntry] = []
        var pos = 0
        for (i, level) in m.lessons.enumerated() {
            points.append(.node(chapter: m, index: i, level: level, pos: pos, first: false, last: false, current: level.id == currentId))
            pos += 1
            let count = i + 1
            let isEnd = count == m.lessons.count
            if count % checkpointEvery == 0 || isEnd {
                let reached = m.lessons.prefix(count).allSatisfy { $0.status == .done }
                points.append(.checkpoint(chapter: m, afterLevels: count, reached: reached, final: isEnd, pos: pos, last: false))
                pos += 1
            }
        }
        for (i, p) in points.enumerated() {
            let first = i == 0, last = i == points.count - 1
            switch p {
            case let .node(c, idx, l, ps, _, _, cur): out.append(.node(chapter: c, index: idx, level: l, pos: ps, first: first, last: last, current: cur))
            case let .checkpoint(c, n, r, f, ps, _): out.append(.checkpoint(chapter: c, afterLevels: n, reached: r, final: f, pos: ps, last: last))
            default: out.append(p)
            }
        }
    }
    return out
}

/// Карта обучения. При первом открытии сама прокручивается к текущему уровню.
struct LearningPath<Header: View>: View {
    let modules: [ModuleItem]
    @ViewBuilder var header: () -> Header
    @State private var scrolled = false
    /// Точки тропы пересобираются, только когда поменялись главы (а не при каждой перерисовке).
    @State private var entriesMemo = Memo<[ModuleItem], [PathEntry]>()

    var body: some View {
        let entries = entriesMemo.value(for: modules) { buildEntries($0) }
        GeometryReader { geo in
            let amplitude = min(max((min(geo.size.width, Spacing.contentMaxWidth) - currentNodeSize) / 2 - 40, 40), 110)
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 0) {
                        header()
                        ForEach(Array(entries.enumerated()), id: \.element.id) { idx, e in
                            row(e, amplitude: amplitude)
                                // Верхние строки поверх нижних: подписи узлов не перекрывает тропа следующей строки.
                                .zIndex(Double(entries.count - idx) + (isCurrent(e) ? Double(entries.count) : 0))
                                .id(e.id)
                        }
                    }
                    .padding(.horizontal, Spacing.md)
                    .padding(.bottom, Spacing.xxl)
                    .contentWidth()
                }
                .onAppear {
                    guard !scrolled else { return }
                    scrolled = true
                    if let i = entries.firstIndex(where: isCurrent), i > 2 { proxy.scrollTo(entries[i].id, anchor: .center) }
                }
            }
        }
    }

    private func isCurrent(_ e: PathEntry) -> Bool { if case .node(_, _, _, _, _, _, true) = e { return true } else { return false } }

    @ViewBuilder private func row(_ e: PathEntry, amplitude: CGFloat) -> some View {
        switch e {
        case .banner(let m): ChapterBanner(chapter: m)
        case .soon(let m): SoonBlock(chapter: m)
        case let .node(_, index, level, pos, first, last, current):
            PathRow(pos: pos, first: first, last: last, amplitude: amplitude, roadDone: level.status == .done, tall: current) {
                LevelNode(index: index, level: level, pos: pos, current: current)
            }
        case let .checkpoint(_, after, reached, final, pos, last):
            PathRow(pos: pos, first: false, last: last, amplitude: amplitude, roadDone: reached) {
                CheckpointNode(afterLevels: after, reached: reached, final: final)
            }
        }
    }
}

/// Строка тропы: участок дорожки от прошлой точки к этой и дальше, декор по краям, узел на изгибе змейки.
private struct PathRow<Node: View>: View {
    let pos: Int, first: Bool, last: Bool, amplitude: CGFloat, roadDone: Bool
    var tall = false
    @ViewBuilder var node: () -> Node
    /// Подпись под узлом растёт со шрифтом (labelMedium — стиль footnote); строка тропы растёт на разницу.
    @ScaledMetric(relativeTo: .footnote) private var labelHeight: CGFloat = SignifyFont.labelMediumLineHeight

    var body: some View {
        let x = wave(pos)
        let h = (tall ? rowHeight + 56 : rowHeight) + max(labelHeight - SignifyFont.labelMediumLineHeight, 0)
        ZStack {
            Canvas { ctx, size in
                let cx = size.width / 2
                func xAt(_ p: CGFloat) -> CGFloat { cx + amplitude * p }
                let me = CGPoint(x: xAt(x), y: size.height / 2)
                let width: CGFloat = 18
                drawDecor(&ctx, size: size, pos: pos, side: x >= 0 ? -1 : 1)
                var road = Path()
                if !first {
                    let top = CGPoint(x: xAt((wave(pos - 1) + x) / 2), y: 0)
                    road.move(to: top)
                    road.addCurve(to: me, control1: CGPoint(x: top.x, y: size.height * 0.25), control2: CGPoint(x: me.x, y: size.height * 0.25))
                } else { road.move(to: me) }
                if !last {
                    let bottom = CGPoint(x: xAt((wave(pos + 1) + x) / 2), y: size.height)
                    road.addCurve(to: bottom, control1: CGPoint(x: me.x, y: size.height * 0.75), control2: CGPoint(x: bottom.x, y: size.height * 0.75))
                }
                ctx.stroke(road, with: .color(SignifyColor.outlineVariant), style: StrokeStyle(lineWidth: width, lineCap: .round))
                if roadDone { ctx.stroke(road, with: .color(SignifyColor.success.opacity(0.45)), style: StrokeStyle(lineWidth: width * 0.45, lineCap: .round)) }
            }
            .accessibilityHidden(true)
            node().offset(x: amplitude * x)
        }
        .frame(height: h)
        .frame(maxWidth: .infinity)
    }

    /// Горы со снежными шапками, звёздочки и кустики — детерминированно по номеру точки.
    private func drawDecor(_ ctx: inout GraphicsContext, size: CGSize, pos: Int, side: CGFloat) {
        let w = size.width, h = size.height
        let baseX = side < 0 ? w * 0.14 : w * 0.86
        let decor = SignifyColor.primaryContainer, soft = SignifyColor.surfaceVariant, snow = SignifyColor.surfaceContainerLowest
        switch pos % 6 {
        case 1:
            let s: CGFloat = 28, bottom = h * 0.78
            mountain(&ctx, cx: baseX - s * 0.6, bottom: bottom, s: s * 1.1, color: soft, snow: snow)
            mountain(&ctx, cx: baseX + s * 0.5, bottom: bottom, s: s * 0.8, color: decor, snow: snow)
        case 3:
            sparkle(&ctx, CGPoint(x: baseX, y: h * 0.35), 7, decor)
            sparkle(&ctx, CGPoint(x: baseX + side * 18, y: h * 0.6), 4, soft)
            sparkle(&ctx, CGPoint(x: baseX - side * 10, y: h * 0.75), 5, decor)
        case 5:
            let r: CGFloat = 10, c = CGPoint(x: baseX, y: h * 0.62)
            for (dx, dy, k) in [(0.0, 0.0, 1.2), (1.3, 0.3, 1.0), (-1.2, 0.35, 0.9)] as [(CGFloat, CGFloat, CGFloat)] {
                let rr = r * k
                ctx.fill(Path(ellipseIn: CGRect(x: c.x + dx * r - rr, y: c.y + dy * r - rr, width: rr * 2, height: rr * 2)), with: .color(soft))
            }
        default: break
        }
    }

    private func mountain(_ ctx: inout GraphicsContext, cx: CGFloat, bottom: CGFloat, s: CGFloat, color: Color, snow: Color) {
        let peak = CGPoint(x: cx, y: bottom - s)
        var p = Path(); p.move(to: CGPoint(x: cx - s, y: bottom)); p.addLine(to: peak); p.addLine(to: CGPoint(x: cx + s, y: bottom)); p.closeSubpath()
        ctx.fill(p, with: .color(color))
        let k: CGFloat = 0.32
        var cap = Path()
        cap.move(to: CGPoint(x: peak.x - s * k, y: peak.y + s * k)); cap.addLine(to: peak)
        cap.addLine(to: CGPoint(x: peak.x + s * k, y: peak.y + s * k)); cap.addLine(to: CGPoint(x: peak.x + s * k * 0.4, y: peak.y + s * k * 0.75))
        cap.addLine(to: CGPoint(x: peak.x, y: peak.y + s * k)); cap.addLine(to: CGPoint(x: peak.x - s * k * 0.4, y: peak.y + s * k * 0.75))
        cap.closeSubpath()
        ctx.fill(cap, with: .color(snow))
    }

    private func sparkle(_ ctx: inout GraphicsContext, _ c: CGPoint, _ r: CGFloat, _ color: Color) {
        var p = Path()
        p.move(to: CGPoint(x: c.x, y: c.y - r))
        p.addQuadCurve(to: CGPoint(x: c.x + r, y: c.y), control: c)
        p.addQuadCurve(to: CGPoint(x: c.x, y: c.y + r), control: c)
        p.addQuadCurve(to: CGPoint(x: c.x - r, y: c.y), control: c)
        p.addQuadCurve(to: CGPoint(x: c.x, y: c.y - r), control: c)
        ctx.fill(p, with: .color(color))
    }
}

/// Баннер главы: номер, название, описание, прогресс и хребет на фоне.
private struct ChapterBanner: View {
    let chapter: ModuleItem
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let active = !chapter.stub && !chapter.lessons.isEmpty
        let bg = active ? SignifyColor.hero : SignifyColor.surfaceContainerHigh
        let fg = active ? SignifyColor.onHero : SignifyColor.onSurfaceVariant
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(env.strings("chapter_n", chapter.number)).font(SignifyFont.labelLarge()).paragraph()
                Spacer(minLength: Spacing.sm)
                if !active { StatusBadge(text: env.strings("soon"), color: fg) }
            }
            Text(chapter.title).font(SignifyFont.headlineSmall()).paragraph()
            Text(chapter.description).font(SignifyFont.bodyMedium()).foregroundStyle(fg.opacity(0.85)).paragraph()
            if active {
                SignifyProgressBar(progress: chapter.progress, height: 10, color: fg, track: fg.opacity(0.18)).padding(.top, Spacing.sm)
                Text(env.strings.plural("levels_done_of", count: chapter.lessons.count, chapter.doneCount, chapter.lessons.count))
                    .font(SignifyFont.bodySmall()).padding(.top, 4)
            }
        }
        .foregroundStyle(fg)
        .padding(Spacing.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            shape.fill(bg).overlay {
                Canvas { ctx, size in
                    let w = size.width, h = size.height
                    var p = Path()
                    p.move(to: CGPoint(x: w * 0.45, y: h))
                    for (x, y) in [(0.62, 0.45), (0.7, 0.62), (0.82, 0.25), (0.95, 0.55), (1.0, 0.45), (1.0, 1.0)] as [(CGFloat, CGFloat)] {
                        p.addLine(to: CGPoint(x: w * x, y: h * y))
                    }
                    p.closeSubpath()
                    ctx.fill(p, with: .color(fg.opacity(0.12)))
                }
                .clipShape(shape)
            }
        }
        .modifier(EdgeIf(active: active))
        .padding(.top, Spacing.lg).padding(.bottom, Spacing.sm)
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isHeader)
        .accessibilityLabel(active ? env.strings("path_chapter_cd_active", chapter.number, chapter.title, chapter.doneCount, chapter.lessons.count)
                                   : env.strings("path_chapter_cd_soon", chapter.number, chapter.title))
    }

    private struct EdgeIf: ViewModifier {
        let active: Bool
        func body(content: Content) -> some View {
            if active { content.cardEdge(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous), edge: SignifyColor.primaryEdge, depth: 6) }
            else { content }
        }
    }
}

/// Глава без уровней: честно говорим, что она готовится.
private struct SoonBlock: View {
    let chapter: ModuleItem
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        HStack(spacing: Spacing.sm) {
            Image(systemName: "lock.fill").foregroundStyle(SignifyColor.onSurfaceVariant)
                .frame(width: 44, height: 44).background(Circle().fill(SignifyColor.surfaceContainerHighest))
            Text(env.strings("path_chapter_preparing")).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            Spacer(minLength: 0)
        }
        .padding(Spacing.sm)
    }
}

/// Узел уровня: «объёмная» кнопка с бортиком снизу, при нажатии проседает.
private struct LevelNode: View {
    let index: Int
    let level: LessonItem
    let pos: Int
    let current: Bool
    @EnvironmentObject private var env: AppEnvironment

    private var colors: (Color, Color, Color) {
        switch level.status {
        case .done: (SignifyColor.success, SignifyColor.onSuccess, SignifyColor.successEdge)
        case .next, .available: (SignifyColor.primary, SignifyColor.onPrimary, SignifyColor.primaryEdge)
        case .comingSoon, .locked: (SignifyColor.surfaceContainerHighest, SignifyColor.onSurfaceVariant, SignifyColor.softEdge)
        }
    }
    private var statusKey: String {
        switch level.status {
        case .done: "level_status_done"
        case .next: "level_status_current"
        case .available: "level_status_available"
        case .comingSoon: "level_status_locked"
        case .locked: "level_status_closed"
        }
    }

    var body: some View {
        let size = current ? currentNodeSize : nodeSize
        let face = colors.0, fg = colors.1, ledge = colors.2
        let muted = level.status == .comingSoon || level.status == .locked
        ZStack {
            if current { PulseRing(size: size) }
            NavigationLink(value: Route.level(level.id)) {
                ZStack {
                    Capsule().fill(.white.opacity(0.25)).frame(width: size * 0.5, height: 8).frame(maxHeight: .infinity, alignment: .top).padding(.top, 8)
                    nodeLabel(fg: fg)
                }
                .frame(width: size, height: size)
            }
            .buttonStyle(ChunkyStyle(face: face, content: fg, edge: ledge, depth: 6, minHeight: size, fullWidth: false, hPadding: 0, vPadding: 0))
            .accessibilityLabel(env.strings("level_node_cd", index + 1, level.title, env.strings(statusKey)))
        }
        .frame(width: size, height: size + 6)
        .overlay(alignment: .bottom) {
            Text(level.letters.isEmpty ? level.title : "\(index + 1) · " + level.letters.map(\.char).joined(separator: " "))
                .font(SignifyFont.labelMedium())
                .foregroundStyle(muted ? SignifyColor.onSurfaceVariant : SignifyColor.onSurface)
                .lineLimit(1).minimumScaleFactor(0.6)
                .frame(width: nodeLabelWidth)
                // Верх подписи — сразу под узлом, какой бы высоты ни была строка.
                .alignmentGuide(.bottom) { $0[.top] }
                .offset(y: 2)
                .accessibilityHidden(true)
        }
        .overlay(alignment: .top) {
            if current { StartBubble().fixedSize().offset(y: -34) }
        }
        .overlay {
            // Барс сидит рядом с текущим уровнем.
            if current { Mascot(.hello, size: 96).fixedSize().offset(x: wave(pos) >= 0 ? -110 : 110).accessibilityHidden(true) }
        }
    }

    @ViewBuilder private func nodeLabel(fg: Color) -> some View {
        switch level.status {
        case .done: Image(systemName: "checkmark").font(.system(size: 30, weight: .black)).foregroundStyle(fg)
        case .comingSoon, .locked: Image(systemName: "lock.fill").font(.system(size: 24, weight: .bold)).foregroundStyle(fg)
        default:
            if !level.letters.isEmpty {
                // Буквы уровня; буквы без материала приглушены.
                HStack(spacing: 0) {
                    ForEach(Array(level.letters.enumerated()), id: \.offset) { _, l in
                        Text(l.char).font(SignifyFont.titleLarge()).foregroundStyle(l.ready ? fg : fg.opacity(0.45))
                    }
                }
            } else {
                let last = level.title.split(separator: " ").last.map(String.init) ?? ""
                Text(last.count <= 3 ? last : "\(index + 1)").font(SignifyFont.headlineMedium()).foregroundStyle(fg)
            }
        }
    }
}

/// Тёмный пузырь «Старт!» над текущим уровнем, с хвостиком вниз.
private struct StartBubble: View {
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: 0) {
            Text(env.strings("path_start")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onTooltip)
                .padding(.horizontal, 14).padding(.vertical, 6)
                .background(RoundedRectangle(cornerRadius: 14).fill(SignifyColor.tooltip))
            Triangle().fill(SignifyColor.tooltip).frame(width: 14, height: 7)
        }
        .gentleFloat()
        .accessibilityHidden(true)
    }
}

private struct Triangle: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path(); p.move(to: CGPoint(x: r.minX, y: r.minY)); p.addLine(to: CGPoint(x: r.maxX, y: r.minY)); p.addLine(to: CGPoint(x: r.midX, y: r.maxY)); p.closeSubpath()
        return p
    }
}

/// Мягкая волна вокруг текущего уровня. Идёт, только пока узел на экране; при «Уменьшить движение» — кольцо стоит.
private struct PulseRing: View {
    let size: CGFloat
    var body: some View {
        Looping(period: Motion.pulsePeriod) { k in
            Circle().stroke(SignifyColor.primary.opacity(0.35 * (1 - k)), lineWidth: 4)
                .frame(width: size, height: size)
                .scaleEffect(1 + 0.35 * k)
        }
        .accessibilityHidden(true)
    }
}

/// Контрольная точка: после каждых 4 уровней и в конце главы.
private struct CheckpointNode: View {
    let afterLevels: Int, reached: Bool, final: Bool
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        let face = reached ? SignifyColor.reward : SignifyColor.surfaceContainerHighest
        let fg = reached ? SignifyColor.onHero : SignifyColor.onSurfaceVariant
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        let label = env.strings(final ? "checkpoint_final" : "checkpoint")
        Image(systemName: final ? "trophy.fill" : "star.fill").font(.system(size: 28, weight: .bold)).foregroundStyle(fg)
            .frame(width: 70, height: 70)
            .background(shape.fill(face))
            .cardEdge(shape, edge: face.mixed(with: .black, 0.2), depth: 6)
            .overlay(alignment: .bottom) {
                Text(label).font(SignifyFont.labelMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
                    .lineLimit(1).minimumScaleFactor(0.6)
                    .frame(width: nodeLabelWidth)
                    .alignmentGuide(.bottom) { $0[.top] }
                    .offset(y: 2)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(env.strings.plural(reached ? "checkpoint_cd_reached" : "checkpoint_cd_ahead", count: afterLevels, label, afterLevels))
    }
}
