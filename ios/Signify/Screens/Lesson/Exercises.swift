import SignifyCore
import SignifyData
import SwiftUI

// Экраны заданий (порт ui/lesson/exercise/*). Каждое задание показывает себя и отдаёт ответ в LessonFlow.
// Проверка ответа — в SignifyCore (Grader), не здесь. revealed = ответ уже проверен.

struct ExerciseContent: View {
    let state: LessonFlow.Playing
    let flow: LessonFlow
    /// Камера урока (одна на урок, Н4).
    let camera: CameraModel

    var body: some View {
        let revealed = state.grade != nil
        let mock = state.lesson.mock
        switch state.exercise {
        case .watchLearn(let e): WatchLearnView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .recognize(let e): RecognizeView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .chooseSign(let e): ChooseSignView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .recall(let e): RecallView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .letterIntro(let e): LetterIntroView(e: e) { flow.answer(.acknowledge) }
        case .wordIntro(let e): WordIntroView(e: e) { flow.answer(.acknowledge) }
        case .materialPending(let e): MaterialPendingView(e: e) { flow.answer(.acknowledge) }
        case .practice(let e): PracticeView(e: e, mock: mock, revealed: revealed, checking: state.checking, aiCheck: state.aiCheck, flow: flow, camera: camera)
        case .conversation(let e): ConversationView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .matchPairs(let e): MatchPairsView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .trueFalse(let e): TrueFalseView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        case .quickRound(let e): QuickRoundView(e: e, mock: mock, revealed: revealed, onAnswer: flow.answer)
        }
    }
}

private struct ExerciseTitle: View {
    let text: String
    var body: some View {
        Text(text).font(SignifyFont.titleLarge()).paragraph().frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
    }
}

/// Подсветка вариантов после ответа.
func optionState(_ option: String, picked: String?, answer: String, revealed: Bool) -> OptionState {
    if !revealed { return option == picked ? .selected : .idle }
    if option == answer { return .correct }
    if option == picked { return .wrong }
    return .disabled
}

/// Посмотри жест и запомни.
private struct WatchLearnView: View {
    let e: Exercise.WatchLearn; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            ExerciseTitle(text: env.strings("ex_new_sign"))
            SignVideo(video: e.video, label: e.meaning, mock: mock)
            SignifyCard {
                Text(env.strings("ex_meaning")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                Text(e.meaning).font(SignifyFont.headlineMedium())
                if let x = e.explanation { Text(x).foregroundStyle(SignifyColor.onSurfaceVariant).padding(.top, Spacing.xs) }
            }
            if !revealed { PrimaryButton(env.strings("ex_got_it")) { onAnswer(.acknowledge) } }
        }
    }
}

/// Видео жеста → выбери значение.
struct RecognizeView: View {
    let e: Exercise.Recognize; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var picked: String?
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            ExerciseTitle(text: env.strings("ex_recognize_title"))
            SignVideo(video: e.video, label: env.strings("ex_riddle"), mock: mock, noVideoHint: env.strings("ex_hint_answer", e.answer))
                .padding(.vertical, Spacing.xs)
            ForEach(e.options, id: \.self) { option in
                OptionCard(title: option, state: optionState(option, picked: picked, answer: e.answer, revealed: revealed)) {
                    picked = option
                    onAnswer(.option(option))
                }
            }
        }
    }
}

/// Значение → выбери верный жест.
private struct ChooseSignView: View {
    let e: Exercise.ChooseSign; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var picked: String?
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            ExerciseTitle(text: env.strings("ex_choose_title", e.prompt))
            if e.options.allSatisfy({ $0.video == "placeholder" }) {
                let right = (e.options.firstIndex { $0.signId == e.answerSignId } ?? 0) + 1
                Text(env.strings("ex_choose_hint", right)).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.warning).paragraph()
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            ForEach(Array(e.options.enumerated()), id: \.offset) { i, option in
                VStack(spacing: Spacing.xs) {
                    SignVideo(video: option.video, label: env.strings("ex_option_n", i + 1), mock: mock, height: 140)
                    OptionCard(title: env.strings("ex_option_n", i + 1),
                               state: optionState(option.signId, picked: picked, answer: e.answerSignId, revealed: revealed)) {
                        picked = option.signId
                        onAnswer(.sign(option.signId))
                    }
                }
            }
        }
    }
}

