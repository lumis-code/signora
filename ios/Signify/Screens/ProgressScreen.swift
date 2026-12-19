import SignifyCore
import SignifyData
import SwiftUI

// Порт ui/progress/ProgressScreen.kt. Имени пользователя нет (регистрации нет), поэтому «Гость», как на Android без входа.

struct ProgressScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        Group {
            if let data = env.overview() {
                content(data)
            } else {
                ErrorStateView(retry: { env.changed() })
            }
        }
        .tabRoot()
    }

    private func content(_ data: LearningOverview) -> some View {
        let s = data.summary
        let chapters = data.modules.filter { !$0.stub }
        let done = chapters.reduce(0) { $0 + $1.doneCount }
        let slots = chapters.flatMap(\.lessons).flatMap { l in l.letters.map { StickerSlot(char: $0.char, collected: l.status == .done) } }
        let soon = data.modules.filter(\.stub).count
        return ScrollView {
            VStack(alignment: .leading, spacing: Spacing.md) {
                Text(env.strings("tab_progress")).font(SignifyFont.headlineMedium()).accessibilityAddTraits(.isHeader)
                ProfileCard(name: env.strings("guest"), streakDays: s.streakDays, wallet: env.wallet(), shopLink: true)
                AchievementsEntry(state: env.achievementsState(), latest: env.achievementsDigest().latest)
                // Альбом стикеров: буквы пройденных уровней.
                if !slots.isEmpty { StickerAlbum(slots: slots) }
                if s.totalXp == 0 {
                    HStack(spacing: Spacing.sm) {
                        Mascot(.sleepy, size: 96)
                        Text(env.strings("progress_empty")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    }
                }
                HStack(alignment: .top, spacing: Spacing.sm) {
                    Stat(systemImage: "trophy.fill", tint: SignifyColor.success, label: env.strings("progress_levels"), value: done, suffix: "")
                    Stat(systemImage: "clock.fill", tint: SignifyColor.primary, label: env.strings("progress_today"), value: s.todayMinutes,
                         suffix: env.strings("minutes_suffix"))
                }
                SignifyCard {
                    Text(env.strings("progress_daily_goal")).font(SignifyFont.titleMedium())
                    SignifyProgressBar(progress: data.dailyProgress, color: SignifyColor.success).padding(.vertical, Spacing.sm)
                    Text(env.strings("progress_minutes_of", s.todayMinutes, data.profile.dailyGoal.minutes))
                        .font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant)
                }
                if !s.weakSignIds.isEmpty {
                    SignifyCard {
                        Text(env.strings("progress_weak_signs", s.weakSignIds.count)).font(SignifyFont.titleMedium()).paragraph()
                        Text(env.strings("progress_weak_soon")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    }
                }
                Text(env.strings("progress_chapters")).font(SignifyFont.titleLarge()).padding(.top, Spacing.sm)
                ForEach(chapters, id: \.id) { m in
                    SignifyCard {
                        HStack(alignment: .firstTextBaseline) {
                            Text("\(m.number). \(m.title)").font(SignifyFont.titleMedium()).paragraph()
                            Spacer(minLength: Spacing.sm)
                            Text("\(m.doneCount)/\(m.lessons.count)").font(SignifyFont.titleMedium()).fixedSize()
                        }
                        SignifyProgressBar(progress: m.progress).padding(.top, Spacing.sm)
                    }
                }
                if soon > 0 {
                    Text(env.strings.plural("progress_more_chapters", count: soon, soon))
                        .font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
                }
            }
            .padding(Spacing.md)
            .contentWidth()
        }
    }
}

private struct Stat: View {
    let systemImage: String
    let tint: Color
    let label: String
    let value: Int
    let suffix: String

    var body: some View {
        SignifyCard {
            HStack(spacing: Spacing.sm) {
                Image(systemName: systemImage).font(.system(size: 18, weight: .bold)).foregroundStyle(tint)
                    .frame(width: 40, height: 40).background(Circle().fill(tint.opacity(0.15)))
                VStack(alignment: .leading, spacing: 0) {
                    AnimatedNumber(value: value, suffix: suffix)
                    Text(label).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(label): \(value)\(suffix)")
    }
}

/// Вход в «Достижения»: счёт и последние полученные медали.
private struct AchievementsEntry: View {
    let state: AchievementsState
    /// Последние полученные медали (AchievementsDigest).
    let latest: [AchievementView]
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        NavigationLink(value: Route.achievements) {
            HStack(spacing: Spacing.xs) {
                // С крупным шрифтом медали под текстом: слово «Достижения» не рвётся посередине.
                if typeSize.isAccessibilitySize {
                    VStack(alignment: .leading, spacing: Spacing.sm) {
                        texts
                        badges(latest)
                    }
                    Spacer(minLength: 0)
                } else {
                    texts
                    Spacer(minLength: 0)
                    badges(latest)
                }
                Image(systemName: "chevron.right").font(.system(size: 15, weight: .bold)).foregroundStyle(SignifyColor.primary)
            }
            .padding(Spacing.md + 4)
        }
        .buttonStyle(ChunkyStyle(face: SignifyColor.surfaceContainer, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge,
                                 depth: 4, radius: Radius.lg, minHeight: 0, hPadding: 0, vPadding: 0, textAlignment: .leading))
    }

    private var texts: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(env.strings("ach_title")).font(SignifyFont.titleMedium()).paragraph()
            Text(env.strings("ach_unlocked_of", state.unlockedCount, state.items.count))
                .font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
        }
    }

    private func badges(_ latest: [AchievementView]) -> some View {
        HStack(spacing: Spacing.xs) {
            ForEach(latest, id: \.def.id) { AchievementBadge(def: $0.def, unlocked: true, progress: 1, size: 40) }
        }
    }
}
