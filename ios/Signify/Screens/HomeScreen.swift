import SignifyCore
import SignifyData
import SwiftUI

/// Главная (порт ui/home/HomeScreen.kt): логотип, приветствие, большая карточка «Продолжить»,
/// дневная цель и серия. Одно главное действие на экране.
struct HomeScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let freezes = env.unnoticedFreezes()
        let pending = env.unnoticedAchievements()
        Group {
            if let data = env.overview() {
                let wallet = env.wallet()
                ScrollView {
                    VStack(alignment: .leading, spacing: Spacing.md) {
                        TopBar(data: data, wallet: wallet)
                        Greeting(data: data)
                        HeroCard(data: data)
                        StatsRow(data: data, wallet: wallet)
                    }
                    .padding(Spacing.md)
                    .contentWidth()
                }
            } else {
                ErrorStateView(retry: { env.changed() })
            }
        }
        .tabRoot()
        // Очередь уведомлений: сначала заморозки, потом достижения — по одному.
        .signifyDialog(isPresented: !freezes.isEmpty, onDismiss: env.markFreezesNoticed) {
            FreezeUsedDialog(days: freezes, left: env.wallet().freezes, onOk: env.markFreezesNoticed)
        }
        .overlay {
            if freezes.isEmpty, let next = pending.first {
                AchievementUnlockedOverlay(def: next) { env.markAchievementsNoticed([next.id]) }
            }
        }
    }
}

private struct TopBar: View {
    let data: LearningOverview
    let wallet: Wallet
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        HStack(spacing: Spacing.sm) {
            BrandLogo(height: 34)
            Spacer()
            StatChip(systemImage: "flame.fill", value: "\(data.summary.streakDays)", tint: SignifyColor.reward,
                     description: env.strings.plural("streak_days_cd", count: data.summary.streakDays, data.summary.streakDays))
            // Баланс XP ведёт в магазин.
            NavigationLink(value: Route.shop) {
                StatChip(systemImage: "star.fill", value: "\(wallet.balance)", tint: SignifyColor.reward,
                         description: env.strings("home_balance_cd", wallet.balance))
            }
            .buttonStyle(.plain)
        }
    }
}

private struct Greeting: View {
    let data: LearningOverview
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            // Регистрации нет (гость): обращаемся «друг», как на Android без имени.
            Text(env.strings("home_hello", env.strings("home_friend")))
                .font(SignifyFont.headlineMedium())
                .accessibilityAddTraits(.isHeader)
            HStack(spacing: Spacing.sm) {
                // Название языка — короткая метка: не больше двух строк, рядом остаётся место плашке «ДЕМО».
                Text(signLanguageTitle(data.profile.languageCode, env)).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                    .lineLimit(2).minimumScaleFactor(0.7)
                if data.course.mock { MockBadge() }
            }
        }
    }
}

/// Большая карточка продолжения обучения с маскотом.
private struct HeroCard: View {
    let data: LearningOverview
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let chapter = data.currentChapter
        let next = data.nextLesson
        let levelIndex = next.flatMap { data.locate($0.id)?.1 } ?? 0
        let shape = RoundedRectangle(cornerRadius: Radius.xl, style: .continuous)
        // С крупным шрифтом барс меньше: тексту остаётся больше места, кнопка «Продолжить» помещается на экран SE.
        let big = typeSize.isAccessibilitySize
        let mascotSize = big ? MascotSize.heroCompact : MascotSize.hero
        // Место справа под барса: текст под картинку не заходит.
        let mascotSpace = mascotSize * MascotSize.heroTextInset
        let inset = big ? Spacing.md : Spacing.lg
        ZStack(alignment: .topTrailing) {
            VStack(alignment: .leading, spacing: 0) {
                if let chapter {
                    // Короткая метка: одна строка, с крупным шрифтом уменьшается, а не обрезается.
                    Text(env.strings("chapter_n_title", chapter.number, chapter.title))
                        .font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onHero.opacity(0.85))
                        .lineLimit(1).minimumScaleFactor(0.5)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.trailing, mascotSpace)
                }
                Text(next != nil ? env.strings("home_level_n_title", levelIndex + 1, next!.title) : env.strings("home_new_levels_soon"))
                    .font(SignifyFont.headlineMedium())
                    // Узкий экран (iPhone SE): длинное слово уменьшается, а не рвётся посередине.
                    .lineLimit(2).minimumScaleFactor(0.6)
                    .padding(.top, 6)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.trailing, mascotSpace)
                if let chapter {
                    SignifyProgressBar(progress: chapter.progress, height: 10, color: SignifyColor.onHero, track: SignifyColor.onHero.opacity(0.2))
                        .padding(.top, Spacing.md).padding(.trailing, mascotSpace)
                    Text(env.strings.plural("levels_done_of", count: chapter.lessons.count, chapter.doneCount, chapter.lessons.count))
                        .font(SignifyFont.bodySmall()).padding(.top, 4)
                }
                if let next {
                    NavigationLink(value: Route.level(next.id)) { Text(env.strings("action_continue")) }
                        .buttonStyle(ChunkyStyle(face: SignifyColor.heroButton, content: SignifyColor.onHero, edge: SignifyColor.primaryEdge))
                        .padding(.top, inset)
                } else if let chapter {
                    NavigationLink(value: Route.chapter(chapter.id)) { Text(env.strings("home_open_chapter")) }
                        .buttonStyle(ChunkyStyle(face: SignifyColor.heroButton, content: SignifyColor.onHero, edge: SignifyColor.primaryEdge))
                        .padding(.top, inset)
                }
            }
            .foregroundStyle(SignifyColor.onHero)
            .padding(inset)
            .background(shape.fill(SignifyColor.hero))
            .cardEdge(shape, edge: SignifyColor.primaryEdge, depth: 6)
            Mascot(next != nil ? .reading : .sleeping, size: mascotSize)
                .offset(x: 8, y: -6)
                .accessibilityHidden(true)
        }
    }
}