/// Покажи жест по памяти, потом сравни с эталоном и оцени себя.
private struct RecallView: View {
    let e: Exercise.Recall; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var shown = false
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        VStack(spacing: Spacing.sm) {
            ExerciseTitle(text: env.strings("ex_recall_title"))
            SignifyCard {
                Text(env.strings("ex_recall_show")).foregroundStyle(SignifyColor.onSurfaceVariant)
                Text(e.prompt).font(SignifyFont.headlineMedium())
            }
            if shown || revealed {
                Text(env.strings("ex_reference")).font(SignifyFont.labelLarge()).frame(maxWidth: .infinity, alignment: .leading)
                SignVideo(video: e.video, label: e.prompt, mock: mock, noVideoHint: env.strings("ex_recall_no_video"))
                if !revealed {
                    Text(env.strings("ex_recall_same")).font(SignifyFont.titleMedium())
                    PrimaryButton(env.strings("ex_recall_yes")) { onAnswer(.selfReport(true)) }
                    SecondaryButton(env.strings("ex_recall_no")) { onAnswer(.selfReport(false)) }
                }
            } else {
                Text(env.strings("ex_recall_hint")).foregroundStyle(SignifyColor.onSurfaceVariant)
                PrimaryButton(env.strings("ex_show_reference")) { shown = true }
            }
        }
    }
}

/// Повтори жест перед камерой. Пока ИИ-проверки нет — честная тренировка «Я потренировался».
private struct PracticeView: View {
    let e: Exercise.Practice; let mock: Bool; let revealed: Bool; let checking: Bool; let aiCheck: Bool
    let flow: LessonFlow
    /// Камера урока: создаёт и выключает её LessonScreen, кадры в SignCheck подключены там же.
    @ObservedObject var camera: CameraModel
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let cameraReady = camera.status == .streaming
        VStack(spacing: Spacing.sm) {
            if let target = e.target, e.word {
                Text(env.strings("practice_word_title", target)).font(SignifyFont.headlineMedium()).paragraph()
                    .frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
            } else if let target = e.target {
                ExerciseTitle(text: env.strings("practice_letter_title", target))
                BigLetter(char: target, size: 72)
            } else {
                ExerciseTitle(text: env.strings("ex_practice_title"))
            }
            if let hint = e.hint { Text(hint).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph().frame(maxWidth: .infinity, alignment: .leading) }
            if e.word { GestureVideoArea(video: e.video == "placeholder" ? nil : e.video, label: e.target ?? "", height: 120) }
            else { SignVideo(video: e.video, label: e.signId, mock: mock, height: 120) }
            // Камера на своём месте. Кадры → camera.onFrame (LessonScreen) → SignCheck → распознаватель Алихана.
            SignCameraView(camera: camera, onSkip: revealed ? nil : flow.skipCheck)
                .id(CameraHintPreview.cameraWindowId)
            if !revealed && !aiCheck && !e.selfPractice {
                // Проверки нет, а засчитать «сам» нечего: честно говорим и идём дальше без XP.
                SignifyCard {
                    Text(env.strings("practice_check_unavailable")).font(SignifyFont.titleMedium())
                    Text(env.strings("practice_check_unavailable_text")).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
                }
                PrimaryButton(env.strings("practice_check")) {}.disabled(true)
                QuietButton(env.strings("pending_next"), action: flow.skipCheck)
            } else if !revealed && !aiCheck {
                // Вместо ИИ — тренировка: не делаем вид, что жест проверен.
                SignifyCard {
                    Text(env.strings("ex_ai_off")).font(SignifyFont.titleMedium())
                    Text(env.strings("ex_ai_off_text")).foregroundStyle(SignifyColor.onSurfaceVariant)
                }
                PrimaryButton(env.strings("ex_practiced"), action: flow.practiced).disabled(!cameraReady)
                QuietButton(env.strings("ex_cant_now"), action: flow.skipCheck)
            } else if !revealed {
                if checking {
                    HStack {
                        ProgressView().tint(SignifyColor.primary)
                        Text(env.strings("ex_watching")).paragraph().frame(maxWidth: .infinity, alignment: .leading)
                        QuietButton(env.strings("action_skip"), action: flow.skipCheck)
                    }
                } else {
                    PrimaryButton(env.strings("ex_ready"), action: flow.startCheck).disabled(!cameraReady)
                    QuietButton(env.strings("ex_cant_now"), action: flow.skipCheck)
                }
            }
        }
        .onChange(of: checking) { now in now ? env.signCheck.start(e.signId) : env.signCheck.stop() }
        .onAppear { if checking { env.signCheck.start(e.signId) } }
        // Останавливаем только свою проверку: при смене задания старое окно уходит уже после того,
        // как следующее задание могло начать свою (иначе оно бы её оборвало).
        .onDisappear { if checking { env.signCheck.stop() } }
    }
}

