package com.signora.app.ui.onboarding

import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import com.signora.app.ui.shortTitle
import com.signora.app.domain.model.SignLanguages
import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.locale.AppLocale
import androidx.compose.material.icons.filled.Language
import androidx.compose.runtime.remember
import com.signora.app.ui.subtitle
import com.signora.app.ui.title
import com.signora.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Diversity3
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.domain.profile.ReminderTime
import com.signora.app.domain.profile.SelfLevel
import com.signora.app.ui.designsystem.BrandWordmark
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.ErrorView
import com.signora.app.ui.designsystem.LoadingView
import com.signora.app.ui.designsystem.MockBadge
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.OptionState
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.lesson.exercise.RecognizeExercise
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme

/**
 * Онбординг: приветствие → цель → уровень → дневная цель → напоминания →
 * тест уровня (не для новичков) → личный план. Ответы сохраняются в профиль.
 *
 * [onFinished] (toAccount): true — ученик хочет создать аккаунт, false — продолжает гостем.
 */
@Composable
fun OnboardingScreen(
    container: AppContainer,
    onFinished: (toAccount: Boolean) -> Unit,
    onSignIn: () -> Unit,
) {
    val vm: OnboardingViewModel = viewModel(factory = simpleFactory {
        OnboardingViewModel(container.profile, container.content, container.auth, container.reminders)
    })
    val state by vm.state.collectAsStateWithLifecycle()
    val appLocale by container.appLocale.locale.collectAsStateWithLifecycle()
    // Язык телефона — подсказка «Язык телефона» на карточке.
    val systemLocale = remember { container.appLocale.systemTags().firstNotNullOfOrNull { AppLocale.byTag(it) } }

    BackHandler(enabled = state.step != OnboardingStep.WELCOME) { vm.back() }

    ContentWidth {
        Column(Modifier.fillMaxSize()) {
            if (state.step != OnboardingStep.WELCOME) {
                TopBar(
                    progress = state.stepNumber.toFloat() / (state.steps.size - 1),
                    onBack = vm::back,
                    onSkip = if (state.step.optional) vm::skip else null,
                )
            }
            AnimatedContent(
                targetState = state.step,
                // Вперёд: новый экран въезжает справа, старый уходит влево (назад — наоборот).
                // Без масштабирования; 250 мс; fade немного короче сдвига, чтобы не было «пустого» кадра.
                transitionSpec = {
                    val dir = if (state.forward) 1 else -1
                    val slide = tween<IntOffset>(STEP_MS, easing = FastOutSlowInEasing)
                    (slideInHorizontally(slide) { dir * it / 3 } + fadeIn(tween(STEP_MS - 50, delayMillis = 50))) togetherWith
                        (slideOutHorizontally(slide) { -dir * it / 3 } + fadeOut(tween(STEP_MS - 100)))
                },
                label = "onboarding-step",
                modifier = Modifier.weight(1f),
            ) { step ->
                when (step) {
                    OnboardingStep.WELCOME -> WelcomeScreen(onStart = vm::next, onSignIn = onSignIn)
                    OnboardingStep.APP_LANGUAGE -> AppLanguageScreen(
                        current = appLocale,
                        systemSuggestion = systemLocale,
                        onSelect = container.appLocale::set,
                        onContinue = vm::next,
                    )
                    OnboardingStep.SIGN_LANGUAGE -> SignLanguageScreen(
                        selectedId = state.profile.languageCode,
                        onSelect = vm::selectSignLanguage,
                        onContinue = vm::next,
                    )
                    OnboardingStep.GOAL -> Choice(
                        title = stringResource(R.string.onb_goal_title),
                        subtitle = stringResource(R.string.onb_goal_sub),
                        canContinue = state.profile.goal != null,
                        onContinue = vm::next,
                    ) {
                        LearningGoal.entries.forEach { goal ->
                            OptionCard(
                                title = goal.title(),
                                subtitle = goal.subtitle(),
                                icon = goalIcon(goal),
                                state = if (state.profile.goal == goal) OptionState.Selected else OptionState.Idle,
                                onClick = { vm.selectGoal(goal) },
                            )
                        }
                    }
                    OnboardingStep.LEVEL -> Choice(
                        title = stringResource(R.string.onb_level_title, (SignLanguages.byId(state.profile.languageCode) ?: SignLanguages.DEFAULT).shortTitle()),
                        subtitle = stringResource(R.string.onb_level_sub),
                        canContinue = state.profile.selfLevel != null,
                        onContinue = vm::next,
                    ) {
                        SelfLevel.entries.forEach { level ->
                            OptionCard(
                                title = level.title(),
                                state = if (state.profile.selfLevel == level) OptionState.Selected else OptionState.Idle,
                                onClick = { vm.selectLevel(level) },
                            )
                        }
                    }
                    OnboardingStep.DAILY -> Choice(
                        title = stringResource(R.string.onb_daily_title),
                        subtitle = stringResource(R.string.onb_daily_sub),
                        canContinue = true,
                        onContinue = vm::next,
                    ) {
                        DailyGoal.entries.forEach { goal ->
                            OptionCard(
                                title = goal.title(),
                                subtitle = dailySubtitle(goal),
                                icon = Icons.Filled.AccessTime,
                                state = if (state.profile.dailyGoal == goal) OptionState.Selected else OptionState.Idle,
                                onClick = { vm.selectDaily(goal) },
                            )
                        }
                    }
                    OnboardingStep.REMINDER -> ReminderStep(
                        selected = state.profile.reminder,
                        onSelect = vm::selectReminder,
                        onContinue = vm::next,
                    )
                    OnboardingStep.PLACEMENT -> PlacementStep(state, vm)
                    OnboardingStep.PLAN -> PlanStep(
                        state = state,
                        onStart = { vm.finish(asGuest = true) { onFinished(false) } },
                        onAccount = { vm.finish(asGuest = false) { onFinished(true) } },
                    )
                }
            }
        }
    }
}



