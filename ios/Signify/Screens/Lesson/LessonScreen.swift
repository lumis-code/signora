import SignifyCore
import SignifyData
import SwiftUI

/// Состояние урока для SwiftUI: обёртка над LessonFlow (логика и запись — в SignifyData, проверены тестами).
final class LessonModel: ObservableObject {
    @Published private(set) var state: LessonFlow.State
    let flow: LessonFlow

    init(flow: LessonFlow, onRecorded: @escaping () -> Void) {
        self.flow = flow
        state = flow.state
        flow.onChange = { [weak self] in
            guard let self else { return }
            self.state = flow.state
            if case .finished = flow.state { onRecorded() }
        }
    }
}

/// Урок (порт ui/lesson/LessonScreen.kt): прогресс, этап, задание, панель ответа, итог.
struct LessonScreen: View {
    let lessonId: String
    @EnvironmentObject private var env: AppEnvironment
    @State private var model: LessonModel?
    @State private var confirmExit = false
    @State private var showUnlocked = false

    var body: some View {
        ZStack {
            SignifyColor.background.ignoresSafeArea()
            if let model {
                Observe(model) { content($0) }
            } else {
                LoadingView()
            }
        }
        .onAppear {
            if model == nil {
                let env = env
                let flow = env.lessonFlow(lessonId)
                model = LessonModel(flow: flow, onRecorded: { env.changed() })
                // Режим просмотра (скриншоты в CI): сразу к нужному заданию или к итогу.
                if let stop = env.previewLessonStop {
                    env.previewLessonStop = nil
                    stop.apply(to: flow)
                }
            }
        }
        .signifyDialog(isPresented: confirmExit, onDismiss: { confirmExit = false }) {
            SignifyDialogContent(title: env.strings("lesson_exit_title"), text: env.strings("lesson_exit_text"),
                                 dismiss: env.strings("lesson_continue"), onDismiss: { confirmExit = false },
                                 confirm: env.strings("action_sign_out"), onConfirm: { confirmExit = false; close() }, pose: .sad)
        }
        // Свайп вниз не закрывает урок случайно: выход только через ✕ и подтверждение.
        .interactiveDismissDisabled()
    }

    @ViewBuilder private func content(_ model: LessonModel) -> some View {
        switch model.state {
        case .notFound(let id):
            VStack {
                EmptyStateView(text: env.strings("lesson_soon", id))
                PrimaryButton(env.strings("action_back"), action: close).padding(Spacing.md)
            }
        case .playing(let p):
            PlayingView(state: p, flow: model.flow, onExit: { confirmExit = true }).contentWidth()
        case .finished(let f):
            if showUnlocked {
                ChapterUnlockedView(onLearnWord: { env.openLesson = LessonLaunch(id: ChapterGate.wordsFirstLevel) }, onContinueLetters: close)
                    .contentWidth()
            } else {
                ResultView(state: f, onReview: model.flow.reviewMistakes,
                           onClose: { if f.chapterUnlocked { showUnlocked = true } else { close() } })
                    .contentWidth()
                    .onAppear {
                        // Новые достижения показаны плашками на итоге — на главной не повторяем.
                        if !f.newAchievements.isEmpty { model.flow.achievementsShown(f.newAchievements.map(\.id)); env.changed() }
                    }
            }
        }
    }

    private func close() { env.openLesson = nil }
}

/// Перерисовывает содержимое, когда меняется модель (на iOS 16 нет Observation).
private struct Observe<M: ObservableObject, Content: View>: View {
    @ObservedObject var model: M
    let content: (M) -> Content
    init(_ model: M, @ViewBuilder content: @escaping (M) -> Content) { self.model = model; self.content = content }
    var body: some View { content(model) }
}

private struct PlayingView: View {
    let state: LessonFlow.Playing
    let flow: LessonFlow
    let onExit: () -> Void
    @EnvironmentObject private var env: AppEnvironment
    @State private var feedback: (Exercise, Grade)?

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: Spacing.sm) {
                RoundIconButton(systemImage: "xmark", label: env.strings("lesson_exit_cd"), action: onExit)
                SignifyProgressBar(progress: Double(state.done + (state.grade != nil && !state.retryRound ? 1 : 0)) / Double(max(state.total, 1)), height: 14)
                if state.lesson.mock { MockBadge() }
            }
            .padding(.horizontal, Spacing.sm)
            if let stage = state.stage { StageHeader(stage: stage, level: state.level).padding(.horizontal, Spacing.md) }
            if state.retryRound {
                Text(env.strings("lesson_fixing")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.warning)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, Spacing.md)
            }
            ScrollView {
                ExerciseContent(state: state, flow: flow)
                    .padding(Spacing.md)
                    .padding(.bottom, Spacing.xl)
                    .id(state.step)
                    .transition(.opacity)
            }
            .animation(.easeInOut(duration: 0.2), value: state.step)
            if let fb = feedback, state.grade != nil {
                FeedbackPanel(exercise: fb.0, grade: fb.1, onContinue: flow.next, onRetry: state.canRetry ? flow.retryPractice : nil)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.4, dampingFraction: 0.62), value: state.grade != nil)
        .onAppear { if let g = state.grade { feedback = (state.exercise, g) } }
        .onChange(of: state.grade) { g in
            if let g { feedback = (state.exercise, g) }
        }
    }
}