/// Реплики собеседника и ходы ученика по очереди.
private struct ConversationView: View {
    let e: Exercise.Conversation; let mock: Bool; let revealed: Bool; let onAnswer: (Answer) -> Void
    @State private var turn = 0
    @State private var mistakes = 0
    @State private var picked: String?
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        VStack(spacing: Spacing.sm) {
            ExerciseTitle(text: e.title)
            ForEach(Array(e.turns.prefix(turn + 1).enumerated()), id: \.offset) { i, t in
                switch t {
                case .partner(let p):
                    HStack { Image(systemName: "person.fill").foregroundStyle(SignifyColor.primary); Text(p.caption).font(SignifyFont.bodyLarge()); Spacer() }
                    let nextAnswer = e.turns.dropFirst(i + 1).compactMap { (x: ConversationTurn) -> String? in if case .learnerChoice(let c) = x { return c.answer }; return nil }.first
                    SignVideo(video: p.video, label: p.caption, mock: mock, height: 180, noVideoHint: nextAnswer.map { env.strings("ex_hint_quote", $0) })
                    if i == turn && !revealed { PrimaryButton(env.strings("action_next")) { turn += 1 } }
                case .learnerChoice(let c):
                    HStack { Image(systemName: "bubble.left.fill").foregroundStyle(SignifyColor.primary); Text(c.prompt).font(SignifyFont.titleMedium()); Spacer() }
                    let active = i == turn && !revealed
                    ForEach(c.options, id: \.self) { option in
                        OptionCard(title: option, state: choiceState(option, c, active: active)) {
                            if option == c.answer {
                                picked = nil
                                if turn == e.turns.count - 1 { onAnswer(.dialog(mistakes: mistakes)) } else { turn += 1 }
                            } else {
                                mistakes += 1
                                picked = option
                            }
                        }
                    }
                    if active && picked != nil {
                        Text(env.strings("ex_wrong_try_again")).foregroundStyle(SignifyColor.error)
                        QuietButton(env.strings("ex_again")) { picked = nil }
                    }
                }
            }
            if !revealed, turn == e.turns.count - 1, case .partner? = e.turns.last {
                PrimaryButton(env.strings("ex_finish_dialog")) { onAnswer(.dialog(mistakes: mistakes)) }
            }
        }
    }

    private func choiceState(_ option: String, _ c: ConversationTurn.LearnerChoice, active: Bool) -> OptionState {
        if active && picked == nil { return .idle }
        if option == c.answer && (!active || picked == c.answer) { return .correct }
        if active && option == picked { return .wrong }
        return .disabled
    }
}
