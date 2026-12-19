import SignifyCore
import SignifyData
import SwiftUI

extension MascotPose {
    /// Барс на итоге урока, как ResultScreen на Android: ни одной ошибки в проверенных ответах — «в восторге»
    /// (решение 2026-12-03), иначе радуется. Без проверенных ответов (только тренировка) хвалить «без ошибок» не за что.
    static func forResult(graded: Int, mistakes: Int) -> MascotPose {
        graded > 0 && mistakes == 0 ? .mindBlown : .cheer
    }
}

/// Итог урока (ResultScreen на Android): барс, «+XP», точность, время, стикеры, статистика, достижения, ошибки.
struct ResultView: View {
    let state: LessonFlow.Finished
    let onReview: () -> Void
    let onClose: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let r = state.result
        let level = state.isReview ? nil : state.lesson.level
        let vocab = state.isReview ? nil : state.lesson.vocabulary
        let minutes = max((r.finishedAtMs - r.startedAtMs) / 60_000, 1)
        ZStack {
            ScrollView {
                VStack(spacing: Spacing.md) {
                    Mascot(.forResult(graded: r.graded, mistakes: r.mistakes.count), size: 200).padding(.top, Spacing.md)
                    Text(state.isReview ? env.strings("result_review_done")
                         : level.map { env.strings("result_level_n_done", $0.number) }
                         ?? vocab.map { env.strings("result_level_n_done", $0.number) }
                         ?? env.strings("result_level_done"))
                        .font(SignifyFont.headlineMedium()).multilineTextAlignment(.center).paragraph()
                    Text(level?.letters.map(\.char).joined(separator: " · ") ?? state.lesson.title)
                        .font(level != nil ? SignifyFont.headlineSmall() : SignifyFont.titleMedium())
                        .foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
                    if let award = state.award {
                        // «+20 XP» выпрыгивает с отскоком (повторы дают меньше).
                        Text(env.strings("result_xp_value", award.xp)).font(SignifyFont.displaySmall()).lineLimit(1).minimumScaleFactor(0.6).popIn()
                    }
                    HStack(alignment: .top, spacing: Spacing.sm) {
                        if r.graded > 0 { ResultStat(label: env.strings("result_accuracy"), value: env.strings("percent", Int(r.accuracy * 100))) }
                        ResultStat(label: env.strings("result_time"), value: env.strings("minutes_short", Int(minutes)))
                    }
                    if state.award?.kind == .replay {
                        Text(env.strings("result_replay_none")).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
                            .multilineTextAlignment(.center).paragraph()
                    } else if state.award?.kind == .first && state.xpMultiplier > 1 {
                        StatusBadge(text: env.strings("result_xp_bonus", state.xpMultiplier), color: SignifyColor.warning)
                    }
                    // Буквы уровня, пройденного впервые, «шлёпаются» стикерами в альбом.
                    if let level, state.award?.kind == .first, !level.letters.isEmpty {
                        Text(env.strings("stickers_new")).font(SignifyFont.titleMedium())
                        HStack(spacing: Spacing.md) {
                            ForEach(Array(level.letters.enumerated()), id: \.offset) { i, l in
                                Sticker(char: l.char, index: (level.number - 1) * 3 + i, size: 64).slapIn(delay: 0.25 * Double(i))
                            }
                        }
                    }
                    LessonStatsCard(result: r, xpText: state.award.map { env.strings("result_xp_value", $0.xp) } ?? "…",
                                    newGestures: vocab.flatMap { $0.words.isEmpty ? nil : $0.words.filter(\.isNew).count },
                                    gestureCheckNote: vocab != nil && r.graded == 0)
                    ForEach(state.newAchievements, id: \.id) { AchievementInlineCard(def: $0) }
                    if !r.newSignIds.isEmpty {
                        Text(env.strings("result_new_signs", r.newSignIds.count)).font(SignifyFont.titleMedium()).multilineTextAlignment(.center).paragraph()
                    }
                    if !r.mistakes.isEmpty {
                        SignifyCard {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(env.strings("result_mistakes", r.mistakes.count)).font(SignifyFont.titleMedium()).paragraph()
                                    Text(env.strings("result_review_hint")).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                Mascot(.finger, size: 72, animated: false)
                            }
                        }
                    }
                    PrimaryButton(env.strings("action_continue"), action: onClose).padding(.top, Spacing.md)
                    if !r.mistakes.isEmpty { SecondaryButton(env.strings("result_review"), action: onReview) }
                }
                .padding(Spacing.lg)
            }
            Confetti()
        }
    }
}

private struct ResultStat: View {
    let label: String, value: String
    var body: some View {
        SignifyCard {
            Text(label).font(SignifyFont.labelMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
            Text(value).font(SignifyFont.titleLarge()).lineLimit(1).minimumScaleFactor(0.6)
        }
    }
}

/// Итоги урока: с первого раза, исправленные ошибки, тренировка и строки по буквам/словам.
private struct LessonStatsCard: View {
    let result: LessonResult
    let xpText: String
    var newGestures: Int? = nil
    var gestureCheckNote = false
    @EnvironmentObject private var env: AppEnvironment
    /// Плитка буквы растёт вместе со шрифтом.
    @ScaledMetric(relativeTo: .headline) private var letterBox: CGFloat = 36

