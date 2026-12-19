import SignifyCore
import SwiftUI

// Учебная структура: Курс → Глава → Уровень → Урок (порт ui/course/CourseScreens.kt).

/// Вкладка «Курс»: карта обучения по всем главам.
struct CourseScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        Group {
            if let data = env.overview() {
                LearningPath(modules: data.modules) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(env.strings("tab_course")).font(SignifyFont.headlineMedium()).accessibilityAddTraits(.isHeader)
                        Text(signLanguageTitle(data.profile.languageCode, env)).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, Spacing.md)
                }
            } else {
                ErrorStateView(retry: { env.changed() })
            }
        }
        .tabRoot()
    }
}

/// Страница главы: та же карта, только одна глава.
struct ChapterScreen: View {
    let chapterId: String
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let chapter = env.overview()?.modules.first { $0.id == chapterId }
        Group {
            if let chapter { LearningPath(modules: [chapter]) { EmptyView() } }
            else { EmptyStateView(text: env.strings("chapter_not_found")) }
        }
        .background(SignifyColor.background.ignoresSafeArea())
        .navigationTitle(env.strings("tab_course"))
    }
}

/// Страница уровня: цель, буквы, число заданий, кнопка начала.
struct LevelScreen: View {
    let levelId: String
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let data = env.overview()
        let located = data?.locate(levelId)
        Group {
            if let loc = located {
                LevelContent(index: loc.1, level: loc.0.lessons[loc.1], lesson: env.content.lesson(id: levelId))
                    .navigationTitle(env.strings("chapter_n_title", loc.0.number, loc.0.title))
            } else {
                EmptyStateView(text: env.strings("level_not_found"))
            }
        }
        .background(SignifyColor.background.ignoresSafeArea())
    }
}

private struct LevelContent: View {
    let index: Int
    let level: LessonItem
    let lesson: Lesson?
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let comingSoon = level.status == .comingSoon
        let locked = level.status == .locked
        let done = level.status == .done
        ScrollView {
            VStack(spacing: Spacing.md) {
                Mascot(comingSoon || locked ? .sleeping : done ? .cheer : .hello, size: comingSoon || locked ? 200 : 140)
                Text(env.strings("level_n", index + 1)).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                Text(level.title).font(SignifyFont.displaySmall()).multilineTextAlignment(.center).paragraph().accessibilityAddTraits(.isHeader)
                if !level.letters.isEmpty { LettersRow(level: level) }
                if locked {
                    StatusBadge(text: env.strings("level_closed_badge"), color: SignifyColor.onSurfaceVariant)
                    Text(env.strings(index == 0 ? "level_opens_after_abv" : "level_opens_after_previous"))
                        .font(SignifyFont.bodyLarge()).multilineTextAlignment(.center).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                } else if comingSoon {
                    StatusBadge(text: env.strings("in_development"), color: SignifyColor.onSurfaceVariant)
                    Text(env.strings(level.letters.isEmpty ? "level_preparing" : "level_letters_preparing"))
                        .font(SignifyFont.bodyLarge()).multilineTextAlignment(.center).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                } else {
                    if done { StatusBadge(text: env.strings("level_done"), color: SignifyColor.success) }
                    // Бонус за первый уровень главы 2: x2 XP за первое прохождение.
                    if !done && level.id == ChapterGate.wordsFirstLevel {
                        StatusBadge(text: env.strings("result_xp_bonus", ChapterGate.firstWordsXpMultiplier), color: SignifyColor.warning)
                    }
                    SignifyCard {
                        if let goal = level.goal {
                            Text(env.strings("level_goal")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                            Text(goal).font(SignifyFont.titleMedium()).paragraph().padding(.bottom, Spacing.md)
                        }
                        HStack(alignment: .top) {
                            InfoCell(label: env.strings("level_tasks"), value: "\(lesson?.exercises.count ?? 0)")
                            if !level.letters.isEmpty {
                                InfoCell(label: env.strings("level_letters_with_material"), value: env.strings("n_of_m", level.lettersReady, level.letters.count))
                            } else {
                                InfoCell(label: env.strings("tab_progress"), value: env.strings("percent", done ? 100 : 0))
                            }
                        }
                        SignifyProgressBar(progress: done ? 1 : 0, color: SignifyColor.success).padding(.top, Spacing.md)
                    }
                    if lesson?.mock == true { StatusBadge(text: env.strings("demo"), color: SignifyColor.warning) }
                    if !level.letters.isEmpty {
                        Text(env.strings("level_one_lesson")).font(SignifyFont.bodyMedium()).multilineTextAlignment(.center).paragraph()
                    }
                    if level.partial {
                        Text(env.strings("level_partial_note")).font(SignifyFont.bodyMedium()).multilineTextAlignment(.center).paragraph()
                            .foregroundStyle(SignifyColor.onSurfaceVariant)
                    }
                    PrimaryButton(env.strings(done ? "level_again" : "level_start")) { env.openLesson = LessonLaunch(id: level.id) }
                        .disabled(lesson == nil)
                    if done {
                        Text(env.strings("level_replay_no_xp")).font(SignifyFont.bodySmall()).multilineTextAlignment(.center).paragraph()
                            .foregroundStyle(SignifyColor.onSurfaceVariant)
                    }
                }
            }
            .padding(Spacing.md)
            .contentWidth()
        }
    }
}

/// Буквы уровня: есть ли учебный материал (плашка) и тренировал ли ученик букву (подпись).
private struct LettersRow: View {
    let level: LessonItem
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.sm) {
            ForEach(Array(level.letters.enumerated()), id: \.offset) { _, l in
                let material = env.strings(l.ready ? "letter_material_ready" : "letter_material_soon")
                let practised = env.strings(l.aiVerified ? "letter_ai_verified" : "letter_practised")
                VStack(spacing: 4) {
                    Text(l.char).font(SignifyFont.headlineMedium())
                        .foregroundStyle(l.ready ? SignifyColor.onPrimaryContainer : SignifyColor.onSurfaceVariant)
                        .lineLimit(1).minimumScaleFactor(0.5)
                        .frame(width: 64, height: 64)
                        .background(RoundedRectangle(cornerRadius: Radius.md).fill(l.ready ? SignifyColor.primaryContainer : SignifyColor.surfaceContainerHighest))
                    StatusBadge(text: material, color: l.ready ? SignifyColor.success : SignifyColor.onSurfaceVariant)
                    if l.practised {
                        Text(practised).font(SignifyFont.labelSmall()).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
                    }
                }
                .frame(width: 104)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(env.strings("letter_tile_cd", l.char, material) + (l.practised ? ", \(practised)" : ""))
            }
        }
    }
}

private struct InfoCell: View {
    let label: String
    let value: String
    var body: some View {
        VStack(alignment: .leading) {
            Text(label).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            Text(value).font(SignifyFont.headlineSmall()).lineLimit(1).minimumScaleFactor(0.6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
