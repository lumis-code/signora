import SignifyCore
import SwiftUI

// Порт ui/onboarding/OnboardingScreen.kt и FirstLaunch.kt: приветствие → язык интерфейса → жестовый язык →
// цель* → уровень* → минуты в день → напоминание* → тест уровня* (не новичкам) → личный план (* можно пропустить).
// Логика шагов — OnboardingFlow в SignifyCore. Аккаунтов на iOS нет (решение Ассема), поэтому кнопок
// «У меня уже есть аккаунт» и «Сохранить прогресс в аккаунте» здесь нет: ученик продолжает гостем.

struct OnboardingScreen: View {
    @EnvironmentObject private var env: AppEnvironment
    @ObservedObject var model: OnboardingModel
    @Environment(\.signifyReduceMotion) private var reduceMotion

    var body: some View {
        let flow = model.flow
        GeometryReader { geo in
            VStack(spacing: 0) {
                if flow.step != .welcome {
                    OnboardingTopBar(progress: flow.progress, onBack: model.back, onSkip: flow.step.optional ? model.skip : nil)
                }
                ZStack {
                    stepView(flow.step)
                        .id(flow.step)
                        .transition(MotionTransition.step(forward: model.forward, distance: geo.size.width, reduceMotion: reduceMotion))
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
            }
            .contentWidth()
        }
        .background(SignifyColor.background.ignoresSafeArea())
    }

    @ViewBuilder private func stepView(_ step: OnboardingStep) -> some View {
        let flow = model.flow
        switch step {
        case .welcome:
            WelcomeStep(model: model)
        case .appLanguage:
            AppLanguageStep(onContinue: model.next)
        case .signLanguage:
            SignLanguageStep(selectedId: flow.profile.languageCode, onSelect: flow.selectSignLanguage, onContinue: model.next)
        case .goal:
            OnboardingStepScaffold(title: env.strings("onb_goal_title"), subtitle: env.strings("onb_goal_sub"),
                                   canContinue: flow.profile.goal != nil, onContinue: model.next) {
                ForEach(LearningGoal.allCases, id: \.self) { goal in
                    OptionCard(title: env.strings(goalKey(goal)), subtitle: env.strings(goalKey(goal) + "_sub"), systemImage: goalIcon(goal),
                               state: flow.profile.goal == goal ? .selected : .idle) { flow.selectGoal(goal) }
                }
            }
        case .level:
            let short = env.strings("sl_\((SignLanguages.byId(flow.profile.languageCode) ?? SignLanguages.defaultLanguage).id)_short")
            OnboardingStepScaffold(title: env.strings("onb_level_title", short), subtitle: env.strings("onb_level_sub"),
                                   canContinue: flow.profile.selfLevel != nil, onContinue: model.next) {
                ForEach(SelfLevel.allCases, id: \.self) { level in
                    OptionCard(title: env.strings(levelKey(level)), state: flow.profile.selfLevel == level ? .selected : .idle) {
                        flow.selectLevel(level)
                    }
                }
            }
        case .daily:
            OnboardingStepScaffold(title: env.strings("onb_daily_title"), subtitle: env.strings("onb_daily_sub"),
                                   canContinue: true, onContinue: model.next) {
                ForEach(DailyGoal.allCases, id: \.self) { goal in
                    OptionCard(title: env.strings(dailyKey(goal)), subtitle: env.strings(dailyKey(goal) + "_sub"), systemImage: "clock",
                               state: flow.profile.dailyGoal == goal ? .selected : .idle) { flow.selectDaily(goal) }
                }
            }
        case .reminder:
            // Как Android: выбрали время — спрашиваем разрешение на уведомления. Напоминание ставится в конце онбординга.
            OnboardingStepScaffold(title: env.strings("onb_reminder_title"), subtitle: env.strings("onb_reminder_sub"),
                                   canContinue: true, onContinue: model.next) {
                ForEach(OnboardingFlow.reminderTimes, id: \.self) { time in
                    OptionCard(title: time.label, systemImage: "clock", state: flow.profile.reminder == time ? .selected : .idle) {
                        flow.selectReminder(time)
                        env.askReminderPermission()
                    }
                }
                OptionCard(title: env.strings("onb_no_reminder"), systemImage: "bell.slash.fill",
                           state: flow.profile.reminder == nil ? .selected : .idle) { flow.selectReminder(nil) }
                if flow.profile.reminder != nil, env.reminderPermission == .denied {
                    ReminderBlockedNote()
                }
            }
        case .placement:
            PlacementStep(model: model)
        case .plan:
            PlanStep(flow: flow, onStart: env.finishOnboarding)
        }
    }

    private func goalKey(_ goal: LearningGoal) -> String { "goal_\(goal.rawValue.lowercased())" }

    private func goalIcon(_ goal: LearningGoal) -> String {
        switch goal {
        case .communication: "person.3.fill"
        case .education: "graduationcap.fill"
        case .work: "briefcase.fill"
        case .personal: "heart.fill"
        }
    }

    private func levelKey(_ level: SelfLevel) -> String {
        switch level {
        case .new: "self_level_new"
        case .fewSigns: "self_level_few"
        case .basics: "self_level_basics"
        case .conversant: "self_level_conversant"
        }
    }

    private func dailyKey(_ goal: DailyGoal) -> String { "daily_\(goal.rawValue.lowercased())" }
}

/// Назад, полоса шагов и «Пропустить» (только у шагов со «*»).
private struct OnboardingTopBar: View {
    let progress: Double
    let onBack: () -> Void
    let onSkip: (() -> Void)?
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        HStack(spacing: Spacing.sm) {
            RoundIconButton(systemImage: "arrow.left", label: env.strings("action_back"), action: onBack)
            SignifyProgressBar(progress: progress, height: 10)
            if let onSkip {
                // Подпись в одну строку: при крупном шрифте сжимается полоса, а не слово.
                QuietButton(env.strings("action_skip"), action: onSkip).fixedSize().layoutPriority(1)
            } else {
                Color.clear.frame(width: Spacing.touchTarget, height: Spacing.touchTarget)
            }
        }
        .padding(.horizontal, Spacing.sm)
        .padding(.vertical, Spacing.xs)
    }
}