@Composable
private fun TopBar(progress: Float, onBack: () -> Unit, onSkip: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SignifyTheme.spacing.sm, vertical = SignifyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        SignifyProgressBar(progress, Modifier.weight(1f).padding(horizontal = 8.dp), height = 10.dp)
        if (onSkip != null) QuietButton(stringResource(R.string.action_skip), onSkip) else Spacer(Modifier.width(SignifyTheme.spacing.touchTarget))
    }
}


/** Экран-вопрос: заголовок, варианты, кнопка «Дальше». */
@Composable
private fun Choice(
    title: String,
    subtitle: String,
    canContinue: Boolean,
    onContinue: () -> Unit,
    options: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = SignifyTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
        ) {
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            options()
        }
        PrimaryButton(stringResource(R.string.action_next), onContinue, enabled = canContinue, modifier = Modifier.padding(vertical = SignifyTheme.spacing.md))
    }
}

private val reminderTimes = listOf(ReminderTime(8, 0), ReminderTime(13, 0), ReminderTime(19, 0), ReminderTime(21, 0))

@Composable
private fun ReminderStep(selected: ReminderTime?, onSelect: (ReminderTime?) -> Unit, onContinue: () -> Unit) {
    // На Android 13+ уведомления требуют разрешения. Отказ = без напоминаний, это нормально.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) onSelect(null)
        onContinue()
    }
    Choice(
        title = stringResource(R.string.onb_reminder_title),
        subtitle = stringResource(R.string.onb_reminder_sub),
        canContinue = true,
        onContinue = {
            if (selected != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else onContinue()
        },
    ) {
        reminderTimes.forEach { time ->
            OptionCard(
                title = "%02d:%02d".format(time.hour, time.minute),
                icon = Icons.Filled.AccessTime,
                state = if (selected == time) OptionState.Selected else OptionState.Idle,
                onClick = { onSelect(time) },
            )
        }
        OptionCard(
            title = stringResource(R.string.onb_no_reminder),
            icon = Icons.Filled.NotificationsOff,
            state = if (selected == null) OptionState.Selected else OptionState.Idle,
            onClick = { onSelect(null) },
        )
    }
}

