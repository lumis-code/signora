import SignifyCore
import SignifyData
import SwiftUI

// Порт ui/achievements/AchievementUi.kt и AchievementsScreen.kt.

enum AchievementTexts {
    static func title(_ def: AchievementDef, _ s: L10n) -> String { AchievementCatalog.byId(def.id) == nil ? "" : s("ach_\(def.id)") }
    static func description(_ def: AchievementDef, _ s: L10n) -> String { AchievementCatalog.byId(def.id) == nil ? "" : s("ach_\(def.id)_desc") }
    static func category(_ c: AchievementCategory, _ s: L10n) -> String {
        switch c {
        case .learning: s("ach_cat_learning")
        case .consistency: s("ach_cat_consistency")
        case .mastery: s("ach_cat_mastery")
        case .xp: s("ach_cat_xp")
        }
    }

    /// Иконки — SF Symbols, ближайшие к Material-иконкам Android.
    static func icon(_ def: AchievementDef) -> String {
        switch def.id {
        case "first_steps": "figure.walk"
        case "getting_started": "book.fill"
        case "dedicated_learner": "books.vertical.fill"
        case "knowledge_seeker": "lightbulb.fill"
        case "learning_enthusiast": "rosette"
        case "first_five": "hand.raised.fill"
        case "alphabet_explorer": "textformat.abc"
        case "first_words_intro": "hand.wave.fill"
        case "first_day": "sun.max.fill"
        case "streak_3": "flame.fill"
        case "streak_7": "flame.circle.fill"
        case "streak_14": "calendar.badge.clock"
        case "streak_30": "calendar"
        case "perfectionist": "checkmark.seal.fill"
        case "consistent_practice": "arrow.counterclockwise"
        case "sharp_memory": "brain.head.profile"
        case "xp_100": "star.fill"
        case "xp_500": "star.circle.fill"
        case "xp_1000": "sparkles"
        default: "trophy.fill"
        }
    }

    /// Цвет медали по ценности: до 50 XP — абрикос, до 150 — коралл, больше — золото.
    static func medal(_ def: AchievementDef) -> Color {
        if def.reward <= 50 { return SignifyColor.tertiary }
        if def.reward <= 150 { return SignifyColor.primary }
        return SignifyColor.reward
    }
}

/// Достижения по разделам и последние полученные. Считаются один раз на изменение данных
/// (кеш в AppEnvironment), а не в body при каждой перерисовке.
struct AchievementsDigest {
    struct CategorySection { let category: AchievementCategory; let items: [AchievementView]; let unlocked: Int }
    let sections: [CategorySection]
    /// Последние полученные, новые первыми.
    let latest: [AchievementView]

    init(_ state: AchievementsState, latestCount: Int = 3) {
        sections = AchievementCategory.allCases.map { c in
            let items = state.items.filter { $0.def.category == c }
            return CategorySection(category: c, items: items, unlocked: items.filter(\.unlocked).count)
        }
        latest = Array(state.items.filter(\.unlocked).sorted { ($0.unlockedAtMs ?? 0) > ($1.unlockedAtMs ?? 0) }.prefix(latestCount))
    }
}

/// Медаль достижения. `progress` 0…1 рисуется кольцом, пока достижение не получено.
struct AchievementBadge: View {
    let def: AchievementDef
    let unlocked: Bool
    let progress: Double
    var size: CGFloat = 72

    var body: some View {
        let medal = AchievementTexts.medal(def)
        let inner = size * 0.78
        ZStack {
            if !unlocked && progress > 0 {
                Circle().stroke(SignifyColor.outlineVariant, lineWidth: 5).padding(2.5)
                Circle().trim(from: 0, to: min(progress, 1))
                    .stroke(SignifyColor.primary, style: StrokeStyle(lineWidth: 5, lineCap: .round))
                    .rotationEffect(.degrees(-90)).padding(2.5)
            }
            Circle().fill(unlocked ? medal : SignifyColor.surfaceContainerHighest)
                .overlay(Circle().strokeBorder(unlocked ? medal.mixed(with: .black, 0.18) : SignifyColor.outlineVariant, lineWidth: 3))
                .overlay(
                    Image(systemName: AchievementTexts.icon(def)).font(.system(size: inner * 0.42, weight: .bold))
                        .foregroundStyle((unlocked ? SignifyColor.onHero : SignifyColor.onSurfaceVariant).opacity(unlocked ? 1 : 0.55))
                )
                .frame(width: inner, height: inner)
            if !unlocked {
                Image(systemName: "lock.fill").font(.system(size: size * 0.14, weight: .bold)).foregroundStyle(SignifyColor.onSurfaceVariant)
                    .frame(width: size * 0.3, height: size * 0.3)
                    .background(Circle().fill(SignifyColor.surfaceContainer))
                    .overlay(Circle().strokeBorder(SignifyColor.outlineVariant, lineWidth: 1.5))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Полученное достижение: медаль «впрыгивает», конфетти, награда. Показываем по одному.
struct AchievementUnlockedOverlay: View {
    let def: AchievementDef
    let onDismiss: () -> Void
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.signifyReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Color.black.opacity(0.45).ignoresSafeArea().onTapGesture(perform: onDismiss)
            ZStack {
                // Крупный шрифт на маленьком экране: карточка прокручивается, кнопка не уходит за край.
                ViewThatFits(in: .vertical) {
                    card
                    ScrollView { card }
                }
                Confetti(pieces: 40).allowsHitTesting(false)
            }
            .frame(maxWidth: 420)
            .background(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous).fill(SignifyColor.surfaceContainer))
            .clipShape(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous))
            .padding(Spacing.lg)
            .accessibilityAddTraits(.isModal)
        }
        .transition(MotionTransition.appear(reduceMotion: reduceMotion))
        .id(def.id)
    }