    var body: some View {
        SignifyCard {
            Text(env.strings("stats_title")).font(SignifyFont.titleMedium()).padding(.bottom, Spacing.sm)
            if result.graded > 0 {
                StatRow(label: env.strings("stats_first_try"), value: env.strings("n_of_m", result.correctFirstTry, result.graded))
                StatRow(label: env.strings("stats_corrected"), value: "\(result.mistakesCorrected)")
            }
            if let newGestures { StatRow(label: env.strings("stats_new_gestures"), value: "\(newGestures)") }
            if !result.unresolved.isEmpty { StatRow(label: env.strings("stats_unresolved"), value: "\(result.unresolved.count)") }
            if !result.letters.isEmpty {
                StatRow(label: env.strings("stats_practised"),
                        value: env.strings("n_of_m", result.letters.filter(\.practised).count, result.letters.filter(\.available).count))
            }
            if !result.words.isEmpty { StatRow(label: env.strings("stats_words_practised"), value: "\(result.words.count)") }
            StatRow(label: env.strings("result_xp"), value: xpText)
            if gestureCheckNote {
                Text(env.strings("stats_gesture_check_note")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    .padding(.top, Spacing.xs)
            }
            if !result.words.isEmpty {
                Divider().padding(.vertical, Spacing.sm)
                ForEach(Array(result.words.enumerated()), id: \.offset) { _, w in
                    let detail = env.strings("stats_letter_questions", w.correctFirstTry, w.questions)
                    let mark = env.strings(w.needsPractice ? "stats_word_needs_practice" : "stats_word_first_try")
                    // Слово и плашка в ряд; длинная плашка (крупный шрифт, узкий экран) уходит под слово.
                    AdaptiveStack(spacing: Spacing.sm) {
                        VStack(alignment: .leading) {
                            Text(w.word).font(SignifyFont.titleMedium())
                            Text(detail).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        StatusBadge(text: mark, color: w.needsPractice ? SignifyColor.warning : SignifyColor.success)
                    }
                    .padding(.vertical, 4)
                    .accessibilityElement(children: .ignore).accessibilityLabel("\(w.word): \(detail), \(mark)")
                }
                Text(env.strings("stats_note_ai")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    .padding(.top, Spacing.xs)
            }
            if !result.letters.isEmpty {
                Divider().padding(.vertical, Spacing.sm)
                ForEach(Array(result.letters.enumerated()), id: \.offset) { _, l in
                    let detail = letterDetail(l)
                    HStack(spacing: Spacing.sm) {
                        Text(l.char).font(SignifyFont.titleMedium()).lineLimit(1).minimumScaleFactor(0.5)
                            .foregroundStyle(l.available ? SignifyColor.onPrimaryContainer : SignifyColor.onSurfaceVariant)
                            .frame(width: letterBox, height: letterBox)
                            .background(RoundedRectangle(cornerRadius: Radius.sm).fill(l.available ? SignifyColor.primaryContainer : SignifyColor.surfaceContainerHighest))
                        Text(detail).foregroundStyle(l.available ? SignifyColor.onSurface : SignifyColor.onSurfaceVariant).paragraph()
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 4)
                    .accessibilityElement(children: .ignore).accessibilityLabel("\(l.char): \(detail)")
                }
                Text(env.strings(result.letters.contains(where: \.aiVerified) ? "stats_note_ai" : "stats_note"))
                    .font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph().padding(.top, Spacing.xs)
            }
        }
    }

    private func letterDetail(_ s: LetterStat) -> String {
        if !s.available { return env.strings("stats_letter_pending") }
        var parts: [String] = []
        if s.questions > 0 { parts.append(env.strings("stats_letter_questions", s.correctFirstTry, s.questions)) }
        parts.append(env.strings(s.aiVerified ? "stats_letter_ai_verified" : s.aiAttempted ? "stats_letter_ai_failed"
                                 : s.practised ? "stats_letter_practised" : "stats_letter_camera_skipped"))
        return parts.joined(separator: " · ")
    }
}

private struct StatRow: View {
    let label: String, value: String
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(label).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            Spacer(minLength: Spacing.sm)
            Text(value).font(SignifyFont.titleMedium()).fixedSize()
        }
        .padding(.vertical, 3)
        .accessibilityElement(children: .combine)
    }
}

/// «Новая глава открыта!» — один раз, после первого прохождения уровня «А, Б, В».
struct ChapterUnlockedView: View {
    let onLearnWord: () -> Void
    let onContinueLetters: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        ZStack {
            ScrollView {
                VStack(spacing: Spacing.md) {
                    Mascot(.mindBlown, size: 160).padding(.top, Spacing.md)
                    Text(env.strings("chapter_unlocked_title")).font(SignifyFont.headlineMedium()).multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                    Text(env.strings("chapter_unlocked_subtitle")).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
                        .multilineTextAlignment(.center).paragraph()
                    SignVideo(video: LetterMaterials.placeholder, label: env.strings("chapter_unlocked_teaser_word"),
                              noVideoHint: env.strings("chapter_unlocked_teaser_word"))
                    Text(env.strings("chapter_unlocked_teaser")).font(SignifyFont.titleMedium()).multilineTextAlignment(.center).paragraph()
                    StatusBadge(text: env.strings("result_xp_bonus", ChapterGate.firstWordsXpMultiplier), color: SignifyColor.warning)
                    PrimaryButton(env.strings("chapter_unlocked_learn"), action: onLearnWord).padding(.top, Spacing.md)
                    QuietButton(env.strings("chapter_unlocked_letters"), action: onContinueLetters)
                }
                .padding(Spacing.lg)
            }
            Confetti()
        }
    }
}
