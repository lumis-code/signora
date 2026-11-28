package com.signora.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.MockBadge
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignoraTheme

@Composable
fun HomeScreen(container: AppContainer, userName: String?, onOpenLesson: (String) -> Unit) {
    val vm: HomeViewModel = viewModel(factory = simpleFactory {
        HomeViewModel(container.profile, container.content, container.attemptLog)
    })
    val state by vm.state.collectAsStateWithLifecycle()

    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SignoraTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.md),
            ) {
                item { Header(userName, data) }
                item { ContinueCard(data, onOpenLesson) }
                items(data.modules, key = { it.id }) { module ->
                    ModuleCard(module, initiallyOpen = module.id == data.plan.startModule.id, onOpenLesson)
                }
            }
        }
    }
}

@Composable
private fun Header(userName: String?, data: LearningOverview) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Привет, ${userName ?: "друг"}!",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            AssistChip(
                onClick = {},
                label = { Text("${data.summary.streakDays}") },
                leadingIcon = { Icon(Icons.Filled.LocalFireDepartment, null, tint = SignoraTheme.colors.warning) },
                modifier = Modifier.semantics { contentDescription = "Серия: ${data.summary.streakDays} дней подряд" },
            )
            Spacer(Modifier.width(SignoraTheme.spacing.xs))
            AssistChip(onClick = {}, label = { Text("${data.summary.totalXp} XP") })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(data.course.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (data.course.mock) {
                Spacer(Modifier.width(SignoraTheme.spacing.sm))
                MockBadge()
            }
        }
    }
}

@Composable
private fun ContinueCard(data: LearningOverview, onOpenLesson: (String) -> Unit) {
    SectionCard {
        Text("Цель на сегодня", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(
                progress = { data.dailyProgress },
                modifier = Modifier.weight(1f).padding(end = SignoraTheme.spacing.sm),
            )
            Text(
                if (data.dailyGoalReached) "Выполнено!" else "${data.summary.todayMinutes} из ${data.profile.dailyGoal.minutes} мин",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Spacer(Modifier.padding(top = SignoraTheme.spacing.sm))
        val next = data.nextLesson
        if (next != null) {
            Text("Следующий урок", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(next.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.padding(top = SignoraTheme.spacing.sm))
            PrimaryButton("Продолжить", { onOpenLesson(next.id) })
        } else {
            Text("Все доступные уроки пройдены. Новые скоро появятся!", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ModuleCard(module: ModuleItem, initiallyOpen: Boolean, onOpenLesson: (String) -> Unit) {
    var open by rememberSaveable(module.id) { mutableStateOf(initiallyOpen) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(SignoraTheme.spacing.md)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = SignoraTheme.spacing.touchTarget)
                    .clickable(enabled = !module.stub, role = Role.Button) { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(module.title, style = MaterialTheme.typography.titleLarge)
                    Text(module.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (module.stub) {
                    Text("скоро", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline)
                } else {
                    Icon(
                        if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (open) "Свернуть" else "Развернуть",
                    )
                }
            }
            if (!module.stub) {
                Spacer(Modifier.padding(top = SignoraTheme.spacing.xs))
                LinearProgressIndicator(progress = { module.progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    "${module.doneCount} из ${module.lessons.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open && !module.stub) {
                module.lessons.forEachIndexed { i, lesson ->
                    if (i > 0) HorizontalDivider()
                    LessonRow(lesson, onOpenLesson)
                }
            }
        }
    }
}

@Composable
private fun LessonRow(lesson: LessonItem, onOpenLesson: (String) -> Unit) {
    val enabled = lesson.status != LessonStatus.ComingSoon
    val (icon, tint) = when (lesson.status) {
        LessonStatus.Done -> Icons.Filled.CheckCircle to SignoraTheme.colors.success
        LessonStatus.Next -> Icons.Filled.PlayCircle to MaterialTheme.colorScheme.primary
        LessonStatus.Available -> Icons.Outlined.Circle to MaterialTheme.colorScheme.primary
        LessonStatus.ComingSoon -> Icons.Filled.Lock to MaterialTheme.colorScheme.outline
    }
    val statusText = when (lesson.status) {
        LessonStatus.Done -> "пройден"
        LessonStatus.Next -> "следующий"
        LessonStatus.Available -> "доступен"
        LessonStatus.ComingSoon -> "скоро"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button) { onOpenLesson(lesson.id) }
            .semantics(mergeDescendants = true) { contentDescription = "${lesson.title}, $statusText" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Text(
            lesson.title,
            modifier = Modifier.weight(1f),
            style = if (lesson.status == LessonStatus.Next) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
        )
        if (lesson.status == LessonStatus.ComingSoon) {
            Text("скоро", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        }
    }
}