@Composable
private fun PlacementStep(state: OnboardingState, vm: OnboardingViewModel) {
    val ui = state.placement
    when {
        state.placementLoading -> LoadingView()
        state.error != null -> ErrorView(state.error, onRetry = vm::startPlacement)
        state.placementUnavailable -> Column(
            Modifier.fillMaxSize().padding(SignifyTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Mascot(MascotPose.Reading, 180.dp)
            Spacer(Modifier.height(SignifyTheme.spacing.md))
            Text(stringResource(R.string.onb_placement_later), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(
                stringResource(R.string.onb_placement_later_text),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.action_next), vm::skip)
            Spacer(Modifier.height(SignifyTheme.spacing.md))
        }
        ui == null -> Column(Modifier.fillMaxSize().padding(SignifyTheme.spacing.md)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                Text(stringResource(R.string.onb_placement_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(
                    stringResource(R.string.onb_placement_text),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MockBadge()
                    Spacer(Modifier.width(SignifyTheme.spacing.sm))
                    Text(
                        stringResource(R.string.onb_placement_demo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PrimaryButton(stringResource(R.string.onb_placement_start), vm::startPlacement)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
        }
        else -> {
            // После ответа тест уже сдвинулся вперёд, а на экране остаётся отвеченный вопрос.
            val shown = if (ui.revealed) ui.test.lastAsked else ui.test.current
            val number = if (ui.revealed) ui.test.position else ui.test.position + 1
            Column(Modifier.fillMaxSize().padding(SignifyTheme.spacing.md)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.onb_question_n, number, ui.test.items.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(SignifyTheme.spacing.sm))
                    if (shown != null) {
                        RecognizeExercise(
                            exercise = shown.exercise,
                            picked = ui.picked,
                            revealed = ui.revealed,
                            mock = shown.mock,
                            onPick = vm::pickPlacement,
                        )
                    }
                }
                PrimaryButton(
                    stringResource(R.string.action_next),
                    vm::continuePlacement,
                    enabled = ui.revealed,
                    modifier = Modifier.padding(vertical = SignifyTheme.spacing.md),
                )
            }
        }
    }
}

@Composable
private fun PlanStep(state: OnboardingState, onStart: () -> Unit, onAccount: () -> Unit) {
    val plan = state.plan
    val course = state.course
    if (state.error != null) {
        ErrorView(state.error, onRetry = null)
        return
    }
    if (plan == null || course == null) {
        LoadingView()
        return
    }
    val profile = state.profile
    val nextTitle = course.modules.flatMap { it.lessons }.firstOrNull { it.id == plan.nextLessonId }?.title
    Column(Modifier.fillMaxSize().padding(horizontal = SignifyTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
        ) {
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.onb_plan_title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).semantics { heading() })
                Mascot(MascotPose.Reading, 110.dp)
            }
            if (course.mock) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MockBadge()
                    Spacer(Modifier.width(SignifyTheme.spacing.sm))
                    Text(stringResource(R.string.onb_course_demo), style = MaterialTheme.typography.bodySmall)
                }
            }
            SectionCard {
                PlanLine(stringResource(R.string.level_goal), profile.goal?.title() ?: stringResource(R.string.onb_not_chosen))
                PlanLine(stringResource(R.string.onb_every_day), "${profile.dailyGoal.title()}, ${pluralStringResource(R.plurals.lessons, plan.lessonsPerDay, plan.lessonsPerDay)}")
                PlanLine(
                    stringResource(R.string.onb_reminder),
                    profile.reminder?.let { "%02d:%02d".format(it.hour, it.minute) } ?: stringResource(R.string.onb_reminder_off),
                )
                profile.placement?.let { PlanLine(stringResource(R.string.onb_placement_result), stringResource(R.string.n_of_m, it.correct, it.total)) }
            }
            SectionCard {
                Text(stringResource(R.string.onb_we_start), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(plan.startModule.title, style = MaterialTheme.typography.titleLarge)
                if (nextTitle != null) Text(stringResource(R.string.onb_first_lesson, nextTitle))
            }
            SectionCard {
                Text(stringResource(R.string.onb_priority), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.focusModules.take(3).forEach { m ->
                    Text(if (m.stub) stringResource(R.string.title_soon, m.title) else m.title, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        PrimaryButton(stringResource(R.string.onb_start_learning), onStart)
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        SecondaryButton(stringResource(R.string.onb_save_account), onAccount)
        Spacer(Modifier.height(SignifyTheme.spacing.md))
    }
}

@Composable
private fun PlanLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

private fun goalIcon(goal: LearningGoal): ImageVector = when (goal) {
    LearningGoal.COMMUNICATION -> Icons.Filled.Diversity3
    LearningGoal.EDUCATION -> Icons.Filled.School
    LearningGoal.WORK -> Icons.Filled.Work
    LearningGoal.PERSONAL -> Icons.Filled.Favorite
}

@Composable
private fun dailySubtitle(goal: DailyGoal) = stringResource(
    when (goal) {
        DailyGoal.LIGHT -> R.string.daily_light_sub
        DailyGoal.REGULAR -> R.string.daily_regular_sub
        DailyGoal.INTENSE -> R.string.daily_intense_sub
    },
)

/** Длительность перехода между шагами онбординга. */
private const val STEP_MS = 250
