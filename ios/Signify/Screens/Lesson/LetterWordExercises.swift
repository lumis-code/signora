import SignifyCore
import SwiftUI

// Знакомство с буквами и словами, задания главы слов (порт LetterExercises.kt, WordExercises.kt, WordQuizExercises.kt).

/// Этап 1: знакомство со всеми буквами уровня. Карточки листаются вперёд и назад.
struct LetterIntroView: View {
    let e: Exercise.LetterIntro
    let onDone: () -> Void
    @State private var page = 0
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.signifyReduceMotion) private var reduceMotion

    var body: some View {
        let cards = e.cards
        let last = page == cards.count - 1
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(env.strings("intro_card_n", page + 1, cards.count)).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
            HStack(spacing: 6) {
                ForEach(0..<cards.count, id: \.self) { i in
                    Circle().fill(i <= page ? SignifyColor.primary : SignifyColor.surfaceContainerHighest)
                        .frame(width: i == page ? 10 : 8, height: i == page ? 10 : 8)
                }
            }
            .padding(.vertical, 2)
            .motion(.select, value: page)
            // Карточки сменяют друг друга на одном месте (ZStack): прошлая гаснет, новая проявляется, раскладка не прыгает.
            ZStack(alignment: .top) {
                IntroCardView(card: cards[page]).id(page).transition(MotionTransition.page(reduceMotion: reduceMotion))
            }
            // «Назад» и «Дальше» в ряд; не помещаются (крупный шрифт) — друг под другом, главная сверху.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Spacing.sm) {
                    if page > 0 { SecondaryButton(env.strings("intro_prev")) { page -= 1 } }
                    nextButton(last: last)
                }
                VStack(spacing: Spacing.sm) {
                    nextButton(last: last)
                    if page > 0 { SecondaryButton(env.strings("intro_prev")) { page -= 1 } }
                }
            }
        }
    }

    private func nextButton(last: Bool) -> some View {
        PrimaryButton(env.strings(last ? "intro_start" : "intro_next")) { if last { onDone() } else { page += 1 } }
    }
}

private struct IntroCardView: View {
    let card: IntroCard
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            BigLetter(char: card.char, available: card.available)
            if card.available {
                // Видео — только из настоящего урока; пока его нет, честно пишем «скоро появится».
                SignVideo(video: card.video ?? "placeholder", label: card.char)
                if let x = card.explanation { SignifyCard { Text(x).paragraph() } }
            } else {
                SignifyCard {
                    HStack(spacing: Spacing.sm) {
                        Image(systemName: "hourglass").foregroundStyle(SignifyColor.onSurfaceVariant)
                        Text(env.strings("intro_no_material_title")).font(SignifyFont.titleMedium())
                    }
                    Text(env.strings("intro_no_material_text")).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph().padding(.top, Spacing.xs)
                }
            }
        }
        .frame(maxWidth: .infinity)
    }
}

/// Буква без материала: не просим показать неизвестный жест — честно говорим, что материал готовится.
struct MaterialPendingView: View {
    let e: Exercise.MaterialPending
    let onNext: () -> Void
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.md) {
            Text(env.strings("pending_title", e.char)).font(SignifyFont.titleLarge()).accessibilityAddTraits(.isHeader)
            BigLetter(char: e.char, available: false)
            Text(env.strings("pending_text")).multilineTextAlignment(.center).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            PrimaryButton(env.strings("pending_next"), action: onNext)
        }
        .frame(maxWidth: .infinity)
    }
}

/// «Новый жест»: слово крупно, под ним видео жеста. Видео ещё нет — заглушка с подписью «Обучающее видео скоро появится».
struct WordIntroView: View {
    let e: Exercise.WordIntro
    let onDone: () -> Void
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.md) {
            Text(e.card.word).font(SignifyFont.displayMedium()).multilineTextAlignment(.center).paragraph().accessibilityAddTraits(.isHeader)
            GestureVideoArea(video: e.card.video, label: e.card.word)
            if let x = e.card.gestureExplanation { Text(x).font(SignifyFont.bodyLarge()).multilineTextAlignment(.center).paragraph() }
            PrimaryButton(env.strings("intro_next_word"), action: onDone)
        }
    }
}

