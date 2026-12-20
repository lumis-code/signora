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
        // flow хранит onChange: берём flow через self, иначе замыкание держит flow сильно (цикл ссылок).
        flow.onChange = { [weak self] in
            guard let self else { return }
            self.state = self.flow.state
            if case .finished = self.flow.state { onRecorded() }
        }
    }
}

/// Урок (порт ui/lesson/LessonScreen.kt): прогресс, этап, задание, панель ответа, итог.
struct LessonScreen: View {
    let lessonId: String
    @EnvironmentObject private var env: AppEnvironment
    @State private var model: LessonModel?
    /// Одна камера на весь урок: задания с камерой подряд не создают новую сессию и не перезапускают её (Н4).
    @StateObject private var camera: CameraModel
    @State private var confirmExit = false
    @State private var showUnlocked = false
    @Environment(\.signifyReduceMotion) private var reduceMotion

    /// `camera` создаётся один раз на урок; в режиме просмотра — CameraModel.preview (подсказка без камеры).
    init(lessonId: String, camera: @autoclosure @escaping () -> CameraModel = CameraModel()) {
        self.lessonId = lessonId
        _camera = StateObject(wrappedValue: camera())
    }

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
                connectCamera(flow)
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
        .onDisappear {
            env.signCheck.stop()
            camera.shutdown()
        }
        // Свайп вниз не закрывает урок случайно: выход только через ✕ и подтверждение.
        .interactiveDismissDisabled()
    }

    /// Кадры камеры всегда идут в SignCheck, но он их берёт в распознаватель только во время проверки («Я готов»).
    /// Подсказка по кадру (свет, руки, расстояние) уходит в камеру, результат — в урок.
    private func connectCamera(_ flow: LessonFlow) {
        let check = env.signCheck
        let camera = camera
        camera.onFrame = { [weak flow, weak camera] pixels, ts in
            let outcome = check.onFrame(pixels, timestampMs: ts)
            camera?.publish(check.advice)
            switch outcome {
            case .result(let result)?: DispatchQueue.main.async { flow?.cameraResult(result) }
            case .aiUnavailable?: DispatchQueue.main.async { flow?.aiUnavailable() }
            case nil: break
            }
        }
    }

    /// Урок, итог и «Новая глава» сменяют друг друга плавно: прошлый экран гаснет, новый проявляется поверх
    /// (в ZStack, поэтому раскладка не прыгает).
    private func content(_ model: LessonModel) -> some View {
        ZStack {
            switch model.state {
            case .notFound(let id):
                VStack {
                    EmptyStateView(text: env.strings("lesson_soon", id))
                    PrimaryButton(env.strings("action_back"), action: close).padding(Spacing.md)
                }
            case .playing(let p):
                PlayingView(state: p, flow: model.flow, camera: camera, onExit: { confirmExit = true }).contentWidth()
                    .transition(MotionTransition.swap(reduceMotion: reduceMotion))
            case .finished(let f):
                if showUnlocked {
                    ChapterUnlockedView(onLearnWord: { env.openLesson = LessonLaunch(id: ChapterGate.wordsFirstLevel) }, onContinueLetters: close)
                        .contentWidth()
                        .transition(MotionTransition.appear(reduceMotion: reduceMotion))
                } else {
                    ResultView(state: f, onReview: model.flow.reviewMistakes,
                               onClose: { if f.chapterUnlocked { showUnlocked = true } else { close() } })
                        .contentWidth()
                        .transition(MotionTransition.appear(reduceMotion: reduceMotion))
                        .onAppear {
                            // Новые достижения показаны плашками на итоге — на главной не повторяем.
                            if !f.newAchievements.isEmpty { model.flow.achievementsShown(f.newAchievements.map(\.id)); env.changed() }
                        }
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
    let camera: CameraModel
    let onExit: () -> Void
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.signifyReduceMotion) private var reduceMotion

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
                Text(env.strings("lesson_fixing")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.warning).paragraph()
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, Spacing.md)
            }
            // Крупный шрифт: в закреплённой панели только итог, правильный ответ и кнопки, а пояснения —
            // карточкой под заданием, и задание само прокручивается к ним.
            let compact = typeSize.isAccessibilitySize
            // Ответ берём прямо из состояния: панель появляется в том же кадре, что и оценка, и никогда не показывает
            // прошлое задание. Уезжающая панель SwiftUI дорисовывает со старым содержимым сама.
            let feedback: (Exercise, Grade)? = state.grade.map { (state.exercise, $0) }
            let details: (Exercise, Grade)? = feedback.flatMap { FeedbackDetails.hasContent($0.0, $0.1) ? $0 : nil }
            // Смена задания: старое гаснет, новое проявляется на том же месте (ZStack), а не под ним в общей
            // прокрутке, как было раньше. Анимация вшита в переход, поэтому соседи не анимируют размеры.
            ZStack {
                ScrollViewReader { proxy in
                    ScrollView {
                        VStack(spacing: Spacing.md) {
                            ExerciseContent(state: state, flow: flow, camera: camera)
                            if compact, let fb = details {
                                FeedbackDetails(exercise: fb.0, grade: fb.1, boxed: true).id(feedbackDetailsId)
                            }
                        }
                        .padding(Spacing.md)
                        .padding(.bottom, Spacing.xl)
                    }
                    .onChange(of: details != nil) { shown in if compact && shown { scrollToDetails(proxy) } }
                    .onAppear { scrollToPreviewCamera(proxy) }
                }
                .id(state.step)
                .transition(MotionTransition.swap(reduceMotion: reduceMotion))
            }
            .frame(maxHeight: .infinity)
            if let fb = feedback {
                // Панель ответа получает место первой: её текст и «Продолжить» не сжимаются под задание.
                // Выезжает снизу с пружинкой только сама панель; задание над ней не «пружинит» размером.
                FeedbackPanel(exercise: fb.0, grade: fb.1, compact: compact, onContinue: flow.next, onRetry: state.canRetry ? flow.retryPractice : nil)
                    .layoutPriority(1)
                    .transition(MotionTransition.panel(reduceMotion: reduceMotion))
            }
        }
    }

    /// Карточка пояснений появляется в том же обновлении, что и оценка, поэтому прокручиваем на следующем шаге.
    private func scrollToDetails(_ proxy: ScrollViewProxy) {
        DispatchQueue.main.async {
            withAnimation(MotionPreset.scroll.animation(reduceMotion: reduceMotion)) { proxy.scrollTo(feedbackDetailsId, anchor: .top) }
        }
    }

    /// Режим просмотра подсказки (-route camerahint:…): низ окна камеры с подсказкой — у нижнего края экрана.
    /// В обычном уроке ничего не прокручиваем.
    private func scrollToPreviewCamera(_ proxy: ScrollViewProxy) {
        guard let target = CameraHintPreview.scrollTarget(previewAdvice: env.previewCameraAdvice, exercise: state.exercise) else { return }
        DispatchQueue.main.async { proxy.scrollTo(target, anchor: .bottom) }
    }
}