/// Общий каркас шага: заголовок, варианты с прокруткой, кнопка «Дальше» внизу.
struct OnboardingStepScaffold<Content: View>: View {
    let title: String
    var subtitle: String?
    var button: String?
    var canContinue = true
    let onContinue: () -> Void
    @ViewBuilder let content: () -> Content
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: Spacing.sm) {
                    Text(title).font(SignifyFont.headlineSmall()).paragraph().accessibilityAddTraits(.isHeader)
                    if let subtitle { Text(subtitle).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph() }
                    content().padding(.top, Spacing.sm)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.sm)
            }
            PrimaryButton(button ?? env.strings("action_next"), action: onContinue)
                .disabled(!canContinue)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.md)
        }
    }
}

/// Экран 1. Знакомство: барс, надпись Signify, коротко о приложении.
private struct WelcomeStep: View {
    @ObservedObject var model: OnboardingModel
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.signifyReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var appeared = false

    var body: some View {
        // При крупном шрифте барс меньше, чтобы текст и «Начать» поместились без обрезки.
        let mascot = typeSize.isAccessibilitySize ? MascotSize.welcomeCompact : MascotSize.welcome
        let backdrop = mascot * MascotSize.welcomeBackdrop / MascotSize.welcome
        let k: CGFloat = appeared ? 1 : 0
        VStack(spacing: 0) {
            GeometryReader { geo in
                ScrollView {
                    VStack(spacing: Spacing.lg) {
                        Spacer(minLength: 0)
                        ZStack {
                            // Мягкие круги за барсом в цветах бренда.
                            Circle().fill(SignifyColor.illustrationBackdrop).frame(width: backdrop * 0.92, height: backdrop * 0.92)
                            Circle().fill(SignifyColor.primaryContainer).frame(width: backdrop * 0.18, height: backdrop * 0.18)
                                .offset(x: -backdrop * 0.38, y: -backdrop * 0.28)
                            Circle().fill(SignifyColor.primaryContainer).frame(width: backdrop * 0.1, height: backdrop * 0.1)
                                .offset(x: backdrop * 0.4, y: backdrop * 0.28)
                            Mascot(.hello, size: mascot)
                        }
                        .frame(width: backdrop, height: backdrop)
                        .opacity(k)
                        .scaleEffect(reduceMotion ? 1 : 0.92 + 0.08 * k)
                        VStack(spacing: Spacing.sm) {
                            BrandWordmark(height: 48)
                            Text(env.strings("fl_welcome_title")).font(SignifyFont.headlineMedium())
                                .multilineTextAlignment(.center).paragraph().accessibilityAddTraits(.isHeader)
                                .padding(.top, Spacing.xs)
                            Text(env.strings("onb_welcome_text")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant)
                                .multilineTextAlignment(.center).paragraph()
                        }
                        .opacity(k)
                        .offset(y: reduceMotion ? 0 : (1 - k) * Spacing.lg)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, Spacing.lg)
                    .frame(maxWidth: .infinity, minHeight: geo.size.height)
                }
            }
            PrimaryButton(env.strings("fl_get_started"), action: model.next)
                .padding(.horizontal, Spacing.lg)
                .padding(.vertical, Spacing.md)
        }
        .onAppear {
            // Появление один раз: при смене языка экран пересоздаётся, но анимация не повторяется.
            guard !model.welcomeAppeared else { appeared = true; return }
            model.welcomeAppeared = true
            withAnimation(MotionPreset.intro.animation(reduceMotion: reduceMotion)) { appeared = true }
        }
    }
}

