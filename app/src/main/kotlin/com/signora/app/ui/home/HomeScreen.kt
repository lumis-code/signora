package com.signora.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.ui.designsystem.BrandLogo
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.MockBadge
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.ProgressRing
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.StatChip
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme

/**
 * Главная: логотип, приветствие, большая карточка «Продолжить», прогресс главы и дневная цель.
 * Нарочно немного информации: одно главное действие на экране.
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    userName: String?,
    onOpenLevel: (String) -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = simpleFactory {
        HomeViewModel(container.profile, container.content, container.attemptLog)
    })
    val state by vm.state.collectAsStateWithLifecycle()

    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SignifyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
            ) {
                item { TopBar(data) }
                item { Greeting(userName, data) }
                item { HeroCard(data, onOpenLevel, onOpenChapter) }
                item { StatsRow(data, onOpenChapter) }
            }
        }
    }
}

@Composable
private fun TopBar(data: LearningOverview) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BrandLogo(height = 34.dp)
        Spacer(Modifier.weight(1f))
        StatChip(
            Icons.Filled.LocalFireDepartment, "${data.summary.streakDays}", SignifyTheme.colors.reward,
            "Серия: ${data.summary.streakDays} дней подряд",
        )
        Spacer(Modifier.width(SignifyTheme.spacing.sm))
        StatChip(Icons.Filled.Star, "${data.summary.totalXp}", SignifyTheme.colors.reward, "Опыт: ${data.summary.totalXp} XP")
    }
}

@Composable
private fun Greeting(userName: String?, data: LearningOverview) {
    Column {
        Text(
            "Привет, ${userName?.takeIf { it.isNotBlank() } ?: "друг"}!",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(data.course.title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            if (data.course.mock) {
                Spacer(Modifier.width(SignifyTheme.spacing.sm))
                MockBadge()
            }
        }
    }
}

/** Большая карточка продолжения обучения с маскотом. */
@Composable
private fun HeroCard(data: LearningOverview, onOpenLevel: (String) -> Unit, onOpenChapter: (String) -> Unit) {
    val c = SignifyTheme.colors
    val chapter = data.currentChapter
    val next = data.nextLesson
    val levelIndex = next?.let { data.locate(it.id)?.second }
    val shape = MaterialTheme.shapes.extraLarge
    Box {
        Surface(shape = shape, color = c.hero, contentColor = c.onHero, modifier = Modifier.fillMaxWidth().softShadow(shape, 10.dp)) {
            Column(Modifier.padding(SignifyTheme.spacing.lg)) {
                if (chapter != null) {
                    Text("Глава ${chapter.number} · ${chapter.title}", style = MaterialTheme.typography.labelLarge, color = c.onHero.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (next != null) "Уровень ${(levelIndex ?: 0) + 1}\n${next.title}" else "Новые уровни\nуже в работе",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.fillMaxWidth(0.62f),
                )
                if (chapter != null) {
                    Spacer(Modifier.height(SignifyTheme.spacing.md))
                    SignifyProgressBar(
                        chapter.progress, Modifier.fillMaxWidth(0.62f), height = 10.dp,
                        color = c.onHero, track = c.onHero.copy(alpha = 0.2f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("${chapter.doneCount} из ${chapter.lessons.size} уровней", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(SignifyTheme.spacing.lg))
                PrimaryButton(
                    if (next != null) "Продолжить" else "Открыть главу",
                    onClick = { if (next != null) onOpenLevel(next.id) else chapter?.let { onOpenChapter(it.id) } },
                    containerColor = Color.White,
                    contentColor = c.onHero,
                )
            }
        }
        Mascot(
            if (next != null) MascotPose.Reading else MascotPose.Sleeping,
            if (next != null) 150.dp else 130.dp,
            Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp),
        )
    }
}

@Composable
private fun StatsRow(data: LearningOverview, onOpenChapter: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md)) {
        SignifyCard(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Цель на сегодня", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            ProgressRing(data.dailyProgress, 72.dp, color = SignifyTheme.colors.success) {
                Text("${data.summary.todayMinutes}", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(
                if (data.dailyGoalReached) "Выполнено!" else "из ${data.profile.dailyGoal.minutes} мин",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val chapter = data.currentChapter
        SignifyCard(Modifier.weight(1f), onClick = chapter?.let { { onOpenChapter(it.id) } }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Глава", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            ProgressRing(chapter?.progress ?: 0f, 72.dp) {
                Text("${chapter?.doneCount ?: 0}", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(chapter?.let { "из ${it.lessons.size} · ${it.title}" } ?: "—", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}
