import SignifyCore
import SwiftUI

// Тест уровня и личный план (PlacementStep и PlanStep в OnboardingScreen.kt).

/// Тест уровня: вступление → вопросы «узнай жест» (стоп после двух ошибок подряд) → план.
struct PlacementStep: View {
    @ObservedObject var model: OnboardingModel
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let flow = model.flow
        if flow.courseMissing {
            ErrorStateView(retry: flow.startPlacement)
        } else if flow.placementUnavailable {
            PlacementLaterView(onContinue: model.skip)
        } else if let test = flow.placement, let shown = flow.placementShown {
            VStack(spacing: 0) {
                ScrollView {
                    VStack(alignment: .leading, spacing: Spacing.sm) {
                        Text(env.strings("onb_question_n", flow.placementNumber, test.items.count))
                            .font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                        RecognizeView(e: shown.exercise, mock: shown.mock, revealed: flow.placementRevealed) { answer in
                            if case .option(let option) = answer { flow.pickPlacement(option) }
                        }
                        // Новый вопрос — новый экран варианта (выбор прошлого вопроса не переносится).
                        .id(flow.placementNumber)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(Spacing.md)
                }
                PrimaryButton(env.strings("action_next"), action: model.continuePlacement)
                    .disabled(!flow.placementRevealed)
                    .padding(.horizontal, Spacing.md)
                    .padding(.vertical, Spacing.md)
            }
        } else {
            OnboardingStepScaffold(title: env.strings("onb_placement_title"), subtitle: env.strings("onb_placement_text"),
                                   button: env.strings("onb_placement_start"), onContinue: flow.startPlacement) {
                AdaptiveStack {
                    MockBadge()
                    Text(env.strings("onb_placement_demo")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                }
            }
        }
    }
}

/// В курсе пока мало уровней: тест ничего не покажет, честно говорим об этом.
private struct PlacementLaterView: View {
    let onContinue: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        VStack(spacing: 0) {
            GeometryReader { geo in
                ScrollView {
                    VStack(spacing: Spacing.md) {
                        Spacer(minLength: 0)
                        Mascot(.reading, size: MascotSize.placementLater)
                        Text(env.strings("onb_placement_later")).font(SignifyFont.headlineSmall()).multilineTextAlignment(.center).paragraph()
                        Text(env.strings("onb_placement_later_text")).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
                        Spacer(minLength: 0)
                    }
                    .padding(Spacing.md)
                    .frame(maxWidth: .infinity, minHeight: geo.size.height)
                }
            }
            PrimaryButton(env.strings("action_next"), action: onContinue).padding(Spacing.md)
        }
    }
}

/// Личный план: цель, темп, напоминание, итог теста, с чего начинаем и что в приоритете.
struct PlanStep: View {
    let flow: OnboardingFlow
    let onStart: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        if flow.courseMissing {
            ErrorStateView(retry: nil)
        } else if let plan = flow.plan, let course = flow.course {
            content(plan, course)
        } else {
            LoadingView()
        }
    }

    private func content(_ plan: LearningPlan, _ course: Course) -> some View {
        let profile = flow.profile
        let nextTitle = course.modules.flatMap(\.lessons).first { $0.id == plan.nextLessonId }?.title
        return VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: Spacing.md) {
                    HStack(alignment: .center, spacing: Spacing.sm) {
                        Text(env.strings("onb_plan_title")).font(SignifyFont.headlineMedium()).paragraph()
                            .frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
                        Mascot(.reading, size: MascotSize.plan)
                    }
                    if course.mock {
                        AdaptiveStack {
                            MockBadge()
                            Text(env.strings("onb_course_demo")).font(SignifyFont.bodySmall()).paragraph()
                        }
                    }
                    SignifyCard {
                        VStack(alignment: .leading, spacing: Spacing.sm) {
                            PlanLine(label: env.strings("level_goal"),
                                     value: profile.goal.map { env.strings("goal_\($0.rawValue.lowercased())") } ?? env.strings("onb_not_chosen"))
                            PlanLine(label: env.strings("onb_every_day"),
                                     value: "\(env.strings("daily_\(profile.dailyGoal.rawValue.lowercased())")), \(env.strings.plural("lessons", count: plan.lessonsPerDay))")
                            PlanLine(label: env.strings("onb_reminder"), value: profile.reminder?.label ?? env.strings("onb_reminder_off"))
                            if let p = profile.placement {
                                PlanLine(label: env.strings("onb_placement_result"), value: env.strings("n_of_m", p.correct, p.total))
                            }
                        }
                    }
                    SignifyCard {
                        VStack(alignment: .leading, spacing: Spacing.xs) {
                            Text(env.strings("onb_we_start")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                            Text(plan.startModule.title).font(SignifyFont.titleLarge()).paragraph()
                            if let nextTitle { Text(env.strings("onb_first_lesson", nextTitle)).paragraph() }
                        }
                    }
                    SignifyCard {
                        VStack(alignment: .leading, spacing: Spacing.xs) {
                            Text(env.strings("onb_priority")).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                            ForEach(plan.focusModules.prefix(3), id: \.id) { m in
                                Text(m.stub ? env.strings("title_soon", m.title) : m.title).font(SignifyFont.bodyLarge()).paragraph()
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.sm)
            }
            PrimaryButton(env.strings("onb_start_learning"), action: onStart)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.md)
        }
    }
}

/// Строка плана: подпись слева, значение справа; не помещается — значение под подписью.
private struct PlanLine: View {
    let label: String
    let value: String

    var body: some View {
        AdaptiveStack(rowAlignment: .firstTextBaseline) {
            Text(label).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(value).font(SignifyFont.titleMedium()).multilineTextAlignment(.trailing).paragraph()
        }
        .accessibilityElement(children: .combine)
    }
}
