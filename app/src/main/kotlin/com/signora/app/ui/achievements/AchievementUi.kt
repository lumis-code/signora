package com.signora.app.ui.achievements

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.signora.app.R
import com.signora.app.domain.achievements.AchievementCategory
import com.signora.app.domain.achievements.AchievementDef
import com.signora.app.ui.designsystem.Confetti
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.theme.SignifyTheme

/*
 * Как выглядит достижение: медаль с иконкой. Цвет медали — по ценности награды
 * (бронза → коралл → золото), иконка — по смыслу. Закрытое — серое с замком,
 * в процессе — кольцо прогресса вокруг.
 */

fun AchievementDef.icon(): ImageVector = when (id) {
    "first_steps" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "getting_started" -> Icons.AutoMirrored.Filled.MenuBook
    "dedicated_learner" -> Icons.Filled.AutoStories
    "knowledge_seeker" -> Icons.Filled.Lightbulb
    "learning_enthusiast" -> Icons.Filled.WorkspacePremium
    "first_five" -> Icons.Filled.PanTool
    "alphabet_explorer" -> Icons.Filled.SortByAlpha
    "first_words_intro" -> Icons.Filled.WavingHand
    "first_day" -> Icons.Filled.WbSunny
    "streak_3" -> Icons.Filled.LocalFireDepartment
    "streak_7" -> Icons.Filled.Whatshot
    "streak_14" -> Icons.Filled.EventRepeat
    "streak_30" -> Icons.Filled.CalendarMonth
    "perfectionist" -> Icons.Filled.Verified
    "consistent_practice" -> Icons.Filled.Replay
    "sharp_memory" -> Icons.Filled.Psychology
    "xp_100" -> Icons.Filled.Star
    "xp_500" -> Icons.Filled.Stars
    "xp_1000" -> Icons.Filled.AutoAwesome
    else -> Icons.Filled.EmojiEvents
}

private fun names(id: String): Pair<Int, Int> = when (id) {
    "first_steps" -> R.string.ach_first_steps to R.string.ach_first_steps_desc
    "getting_started" -> R.string.ach_getting_started to R.string.ach_getting_started_desc
    "dedicated_learner" -> R.string.ach_dedicated_learner to R.string.ach_dedicated_learner_desc
    "knowledge_seeker" -> R.string.ach_knowledge_seeker to R.string.ach_knowledge_seeker_desc
    "learning_enthusiast" -> R.string.ach_learning_enthusiast to R.string.ach_learning_enthusiast_desc
    "first_five" -> R.string.ach_first_five to R.string.ach_first_five_desc
    "alphabet_explorer" -> R.string.ach_alphabet_explorer to R.string.ach_alphabet_explorer_desc
    "first_words_intro" -> R.string.ach_first_words_intro to R.string.ach_first_words_intro_desc
    "first_day" -> R.string.ach_first_day to R.string.ach_first_day_desc
    "streak_3" -> R.string.ach_streak_3 to R.string.ach_streak_3_desc
    "streak_7" -> R.string.ach_streak_7 to R.string.ach_streak_7_desc
    "streak_14" -> R.string.ach_streak_14 to R.string.ach_streak_14_desc
    "streak_30" -> R.string.ach_streak_30 to R.string.ach_streak_30_desc
    "perfectionist" -> R.string.ach_perfectionist to R.string.ach_perfectionist_desc
    "consistent_practice" -> R.string.ach_consistent_practice to R.string.ach_consistent_practice_desc
    "sharp_memory" -> R.string.ach_sharp_memory to R.string.ach_sharp_memory_desc
    "xp_100" -> R.string.ach_xp_100 to R.string.ach_xp_100_desc
    "xp_500" -> R.string.ach_xp_500 to R.string.ach_xp_500_desc
    "xp_1000" -> R.string.ach_xp_1000 to R.string.ach_xp_1000_desc
    "xp_5000" -> R.string.ach_xp_5000 to R.string.ach_xp_5000_desc
    else -> R.string.empty to R.string.empty
}