    private var card: some View {
        VStack(spacing: Spacing.sm) {
            Text(env.strings("ach_unlocked_title")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                .multilineTextAlignment(.center).paragraph()
            AchievementBadge(def: def, unlocked: true, progress: 1, size: 112).popIn()
            Text(AchievementTexts.title(def, env.strings)).font(SignifyFont.headlineSmall()).multilineTextAlignment(.center).paragraph()
            Text(AchievementTexts.description(def, env.strings)).font(SignifyFont.bodyLarge())
                .foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
            StatusBadge(text: env.strings("result_xp_value", def.reward), color: SignifyColor.reward)
            PrimaryButton(env.strings("action_great"), action: onDismiss).padding(.top, Spacing.xs)
        }
        .padding(Spacing.lg)
    }
}

/// Плашка «новое достижение» на экране итога урока (урок не прерывается).
struct AchievementInlineCard: View {
    let def: AchievementDef
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        HStack(spacing: Spacing.md) {
            AchievementBadge(def: def, unlocked: true, progress: 1, size: 52)
            VStack(alignment: .leading, spacing: 1) {
                Text(env.strings("ach_new")).font(SignifyFont.labelMedium())
                Text(AchievementTexts.title(def, env.strings)).font(SignifyFont.titleMedium()).paragraph()
                Text(AchievementTexts.description(def, env.strings)).font(SignifyFont.bodySmall()).paragraph()
            }
            Spacer(minLength: 0)
            Text(env.strings("result_xp_value", def.reward)).font(SignifyFont.titleMedium()).fixedSize()
        }
        .foregroundStyle(SignifyColor.onPrimaryContainer)
        .padding(Spacing.md)
        .background(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous).fill(SignifyColor.primaryContainer))
        .accessibilityElement(children: .combine)
    }
}

struct AchievementsScreen: View {
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var opened: AchievementView?

    var body: some View {
        let s = env.achievementsState()
        let digest = env.achievementsDigest()
        // С крупным шрифтом в две колонки названия не влезают — одна колонка.
        let columns = Array(repeating: GridItem(.flexible(), spacing: Spacing.sm), count: typeSize.isAccessibilitySize ? 1 : 2)
        ScrollView {
            LazyVGrid(columns: columns, spacing: Spacing.sm) {
                Section {
                    EmptyView()
                } header: { Summary(state: s) }
                ForEach(digest.sections, id: \.category) { section in
                    Section {
                        ForEach(section.items, id: \.def.id) { a in AchievementCard(a: a) { opened = a } }
                    } header: {
                        HStack(alignment: .firstTextBaseline) {
                            Text(AchievementTexts.category(section.category, env.strings)).font(SignifyFont.titleLarge()).paragraph().accessibilityAddTraits(.isHeader)
                            Spacer(minLength: Spacing.sm)
                            Text(env.strings("n_of_m", section.unlocked, section.items.count))
                                .font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).fixedSize()
                        }
                        .padding(.top, Spacing.md)
                    }
                }
            }
            .padding(.horizontal, Spacing.md).padding(.bottom, Spacing.xl)
            .contentWidth()
        }
        .background(SignifyColor.background.ignoresSafeArea())
        .navigationTitle(env.strings("ach_title"))
        .signifyDialog(isPresented: opened != nil, onDismiss: { opened = nil }) {
            if let opened { AchievementDetails(a: opened) { self.opened = nil } }
        }
    }
}