/// «Соедини пары»: строки «видео — слово». Верная пара зеленеет, неверная на миг краснеет и считается ошибкой.
struct MatchPairsView: View {
    let e: Exercise.MatchPairs; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var matched: [String] = []
    @State private var wrong: [String] = []
    @State private var video: String?
    @State private var word: String?
    @State private var flash: (String, String)?
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(env.strings("ex_match_title")).font(SignifyFont.titleLarge()).accessibilityAddTraits(.isHeader)
            Text(env.strings("ex_match_hint")).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph().padding(.bottom, Spacing.xs)
            ForEach(Array(e.pairs.enumerated()), id: \.offset) { i, p in
                HStack(spacing: Spacing.sm) {
                    let videoDone = revealed || matched.contains(p.itemId)
                    let videoLabel = env.strings("video_cd", env.strings("ex_option_n", i + 1))
                    // Видео ещё нет: на плитке подсказка-слово, VoiceOver читает её же.
                    MatchTile(state: videoDone ? .correct : flash?.0 == p.itemId ? .wrong : video == p.itemId ? .selected : .idle,
                              description: p.video == LetterMaterials.placeholder
                                  ? videoLabel + ". " + env.strings("ex_match_video_hint", p.word) : videoLabel) {
                        guard !videoDone else { return }
                        flash = nil; video = p.itemId; tryPair()
                    } content: { tint in
                        VStack(spacing: Spacing.xs) {
                            Image(systemName: "play.fill").foregroundStyle(SignifyColor.primary)
                                .frame(width: 40, height: 40).background(Circle().fill(SignifyColor.surfaceContainer))
                            if p.video == LetterMaterials.placeholder {
                                Text(env.strings("ex_match_video_hint", p.word)).font(SignifyFont.labelLarge()).foregroundStyle(tint)
                                    .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.6)
                            }
                            if mock { MockBadge() }
                        }
                    }
                    if let w = e.words.at(i) {
                        let owner = e.pairs.first { $0.word == w }?.itemId
                        let wordDone = revealed || owner.map(matched.contains) == true
                        MatchTile(state: wordDone ? .correct : flash?.1 == w ? .wrong : word == w ? .selected : .idle, description: w) {
                            guard !wordDone else { return }
                            flash = nil; word = w; tryPair()
                        } content: { tint in
                            Text(w).font(SignifyFont.titleLarge()).foregroundStyle(tint).multilineTextAlignment(.center)
                                .lineLimit(2).minimumScaleFactor(0.6)
                        }
                    }
                }
                // Обе плитки ряда одной высоты: не ниже 104 pt, а с крупным шрифтом — по самой высокой.
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .task(id: flash.map { $0.0 + "|" + $0.1 }) {
            guard flash != nil else { return }
            // Отменили (экран ушёл или новая пара): ничего не меняем.
            do { try await Task.sleep(nanoseconds: 700_000_000) } catch { return }
            flash = nil
        }
    }

    private func tryPair() {
        guard let v = video, let w = word, let pair = e.pairs.first(where: { $0.itemId == v }) else { return }
        if pair.word == w { matched.append(v) } else {
            wrong.append(v)
            if let other = e.pairs.first(where: { $0.word == w })?.itemId { wrong.append(other) }
            flash = (v, w)
        }
        video = nil; word = nil
        if matched.count == e.pairs.count {
            var seen = Set<String>()
            onAnswer(.items(wrongItemIds: wrong.filter { seen.insert($0).inserted }))
        }
    }
}

/// Высота плитки «Соедини пары» (как на Android); с крупным шрифтом плитка растёт.
private let matchTileMinHeight: CGFloat = 104

private struct MatchTile<Content: View>: View {
    let state: OptionState
    let description: String
    let action: () -> Void
    @ViewBuilder let content: (Color) -> Content
    @EnvironmentObject private var env: AppEnvironment