@Composable fun AchievementDef.title(): String = stringResource(names(id).first)
@Composable fun AchievementDef.description(): String = stringResource(names(id).second)

@Composable
fun AchievementCategory.title(): String = stringResource(
    when (this) {
        AchievementCategory.LEARNING -> R.string.ach_cat_learning
        AchievementCategory.CONSISTENCY -> R.string.ach_cat_consistency
        AchievementCategory.MASTERY -> R.string.ach_cat_mastery
        AchievementCategory.XP -> R.string.ach_cat_xp
    },
)

/** Цвет медали по ценности: до 50 XP — «бронза» (абрикос), до 150 — коралл, больше — золото. */
@Composable
fun medalColor(def: AchievementDef): Color = when {
    def.reward <= 50 -> MaterialTheme.colorScheme.tertiary
    def.reward <= 150 -> MaterialTheme.colorScheme.primary
    else -> SignifyTheme.colors.reward
}

/**
 * Медаль достижения. [progress] 0..1 рисуется кольцом, пока достижение не получено.
 */
@Composable
fun AchievementBadge(def: AchievementDef, unlocked: Boolean, progress: Float, size: Dp = 72.dp) {
    val scheme = MaterialTheme.colorScheme
    val medal = medalColor(def)
    val face = if (unlocked) medal else scheme.surfaceContainerHighest
    val ring = if (unlocked) lerp(medal, Color.Black, 0.18f) else scheme.outlineVariant
    val iconTint = if (unlocked) SignifyTheme.colors.onHero else scheme.onSurfaceVariant
    val track = scheme.outlineVariant
    val progressColor = scheme.primary
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        // Кольцо прогресса (только для неполученных, у которых есть прогресс).
        if (!unlocked && progress > 0f) {
            Canvas(Modifier.size(size)) {
                val w = 5.dp.toPx()
                val inset = w / 2
                val s = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), s, style = Stroke(w))
                drawArc(progressColor, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), s, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        val inner = size * 0.78f
        Box(
            Modifier.size(inner).background(face, CircleShape).border(3.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(def.icon(), null, tint = iconTint.copy(alpha = if (unlocked) 1f else 0.55f), modifier = Modifier.size(inner * 0.5f))
        }
        if (!unlocked) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(size * 0.3f).background(scheme.surfaceContainer, CircleShape)
                    .border(1.5.dp, scheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Lock, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(size * 0.16f)) }
        }
    }
}

/**
 * Уведомление о полученном достижении: медаль «впрыгивает», конфетти, награда.
 * Показывается по одному — следующее появится после «Отлично».
 */
@Composable
fun AchievementUnlockedDialog(def: AchievementDef, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val pop = remember(def.id) { Animatable(0.6f) }
        LaunchedEffect(def.id) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Box {
                Column(
                    Modifier.fillMaxWidth().padding(SignifyTheme.spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
                ) {
                    Text(
                        stringResource(R.string.ach_unlocked_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
                        AchievementBadge(def, unlocked = true, progress = 1f, size = 112.dp)
                    }
                    Text(def.title(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(
                        def.description(),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StatusBadge(stringResource(R.string.result_xp_value, def.reward), SignifyTheme.colors.reward)
                    Spacer(Modifier.height(SignifyTheme.spacing.xs))
                    PrimaryButton(stringResource(R.string.action_great), onDismiss)
                }
                Confetti(Modifier.matchParentSize(), pieces = 40)
            }
        }
    }
}

/** Плашка «новое достижение» на экране итога урока (без диалога, урок не прерывается). */
@Composable
fun AchievementInlineCard(def: AchievementDef) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(SignifyTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
            AchievementBadge(def, unlocked = true, progress = 1f, size = 52.dp)
            Spacer(Modifier.width(SignifyTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ach_new), style = MaterialTheme.typography.labelMedium)
                Text(def.title(), style = MaterialTheme.typography.titleMedium)
                Text(def.description(), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.result_xp_value, def.reward), style = MaterialTheme.typography.titleMedium)
        }
    }
}