private struct Summary: View {
    let state: AchievementsState
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize
    var body: some View {
        let total = state.items.count
        SignifyCard {
            // С крупным шрифтом барс уходит под текст: строкам и плашке награды нужна вся ширина.
            if typeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: Spacing.sm) {
                    texts(total)
                    mascot
                }
            } else {
                HStack(spacing: Spacing.sm) {
                    texts(total)
                    Spacer(minLength: 0)
                    mascot
                }
            }
        }
    }

    private func texts(_ total: Int) -> some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Text(env.strings("ach_unlocked_of", state.unlockedCount, total)).font(SignifyFont.headlineSmall()).paragraph()
            Text(env.strings("ach_unlocked_label")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            SignifyProgressBar(progress: total == 0 ? 0 : Double(state.unlockedCount) / Double(total), height: 10).padding(.vertical, Spacing.xs)
            // Плашка с текстом длиннее обычной: можно в две строки.
            StatusBadge(text: env.strings("ach_reward_total", state.rewardXp), color: SignifyColor.reward, lines: 2)
        }
    }

    private var mascot: some View {
        Mascot(state.unlockedCount > 0 ? .cheer : .reading, size: 96, animated: false)
    }
}

/// Полученные «светятся», в процессе — с кольцом и числом, закрытые — пунктирная рамка.
private struct AchievementCard: View {
    let a: AchievementView
    let onTap: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    private var statusText: String {
        if a.unlocked { return env.strings("ach_status_unlocked") }
        if a.started { return env.strings("n_of_m", a.progress, a.target) }
        return env.strings("ach_status_locked")
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        let title = AchievementTexts.title(a.def, env.strings)
        let content = VStack(spacing: Spacing.sm) {
            AchievementBadge(def: a.def, unlocked: a.unlocked, progress: a.target == 0 ? 0 : Double(a.progress) / Double(a.target))
            // Две строки с запасом: карточки в ряду одной высоты; длинное название уменьшается, а не обрезается.
            Text(title).font(SignifyFont.titleSmall()).multilineTextAlignment(.center).lineLimit(2, reservesSpace: true).minimumScaleFactor(0.7)
                .foregroundStyle(a.unlocked || a.started ? SignifyColor.onSurface : SignifyColor.onSurfaceVariant)
            Text(a.unlocked ? env.strings("result_xp_value", a.def.reward) : statusText).font(SignifyFont.labelMedium())
                .lineLimit(1).minimumScaleFactor(0.7)
                .foregroundStyle(a.unlocked ? SignifyColor.success : SignifyColor.onSurfaceVariant)
        }
        .padding(Spacing.md).frame(maxWidth: .infinity)

        Group {
            if a.unlocked {
                Button(action: onTap) { content }
                    .buttonStyle(ChunkyStyle(face: SignifyColor.surfaceContainer, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge,
                                             depth: 4, radius: Radius.lg, minHeight: 0, hPadding: 0, vPadding: 0))
            } else {
                Button(action: onTap) {
                    content.background(shape.fill(SignifyColor.surfaceContainerLow))
                        .overlay(DashedBorder(radius: Radius.lg, color: SignifyColor.outline))
                }
                .buttonStyle(.plain)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(title). \(AchievementTexts.description(a.def, env.strings)). \(statusText)")
        .accessibilityAddTraits(.isButton)
    }
}

/// Подробности: что нужно сделать, прогресс, дата получения.
private struct AchievementDetails: View {
    let a: AchievementView
    let onDismiss: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let progress = a.target == 0 ? 0 : Double(a.progress) / Double(a.target)
        AchievementBadge(def: a.def, unlocked: a.unlocked, progress: progress, size: 104)
        Text(AchievementTexts.title(a.def, env.strings)).font(SignifyFont.headlineSmall()).multilineTextAlignment(.center).paragraph()
        Text(AchievementTexts.description(a.def, env.strings)).font(SignifyFont.bodyLarge())
            .foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
        if let ms = a.unlockedAtMs {
            Text(env.strings("ach_unlocked_on", formatDate(ms))).font(SignifyFont.bodySmall())
        } else {
            SignifyProgressBar(progress: progress, height: 10).padding(.top, 4)
            Text(env.strings("n_of_m", a.progress, a.target)).font(SignifyFont.labelLarge())
        }
        StatusBadge(text: env.strings("result_xp_value", a.def.reward), color: SignifyColor.reward)
        PrimaryButton(env.strings("action_ok"), action: onDismiss).padding(.top, Spacing.sm)
    }

    private func formatDate(_ ms: Int64) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: env.locale.tag)
        f.setLocalizedDateFormatFromTemplate("d MMMM yyyy")
        return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }
}
