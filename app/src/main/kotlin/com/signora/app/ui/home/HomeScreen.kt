package com.signora.app.ui.home

import com.signora.app.ui.achievements.AchievementUnlockedDialog
import com.signora.app.ui.title
import com.signora.app.domain.model.SignLanguages
import com.signora.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.material3.minimumInteractiveComponentSize
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.designsystem.cardEdge
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.domain.economy.Wallet
import com.signora.app.ui.designsystem.SignifyDialog
import com.signora.app.ui.shop.FreezePill
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    onOpenShop: () -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = simpleFactory {
        HomeViewModel(container.profile, container.content, container.attemptLog)
    })
    val state by vm.state.collectAsStateWithLifecycle()
    val wallet by container.economy.walletState.collectAsStateWithLifecycle()
    val usedFreezes by container.economy.unnoticedFreezes.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    val pendingAchievements by container.achievements.unnoticed.collectAsStateWithLifecycle(initialValue = emptyList())
    if (usedFreezes.isNotEmpty()) {
        FreezeUsedDialog(usedFreezes, wallet.freezes) { scope.launch { container.economy.markFreezesNoticed() } }
    } else pendingAchievements.firstOrNull()?.let { next ->
        // Очередь: по одному уведомлению, следующее — после «Отлично».
        AchievementUnlockedDialog(next) { scope.launch { container.achievements.markNoticed(listOf(next.id)) } }
    }

    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SignifyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
            ) {
                item(key = "top") { TopBar(data, wallet, onOpenShop) }
                item(key = "hello") { Greeting(userName, data) }
                item(key = "hero") { HeroCard(data, onOpenLevel, onOpenChapter) }
                item(key = "stats") { StatsRow(data, wallet, onOpenShop) }
            }
        }
    }
}

@Composable
private fun TopBar(data: LearningOverview, wallet: Wallet, onOpenShop: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BrandLogo(height = 34.dp)
        Spacer(Modifier.weight(1f))
        StatChip(
            Icons.Filled.LocalFireDepartment, "${data.summary.streakDays}", SignifyTheme.colors.reward,
            pluralStringResource(R.plurals.streak_days_cd, data.summary.streakDays, data.summary.streakDays),
        )
        Spacer(Modifier.width(SignifyTheme.spacing.sm))
        // Баланс XP ведёт в магазин. Зона нажатия не меньше 48 dp, хотя сам чип ниже.
        StatChip(
            Icons.Filled.Star, "${wallet.balance}", SignifyTheme.colors.reward,
            stringResource(R.string.home_balance_cd, wallet.balance),
            Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(role = Role.Button, onClick = onOpenShop),
        )
    }
}

@Composable
private fun Greeting(userName: String?, data: LearningOverview) {
    Column {
        Text(
            stringResource(R.string.home_hello, userName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.home_friend)),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((SignLanguages.byId(data.profile.languageCode) ?: SignLanguages.DEFAULT).title(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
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
        Surface(shape = shape, color = c.hero, contentColor = c.onHero, modifier = Modifier.fillMaxWidth().cardEdge(shape, c.primaryEdge, 6.dp)) {
            Column(Modifier.padding(SignifyTheme.spacing.lg)) {
                if (chapter != null) {
                    Text(stringResource(R.string.chapter_n_title, chapter.number, chapter.title), style = MaterialTheme.typography.labelLarge, color = c.onHero.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (next != null) stringResource(R.string.home_level_n_title, (levelIndex ?: 0) + 1, next.title) else stringResource(R.string.home_new_levels_soon),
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
                    Text(pluralStringResource(R.plurals.levels_done_of, chapter.lessons.size, chapter.doneCount, chapter.lessons.size), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(SignifyTheme.spacing.lg))
                PrimaryButton(
                    if (next != null) stringResource(R.string.action_continue) else stringResource(R.string.home_open_chapter),
                    onClick = { if (next != null) onOpenLevel(next.id) else chapter?.let { onOpenChapter(it.id) } },
                    containerColor = c.heroButton,
                    contentColor = c.onHero,
                )
            }
        }
        Mascot(
            if (next != null) MascotPose.Reading else MascotPose.Sleeping,
            if (next != null) 150.dp else 150.dp,
            Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp),
        )
    }
}

@Composable
private fun StatsRow(data: LearningOverview, wallet: Wallet, onOpenShop: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md), modifier = Modifier.height(IntrinsicSize.Min)) {
        SignifyCard(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.home_daily_goal), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            ProgressRing(data.dailyProgress, 72.dp, color = SignifyTheme.colors.success) {
                Text("${data.summary.todayMinutes}", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(
                if (data.dailyGoalReached) stringResource(R.string.home_goal_done) else stringResource(R.string.home_of_minutes, data.profile.dailyGoal.minutes),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        // Серия и заморозки: прогресс главы уже есть в большой карточке, не повторяем его.
        val days = data.summary.streakDays
        SignifyCard(Modifier.weight(1f).fillMaxHeight(), onClick = onOpenShop, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.streak), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Box(Modifier.size(72.dp).background(SignifyTheme.colors.reward.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocalFireDepartment, null, tint = SignifyTheme.colors.reward, modifier = Modifier.size(24.dp))
                    Text("$days", style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            FreezePill(wallet.freezes)
        }
    }
}

/** Сказать, что заморозка спасла серию. Показывается один раз. */
@Composable
private fun FreezeUsedDialog(days: List<LocalDate>, left: Int, onOk: () -> Unit) {
    // Дата — на языке интерфейса.
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val fmt = remember(locale) { DateTimeFormatter.ofPattern("d MMMM", locale) }
    val first = if (days.size == 1) stringResource(R.string.freeze_used_one, days.first().format(fmt))
        else stringResource(R.string.freeze_used_many, days.joinToString { it.format(fmt) })
    val rest = if (left == 0) stringResource(R.string.freeze_none_left) else stringResource(R.string.freeze_left, left)
    SignifyDialog(
        title = stringResource(R.string.freeze_saved_title),
        text = "$first $rest",
        confirm = "",
        onConfirm = onOk,
        dismiss = stringResource(R.string.action_great),
        onDismiss = onOk,
        pose = MascotPose.Cheer,
    )
}