/// Экран 2. Язык интерфейса: язык телефона уже выбран, можно сменить.
private struct AppLanguageStep: View {
    let onContinue: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let phone = Locale.preferredLanguages.lazy.compactMap { AppLocale.byTag($0) }.first
        OnboardingStepScaffold(title: env.strings("fl_app_language_title"), subtitle: env.strings("fl_app_language_sub"), onContinue: onContinue) {
            ForEach(AppLocale.supported, id: \.self) { locale in
                OptionCard(title: locale.nativeName, subtitle: locale == phone ? env.strings("fl_phone_language") : nil, systemImage: "globe",
                           state: locale == env.locale ? .selected : .idle) { env.locale = locale }
            }
        }
    }
}

/// Экран 3. Изучаемый жестовый язык: это отдельные языки, а не переводы одного. «Скоро» выбрать нельзя.
private struct SignLanguageStep: View {
    let selectedId: String
    let onSelect: (SignLanguage) -> Void
    let onContinue: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        OnboardingStepScaffold(title: env.strings("fl_sign_language_title"), canContinue: SignLanguages.byId(selectedId)?.available == true,
                               onContinue: onContinue) {
            HStack(alignment: .top, spacing: Spacing.sm) {
                Image(systemName: "info.circle.fill").font(.system(size: 20, weight: .semibold))
                Text(env.strings("fl_sign_language_note")).font(SignifyFont.bodyMedium()).paragraph()
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .foregroundStyle(SignifyColor.onSecondaryContainer)
            .padding(Spacing.md)
            .background(RoundedRectangle(cornerRadius: Radius.md, style: .continuous).fill(SignifyColor.secondaryContainer))
            .accessibilityElement(children: .combine)
            ForEach(SignLanguages.all, id: \.id) { language in
                let available = language.available
                let status = available ? env.strings("sl_available") : env.strings("soon")
                OptionCard(title: signLanguageTitle(language.id, env),
                           subtitle: "\(env.strings("sl_\(language.id)_region")) · \(status)",
                           systemImage: available ? "hand.raised.fill" : "lock.fill",
                           state: !available ? .disabled : (language.id == selectedId ? .selected : .idle)) { onSelect(language) }
            }
        }
    }
}