    private var border: Color {
        switch state {
        case .selected: SignifyColor.onSurface
        case .correct: SignifyColor.success
        case .wrong: SignifyColor.error
        default: SignifyColor.outline
        }
    }
    private var container: Color {
        switch state {
        case .selected: SignifyColor.primaryContainer
        case .correct: SignifyColor.successContainer
        case .wrong: SignifyColor.errorContainer
        default: SignifyColor.illustrationBackdrop
        }
    }
    private var tint: Color { state == .correct ? SignifyColor.onSuccessContainer : state == .selected ? SignifyColor.onPrimaryContainer : SignifyColor.onSurface }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        Button(action: action) {
            content(tint)
                .padding(Spacing.sm)
                .frame(maxWidth: .infinity, minHeight: matchTileMinHeight, maxHeight: .infinity)
                .background(shape.fill(container))
                .overlay(shape.strokeBorder(border, lineWidth: state == .idle ? 2 : 3))
                .overlay(alignment: .topTrailing) {
                    if state == .correct {
                        Image(systemName: "checkmark.circle.fill").foregroundStyle(SignifyColor.success).padding(Spacing.xs)
                    }
                }
                .contentShape(shape)
        }
        .buttonStyle(.plain)
        .motion(.select, value: state)
        .accessibilityLabel(description)
        .accessibilityValue(state.accessibilityKey.map { env.strings($0) } ?? "")
        .accessibilityAddTraits(state == .selected ? .isSelected : [])
    }
}

/// «Верно или нет»: видео жеста и слово рядом.
struct TrueFalseView: View {
    let e: Exercise.TrueFalse; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var picked: Bool?
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(env.strings("ex_true_false_title", e.shown)).font(SignifyFont.titleLarge()).accessibilityAddTraits(.isHeader)
            SignVideo(video: e.video, label: env.strings("ex_riddle"), mock: mock, noVideoHint: env.strings("ex_hint_answer", e.answer))
                .padding(.bottom, Spacing.xs)
            ForEach([true, false], id: \.self) { value in
                OptionCard(title: env.strings(value ? "ex_yes" : "ex_no"), state: state(value)) {
                    guard !revealed else { return }
                    picked = value
                    onAnswer(.yesNo(value))
                }
            }
        }
    }
    private func state(_ value: Bool) -> OptionState {
        if !revealed { return picked == value ? .selected : .idle }
        if value == e.isMatch { return .correct }
        if value == picked { return .wrong }
        return .disabled
    }
}

/// «Быстрый раунд»: видео подряд, на каждое — слово из двух. Ответ — после последнего видео.
struct QuickRoundView: View {
    let e: Exercise.QuickRound; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var index = 0
    @State private var picked: String?
    @State private var wrong: [String] = []
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let item = e.items.at(index) ?? e.items[e.items.count - 1]
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(env.strings("ex_quick_title")).font(SignifyFont.titleLarge()).accessibilityAddTraits(.isHeader)
            Text(env.strings("n_of_m", index + 1, e.items.count)).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.accentText)
            SignVideo(video: item.video, label: env.strings("ex_riddle"), mock: mock, noVideoHint: env.strings("ex_hint_answer", item.answer))
                .padding(.bottom, Spacing.xs)
            ForEach(item.options, id: \.self) { option in
                OptionCard(title: option, state: optionState(option, picked: picked, answer: item.answer, revealed: picked != nil)) {
                    guard picked == nil, !revealed else { return }
                    picked = option
                    if option != item.answer { wrong.append(item.itemId) }
                }
            }
        }
        .task(id: "\(index)-\(picked ?? "")") {
            // После выбора — полсекунды показываем верно/неверно и идём к следующему видео.
            guard picked != nil, !revealed else { return }
            // Отменили (экран ушёл или ответ сменился): не листаем и не отвечаем повторно.
            do { try await Task.sleep(nanoseconds: 600_000_000) } catch { return }
            if index < e.items.count - 1 { index += 1; picked = nil } else { onAnswer(.items(wrongItemIds: wrong)) }
        }
    }
}