private struct StatsRow: View {
    let data: LearningOverview
    let wallet: Wallet
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.md) {
            SignifyCard(alignment: .center) {
                Text(env.strings("home_daily_goal")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                ProgressRing(progress: data.dailyProgress, size: 72, color: SignifyColor.success) {
                    Text("\(data.summary.todayMinutes)").font(SignifyFont.titleLarge()).lineLimit(1).minimumScaleFactor(0.5)
                        .padding(.horizontal, Spacing.sm)
                }
                .padding(.vertical, Spacing.sm)
                Text(data.dailyGoalReached ? env.strings("home_goal_done") : env.strings("home_of_minutes", data.profile.dailyGoal.minutes))
                    .font(SignifyFont.bodyMedium()).multilineTextAlignment(.center)
            }
            .frame(maxHeight: .infinity)
            // Серия и заморозки: карточка ведёт в магазин.
            NavigationLink(value: Route.shop) {
                VStack(spacing: 0) {
                    Text(env.strings("streak")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                    HStack(spacing: 2) {
                        Image(systemName: "flame.fill").foregroundStyle(SignifyColor.reward)
                        Text("\(data.summary.streakDays)").font(SignifyFont.titleLarge()).foregroundStyle(SignifyColor.onSurface)
                            .lineLimit(1).minimumScaleFactor(0.5)
                    }
                    .padding(.horizontal, Spacing.sm)
                    .frame(width: 72, height: 72)
                    .background(Circle().fill(SignifyColor.reward.opacity(0.15)))
                    .padding(.vertical, Spacing.sm)
                    FreezePill(freezes: wallet.freezes)
                }
                .padding(Spacing.md + 4)
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(ChunkyStyle(face: SignifyColor.surfaceContainer, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge, depth: 4,
                                     radius: Radius.lg, minHeight: 0, hPadding: 0, vPadding: 0))
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

/// Сказать, что заморозка спасла серию. Показывается один раз.
private struct FreezeUsedDialog: View {
    let days: [LocalDate]
    let left: Int
    let onOk: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let dates = days.map { formatDay($0, env.locale) }
        let first = days.count == 1 ? env.strings("freeze_used_one", dates[0]) : env.strings("freeze_used_many", dates.joined(separator: ", "))
        let rest = left == 0 ? env.strings("freeze_none_left") : env.strings("freeze_left", left)
        SignifyDialogContent(title: env.strings("freeze_saved_title"), text: "\(first) \(rest)", dismiss: env.strings("action_great"),
                             onDismiss: onOk, pose: .cheer)
    }
}

/// «3 декабря» на языке интерфейса.
func formatDay(_ d: LocalDate, _ locale: AppLocale) -> String {
    let c = d.components
    var dc = DateComponents(); dc.year = c.year; dc.month = c.month; dc.day = c.day
    let date = Calendar(identifier: .gregorian).date(from: dc) ?? Date()
    let f = DateFormatter()
    f.locale = Locale(identifier: locale.tag)
    f.setLocalizedDateFormatFromTemplate("dMMMM")
    return f.string(from: date)
}

/// Название жестового языка на языке интерфейса.
func signLanguageTitle(_ id: String, _ env: AppEnvironment) -> String {
    switch id {
    case SignLanguages.rslId: env.strings("sl_rsl")
    case SignLanguages.aslId: env.strings("sl_asl")
    case SignLanguages.bslId: env.strings("sl_bsl")
    default: id.uppercased()
    }
}