/// Заголовок этапа: «Этап 2 из 5 · Различаем буквы» и честная пометка о материале.
private struct StageHeader: View {
    let stage: LessonStage
    let level: LevelInfo?
    @EnvironmentObject private var env: AppEnvironment

    private var titleKey: String {
        switch stage {
        case .learn: "stage_learn"
        case .recognize: "stage_recognize"
        case .practice: "stage_practice"
        case .review: "stage_review"
        case .wordsLearn: "stage_words_learn"
        case .wordsRecognize: "stage_words_recognize"
        case .wordsMatch: "stage_words_match"
        case .wordsPractice: "stage_words_practice"
        case .wordsReview: "stage_words_review"
        }
    }

    var body: some View {
        let title = env.strings(titleKey)
        VStack(alignment: .leading, spacing: 2) {
            Text(stage.total > 0 ? env.strings("stage_n_of", stage.number, stage.total, title) : title)
                .font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.accentText)
            let missing = level?.letters.filter { !$0.available } ?? []
            if let level, !missing.isEmpty, stage == .recognize || stage == .review {
                let have = level.available.map(\.char).joined(separator: ", ")
                let soon = missing.map(\.char).joined(separator: ", ")
                Text(env.strings(stage == .recognize ? "stage_partial_recognize" : "stage_partial_review", have, soon))
                    .font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Панель после ответа: верно/неверно, правильный ответ, объяснение.
private struct FeedbackPanel: View {
    let exercise: Exercise
    let grade: Grade
    let onContinue: () -> Void
    let onRetry: (() -> Void)?
    @EnvironmentObject private var env: AppEnvironment

    private var look: (String, String, Color, Color) {
        if !exercise.graded { return (env.strings("fb_remembered"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        if grade.skipped { return (env.strings("fb_skipped"), "forward.end.fill", SignifyColor.surfaceVariant, SignifyColor.onSurfaceVariant) }
        if grade.unchecked { return (env.strings("fb_practice_counted"), "checkmark", SignifyColor.primaryContainer, SignifyColor.onPrimaryContainer) }
        if grade.correct && grade.fixedMistakes > 0 { return (env.strings("fb_dialog_done"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        if grade.correct { return (env.strings("fb_correct"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        return (env.strings("fb_wrong"), "xmark", SignifyColor.errorContainer, SignifyColor.onErrorContainer)
    }

    var body: some View {
        let l = look
        let title = l.0, icon = l.1, container = l.2, content = l.3
        let good = grade.correct || grade.skipped || !exercise.graded
        let wrong = exercise.graded && !grade.correct && !grade.skipped
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: Spacing.sm + 4) {
                // Значок ✓ / ✕ в кружке: ответ виден не только по цвету.
                Image(systemName: icon).font(.system(size: 20, weight: .black))
                    .foregroundStyle(good ? SignifyColor.onSuccess : SignifyColor.onError)
                    .frame(width: 44, height: 44).background(Circle().fill(good ? SignifyColor.success : SignifyColor.error))
                    .popIn()
                Text(title).font(SignifyFont.headlineSmall()).frame(maxWidth: .infinity, alignment: .leading)
                // Барс реагирует: «упс» при ошибке, скрестил лапы при пропуске.
                if grade.skipped { Mascot(.judging, size: 64, animated: false).popIn() }
                else if wrong { Mascot(.oops, size: 64, animated: false).popIn() }
            }
            if wrong, let answer = grade.correctAnswer { Text(env.strings("fb_right_answer", answer)).font(SignifyFont.titleMedium()) }
            if !grade.correct && !grade.skipped { ForEach(grade.hints, id: \.self) { Text($0).font(SignifyFont.titleSmall()) } }
            if wrong { Text(env.strings("fb_back_later")) }
            if grade.correct && grade.fixedMistakes > 0 { Text(env.strings("fb_dialog_fixed", grade.fixedMistakes)) }
            if grade.aiChecked && grade.correct { Text(env.strings("fb_ai_checked")) }
            if grade.unchecked { Text(env.strings("fb_unchecked")) }
            else if exercise.graded, let e = exercise.explanation { Text(e) }
            PrimaryButton(env.strings("action_continue"), face: good ? SignifyColor.success : SignifyColor.error,
                          content: good ? SignifyColor.onSuccess : SignifyColor.onError,
                          edge: good ? SignifyColor.successEdge : SignifyColor.errorEdge, action: onContinue)
                .padding(.top, Spacing.sm)
            if let onRetry { SecondaryButton(env.strings("practice_retry"), action: onRetry) }
        }
        .foregroundStyle(content)
        .padding(Spacing.md)
        .background(TopRoundedRectangle(radius: Radius.xl).fill(container).ignoresSafeArea(edges: .bottom))
        .accessibilityElement(children: .contain)
    }
}
