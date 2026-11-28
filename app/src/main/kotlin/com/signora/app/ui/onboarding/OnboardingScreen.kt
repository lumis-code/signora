package com.signora.app.ui.onboarding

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
import com.signora.app.ui.designsystem.ContentWidth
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
import com.signora.app.ui.theme.SignoraTheme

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
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "onboarding-step",
                modifier = Modifier.weight(1f),
            ) { step ->
                when (step) {
                    OnboardingStep.WELCOME -> Welcome(onStart = vm::next, onSignIn = onSignIn)
                    OnboardingStep.GOAL -> Choice(
                        title = "Зачем ты учишь жестовый язык?",
                        subtitle = "Подберём темы под твою цель",
                        canContinue = state.profile.goal != null,
                        onContinue = vm::next,
                    ) {
                        LearningGoal.entries.forEach { goal ->
                            OptionCard(
                                title = goal.title,
                                subtitle = goal.subtitle,
                                icon = goalIcon(goal),
                                state = if (state.profile.goal == goal) OptionState.Selected else OptionState.Idle,
                                onClick = { vm.selectGoal(goal) },
                            )
                        }
                    }
                    OnboardingStep.LEVEL -> Choice(
                        title = "Как хорошо ты знаешь РЖЯ?",
                        subtitle = "Если знаешь что-то, предложим короткий тест",
                        canContinue = state.profile.selfLevel != null,
                        onContinue = vm::next,
                    ) {
                        SelfLevel.entries.forEach { level ->
                            OptionCard(
                                title = level.title,
                                state = if (state.profile.selfLevel == level) OptionState.Selected else OptionState.Idle,
                                onClick = { vm.selectLevel(level) },
                            )
                        }
                    }
                    OnboardingStep.DAILY -> Choice(
                        title = "Сколько времени в день?",
                        subtitle = "Лучше понемногу, но каждый день",
                        canContinue = true,
                        onContinue = vm::next,
                    ) {
                        DailyGoal.entries.forEach { goal ->
                            OptionCard(
                                title = goal.title,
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
        Modifier.fillMaxWidth().padding(horizontal = SignoraTheme.spacing.sm, vertical = SignoraTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        if (onSkip != null) QuietButton("Пропустить", onSkip) else Spacer(Modifier.width(SignoraTheme.spacing.touchTarget))
    }
}

@Composable
private fun Welcome(onStart: () -> Unit, onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(SignoraTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(140.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PanTool, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(SignoraTheme.spacing.xl))
        Text(
            "Signora",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(SignoraTheme.spacing.sm))
        Text(
            "Учи русский жестовый язык короткими уроками: смотри, узнавай, повторяй перед камерой.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton("Начать", onStart)
        Spacer(Modifier.height(SignoraTheme.spacing.sm))
        QuietButton("У меня уже есть аккаунт", onSignIn)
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
    Column(Modifier.fillMaxSize().padding(horizontal = SignoraTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.sm),
        ) {
            Spacer(Modifier.height(SignoraTheme.spacing.sm))
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignoraTheme.spacing.sm))
            options()
        }
        PrimaryButton("Дальше", onContinue, enabled = canContinue, modifier = Modifier.padding(vertical = SignoraTheme.spacing.md))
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
        title = "Напоминать о занятиях?",
        subtitle = "Одно уведомление в день в удобное время",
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
            title = "Без напоминаний",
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
        ui == null -> Column(Modifier.fillMaxSize().padding(SignoraTheme.spacing.md)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.sm)) {
                Spacer(Modifier.height(SignoraTheme.spacing.sm))
                Text("Короткий тест уровня", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(
                    "До 8 вопросов, 2–3 минуты. По результату подберём, с какого урока начать.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MockBadge()
                    Spacer(Modifier.width(SignoraTheme.spacing.sm))
                    Text(
                        "Пока вопросы демонстрационные",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PrimaryButton("Пройти тест", vm::startPlacement)
            Spacer(Modifier.height(SignoraTheme.spacing.sm))
        }
        else -> {
            // После ответа тест уже сдвинулся вперёд, а на экране остаётся отвеченный вопрос.
            val shown = if (ui.revealed) ui.test.lastAsked else ui.test.current
            val number = if (ui.revealed) ui.test.position else ui.test.position + 1
            Column(Modifier.fillMaxSize().padding(SignoraTheme.spacing.md)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Text(
                        "Вопрос $number из ${ui.test.items.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(SignoraTheme.spacing.sm))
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
                    "Дальше",
                    vm::continuePlacement,
                    enabled = ui.revealed,
                    modifier = Modifier.padding(vertical = SignoraTheme.spacing.md),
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
    Column(Modifier.fillMaxSize().padding(horizontal = SignoraTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.sm),
        ) {
            Spacer(Modifier.height(SignoraTheme.spacing.sm))
            Text("Твой план", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (course.mock) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MockBadge()
                    Spacer(Modifier.width(SignoraTheme.spacing.sm))
                    Text("Курс пока демонстрационный", style = MaterialTheme.typography.bodySmall)
                }
            }
            SectionCard {
                PlanLine("Цель", profile.goal?.title ?: "Не выбрана")
                PlanLine("Каждый день", "${profile.dailyGoal.title}, ${plan.lessonsPerDay} ${lessonsWord(plan.lessonsPerDay)}")
                PlanLine(
                    "Напоминание",
                    profile.reminder?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "Выключено",
                )
                profile.placement?.let { PlanLine("Тест уровня", "${it.correct} из ${it.total}") }
            }
            SectionCard {
                Text("Начинаем", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(plan.startModule.title, style = MaterialTheme.typography.titleLarge)
                if (nextTitle != null) Text("Первый урок: $nextTitle")
            }
            SectionCard {
                Text("В приоритете для тебя", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.focusModules.take(3).forEach { m ->
                    Text(if (m.stub) "${m.title} (Скоро)" else m.title, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Spacer(Modifier.height(SignoraTheme.spacing.sm))
        PrimaryButton("Начать обучение", onStart)
        Spacer(Modifier.height(SignoraTheme.spacing.sm))
        SecondaryButton("Сохранить прогресс в аккаунте", onAccount)
        Spacer(Modifier.height(SignoraTheme.spacing.md))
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

private fun dailySubtitle(goal: DailyGoal) = when (goal) {
    DailyGoal.LIGHT -> "Лёгкий темп: 1 урок"
    DailyGoal.REGULAR -> "Обычный темп: 2 урока"
    DailyGoal.INTENSE -> "Интенсив: 3 урока"
}

private fun lessonsWord(n: Int) = when {
    n % 10 == 1 && n % 100 != 11 -> "урок"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "урока"
    else -> "уроков"
}