private let feedbackDetailsId = "feedback-details"

extension CameraHintPreview {
    /// К чему прокрутить задание при появлении: только в режиме просмотра подсказки и только в задании с камерой.
    static func scrollTarget(previewAdvice: SignCheck.Advice?, exercise: Exercise) -> String? {
        guard previewAdvice != nil, case .practice = exercise else { return nil }
        return cameraWindowId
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
                .font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.accentText).paragraph()
            let missing = level?.letters.filter { !$0.available } ?? []
            if let level, !missing.isEmpty, stage == .recognize || stage == .review {
                let have = level.available.map(\.char).joined(separator: ", ")
                let soon = missing.map(\.char).joined(separator: ", ")
                Text(env.strings(stage == .recognize ? "stage_partial_recognize" : "stage_partial_review", have, soon))
                    .font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Вид панели ответа: заголовок, значок и цвета.
private struct FeedbackLook {
    let title: String, icon: String, container: Color, content: Color

    init(_ exercise: Exercise, _ grade: Grade, _ strings: L10n) {
        let l: (String, String, Color, Color)
        if !exercise.graded { l = (strings("fb_remembered"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        else if grade.skipped { l = (strings("fb_skipped"), "forward.end.fill", SignifyColor.surfaceVariant, SignifyColor.onSurfaceVariant) }
        else if grade.unchecked { l = (strings("fb_practice_counted"), "checkmark", SignifyColor.primaryContainer, SignifyColor.onPrimaryContainer) }
        else if grade.correct && grade.fixedMistakes > 0 { l = (strings("fb_dialog_done"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        else if grade.correct { l = (strings("fb_correct"), "checkmark", SignifyColor.successContainer, SignifyColor.onSuccessContainer) }
        else { l = (strings("fb_wrong"), "xmark", SignifyColor.errorContainer, SignifyColor.onErrorContainer) }
        title = l.0; icon = l.1; container = l.2; content = l.3
    }
}

/// Панель после ответа: верно/неверно, правильный ответ, пояснения и кнопки.
/// `compact` (крупный шрифт): без барса и без пояснений — они карточкой под заданием, правильный ответ и кнопки видны всегда.
private struct FeedbackPanel: View {
    let exercise: Exercise
    let grade: Grade
    var compact = false
    let onContinue: () -> Void
    let onRetry: (() -> Void)?
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let look = FeedbackLook(exercise, grade, env.strings)
        let good = grade.correct || grade.skipped || !exercise.graded
        VStack(alignment: .leading, spacing: 4) {
            if compact {
                header(look, good: good)
            } else {
                // Текст панели прокручивается, если не помещается; кнопки всегда видны.
                ViewThatFits(in: .vertical) {
                    full(look, good: good)
                    ScrollView { full(look, good: good) }
                }
            }
            PrimaryButton(env.strings("action_continue"), face: good ? SignifyColor.success : SignifyColor.error,
                          content: good ? SignifyColor.onSuccess : SignifyColor.onError,
                          edge: good ? SignifyColor.successEdge : SignifyColor.errorEdge, action: onContinue)
                .padding(.top, Spacing.sm)
            if let onRetry { SecondaryButton(env.strings("practice_retry"), action: onRetry) }
        }
        .foregroundStyle(look.content)
        .padding(Spacing.md)
        .background(TopRoundedRectangle(radius: Radius.xl).fill(look.container).ignoresSafeArea(edges: .bottom))
        .accessibilityElement(children: .contain)
    }

    private var wrong: Bool { exercise.graded && !grade.correct && !grade.skipped }

    /// Итог и правильный ответ — самое важное, поэтому они не прокручиваются в компактном виде.
    private func header(_ look: FeedbackLook, good: Bool) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: Spacing.sm + 4) {
                // Значок ✓ / ✕ в кружке: ответ виден не только по цвету.
                Image(systemName: look.icon).font(.system(size: 20, weight: .black))
                    .foregroundStyle(good ? SignifyColor.onSuccess : SignifyColor.onError)
                    .frame(width: Spacing.touchTarget, height: Spacing.touchTarget)
                    .background(Circle().fill(good ? SignifyColor.success : SignifyColor.error))
                    .popIn()
                Text(look.title).font(SignifyFont.headlineSmall()).paragraph().frame(maxWidth: .infinity, alignment: .leading)
                // Барс реагирует: «упс» при ошибке, скрестил лапы при пропуске. С крупным шрифтом его нет — место тексту.
                if !compact {
                    if grade.skipped { Mascot(.judging, size: 64, animated: false).popIn() }
                    else if wrong { Mascot(.oops, size: 64, animated: false).popIn() }
                }
            }
            if wrong, let answer = grade.correctAnswer { Text(env.strings("fb_right_answer", answer)).font(SignifyFont.titleMedium()).paragraph() }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func full(_ look: FeedbackLook, good: Bool) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            header(look, good: good)
            FeedbackDetails(exercise: exercise, grade: grade)
        }
    }
}

/// Пояснения к ответу: подсказки, «вопрос вернётся», объяснение. Абзацы переносятся целиком, без многоточия.
/// `boxed` — отдельной карточкой цвета панели (под заданием при крупном шрифте).
private struct FeedbackDetails: View {
    let exercise: Exercise
    let grade: Grade
    var boxed = false
    @EnvironmentObject private var env: AppEnvironment

    /// Есть ли что показать (иначе карточку под заданием не рисуем).
    static func hasContent(_ exercise: Exercise, _ grade: Grade) -> Bool {
        let wrong = exercise.graded && !grade.correct && !grade.skipped
        return (!grade.correct && !grade.skipped && !grade.hints.isEmpty) || wrong || (grade.correct && grade.fixedMistakes > 0)
            || (grade.aiChecked && grade.correct) || grade.unchecked || (exercise.graded && exercise.explanation != nil)
    }

    var body: some View {
        let wrong = exercise.graded && !grade.correct && !grade.skipped
        let look = FeedbackLook(exercise, grade, env.strings)
        let text = VStack(alignment: .leading, spacing: 4) {
            if !grade.correct && !grade.skipped { ForEach(grade.hints, id: \.self) { Text($0).font(SignifyFont.titleSmall()).paragraph() } }
            if wrong { Text(env.strings("fb_back_later")).paragraph() }
            if grade.correct && grade.fixedMistakes > 0 { Text(env.strings("fb_dialog_fixed", grade.fixedMistakes)).paragraph() }
            if grade.aiChecked && grade.correct { Text(env.strings("fb_ai_checked")).paragraph() }
            if grade.unchecked { Text(env.strings("fb_unchecked")).paragraph() }
            else if exercise.graded, let e = exercise.explanation { Text(e).paragraph() }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        if boxed {
            text.foregroundStyle(look.content)
                .padding(Spacing.md)
                .background(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous).fill(look.container))
        } else {
            text
        }
    }
}
