package com.signora.app.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.ui.designsystem.AnimatedNumber
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.home.HomeViewModel
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.domain.economy.Wallet
import com.signora.app.ui.shop.ProfileCard
import androidx.compose.foundation.layout.width

/** Статистика: XP, серия, уровни, минуты за сегодня, прогресс глав. Всё из журнала попыток. */
@Composable
fun ProgressScreen(container: AppContainer, userName: String?, onOpenShop: () -> Unit) {
    val vm: HomeViewModel = viewModel(factory = simpleFactory {
        HomeViewModel(container.profile, container.content, container.attemptLog)
    })
    val state by vm.state.collectAsStateWithLifecycle()
    val wallet by container.economy.wallet.collectAsStateWithLifecycle(initialValue = Wallet())
    val c = SignifyTheme.colors

    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            val s = data.summary
            val chapters = data.modules.filterNot { it.stub }
            val done = chapters.sumOf { it.doneCount }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
            ) {
                Text("Прогресс", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                ProfileCard(
                    name = userName?.takeIf { it.isNotBlank() } ?: "Гость",
                    streakDays = s.streakDays,
                    wallet = wallet,
                    onOpenShop = onOpenShop,
                )
                if (s.totalXp == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Mascot(MascotPose.Sleeping, 120.dp)
                        Spacer(Modifier.width(SignifyTheme.spacing.sm))
                        Text(
                            "Пройди первый уровень, и здесь появится статистика",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
                    Stat(Icons.Filled.EmojiEvents, c.success, "Уровни", done, "", Modifier.weight(1f))
                    Stat(Icons.Filled.Schedule, MaterialTheme.colorScheme.primary, "Сегодня", s.todayMinutes, " мин", Modifier.weight(1f))
                }
                SignifyCard {
                    Text("Дневная цель", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(SignifyTheme.spacing.sm))
                    SignifyProgressBar(data.dailyProgress, color = c.success)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${s.todayMinutes} из ${data.profile.dailyGoal.minutes} минут",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (s.weakSignIds.isNotEmpty()) {
                    SignifyCard {
                        Text("Сложные жесты: ${s.weakSignIds.size}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Скоро здесь появится повторение именно этих жестов.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text("Главы", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = SignifyTheme.spacing.sm))
                data.modules.filterNot { it.stub }.forEach { m ->
                    SignifyCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${m.number}. ${m.title}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (m.stub) StatusBadge("Скоро", MaterialTheme.colorScheme.outline)
                            else Text("${m.doneCount}/${m.lessons.size}", style = MaterialTheme.typography.titleMedium)
                        }
                        if (!m.stub) {
                            Spacer(Modifier.height(SignifyTheme.spacing.sm))
                            SignifyProgressBar(m.progress)
                        }
                    }
                }
                val soon = data.modules.count { it.stub }
                if (soon > 0) {
                    Text(
                        "Ещё $soon ${if (soon % 10 in 2..4 && soon % 100 !in 12..14) "главы" else if (soon % 10 == 1 && soon % 100 != 11) "глава" else "глав"} в работе — они появятся во вкладке «Курс».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(icon: ImageVector, tint: Color, label: String, value: Int, suffix: String, modifier: Modifier = Modifier) {
    SignifyCard(modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $value$suffix" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(tint.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(SignifyTheme.spacing.sm))
            Column {
                AnimatedNumber(value, MaterialTheme.typography.titleLarge, suffix = suffix)
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
