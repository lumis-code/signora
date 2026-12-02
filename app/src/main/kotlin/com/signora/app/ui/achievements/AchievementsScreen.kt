package com.signora.app.ui.achievements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.signora.app.AppContainer
import com.signora.app.R
import com.signora.app.data.achievements.AchievementView
import com.signora.app.data.achievements.AchievementsState
import com.signora.app.domain.achievements.AchievementCategory
import com.signora.app.ui.designsystem.dashedBorder
import com.signora.app.ui.designsystem.chunky
import com.signora.app.ui.designsystem.RoundIconButton
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.LoadingView
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.designsystem.pressScale
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.theme.SignifyTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Экран «Достижения»: общий счёт, XP за достижения, категории и коллекция медалей. */
@Composable
fun AchievementsScreen(container: AppContainer, onBack: () -> Unit) {
    val state by container.achievements.state.collectAsStateWithLifecycle(initialValue = null)
    var opened by remember { mutableStateOf<AchievementView?>(null) }
    ContentWidth {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onBack)
                Text(stringResource(R.string.ach_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            }
            val s = state ?: return@Column LoadingView()
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = SignifyTheme.spacing.md, end = SignifyTheme.spacing.md, bottom = SignifyTheme.spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "summary") { Summary(s) }
                AchievementCategory.entries.forEach { category ->
                    val inCategory = s.items.filter { it.def.category == category }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h-${category.name}") {
                        Row(Modifier.padding(top = SignifyTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                            Text(category.title(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                            Text(
                                stringResource(R.string.n_of_m, inCategory.count { it.unlocked }, inCategory.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(inCategory, key = { it.def.id }) { a -> AchievementCard(a) { opened = a } }
                }
            }
        }
    }
    opened?.let { a -> AchievementDetails(a) { opened = null } }
}

@Composable
private fun Summary(s: AchievementsState) {
    val total = s.items.size
    SignifyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.ach_unlocked_of, s.unlockedCount, total),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(stringResource(R.string.ach_unlocked_label), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                SignifyProgressBar(if (total == 0) 0f else s.unlockedCount.toFloat() / total, height = 10.dp)
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                StatusBadge(stringResource(R.string.ach_reward_total, s.rewardXp), SignifyTheme.colors.reward)
            }
            Spacer(Modifier.width(SignifyTheme.spacing.sm))
            Mascot(if (s.unlockedCount > 0) MascotPose.Cheer else MascotPose.Reading, 96.dp, animated = false)
        }
    }
}

/** Карточка-медаль. Полученные «светятся», в процессе — с кольцом и числом, закрытые — приглушены. */
@Composable
private fun AchievementCard(a: AchievementView, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val statusText = when {
        a.unlocked -> stringResource(R.string.ach_status_unlocked)
        a.started -> stringResource(R.string.n_of_m, a.progress, a.target)
        else -> stringResource(R.string.ach_status_locked)
    }
    val cd = "${a.def.title()}. ${a.def.description()}. $statusText"
    Surface(
        shape = shape,
        color = if (a.unlocked) scheme.surfaceContainer else scheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            // Дизайн A+C: полученные с объёмной гранью, закрытые — пунктирная рамка без прозрачности.
            .then(if (a.unlocked) Modifier.chunky(interaction, SignifyTheme.colors.cardEdge, depth = 4.dp, cornerRadius = 28.dp) else Modifier.dashedBorder(2.dp, scheme.outline, 28.dp))
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Column(
            Modifier.padding(SignifyTheme.spacing.md).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AchievementBadge(a.def, a.unlocked, if (a.target == 0) 0f else a.progress.toFloat() / a.target)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(
                a.def.title(),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (a.unlocked || a.started) scheme.onSurface else scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (a.unlocked) stringResource(R.string.result_xp_value, a.def.reward) else statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (a.unlocked) SignifyTheme.colors.success else scheme.onSurfaceVariant,
            )
        }
    }
}

/** Подробности: что нужно сделать, прогресс, дата получения. */
@Composable
private fun AchievementDetails(a: AchievementView, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val date = a.unlockedAtMs?.let {
        DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                Modifier.fillMaxWidth().padding(SignifyTheme.spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
            ) {
                AchievementBadge(a.def, a.unlocked, if (a.target == 0) 0f else a.progress.toFloat() / a.target, size = 104.dp)
                Text(a.def.title(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(a.def.description(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (a.unlocked) {
                    Text(stringResource(R.string.ach_unlocked_on, date.orEmpty()), style = MaterialTheme.typography.bodySmall)
                } else {
                    SignifyProgressBar(if (a.target == 0) 0f else a.progress.toFloat() / a.target, Modifier.padding(top = 4.dp), height = 10.dp)
                    Text(stringResource(R.string.n_of_m, a.progress, a.target), style = MaterialTheme.typography.labelLarge)
                }
                StatusBadge(stringResource(R.string.result_xp_value, a.def.reward), SignifyTheme.colors.reward)
                PrimaryButton(stringResource(R.string.action_ok), onDismiss, Modifier.padding(top = SignifyTheme.spacing.sm))
            }
        }
    }
}
