package com.signora.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.data.auth.LocalAuthRepository
import com.signora.app.data.auth.User
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.home.HomeViewModel
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignoraTheme

@Composable
fun ProgressScreen(container: AppContainer, user: User?, onSignOut: () -> Unit) {
    // Те же данные, что на главной (один источник: журнал попыток + курс + профиль).
    val vm: HomeViewModel = viewModel(factory = simpleFactory {
        HomeViewModel(container.profile, container.content, container.attemptLog)
    })
    val state by vm.state.collectAsStateWithLifecycle()

    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            val s = data.summary
            val modules = data.modules.filterNot { it.stub }
            val done = modules.sumOf { it.doneCount }
            val total = modules.sumOf { it.lessons.size }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignoraTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.md),
            ) {
                Text("Твой прогресс", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.sm)) {
                    Stat("Опыт", "${s.totalXp} XP", Modifier.weight(1f))
                    Stat("Серия", "${s.streakDays} дн.", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SignoraTheme.spacing.sm)) {
                    Stat("Уроки", "$done из $total", Modifier.weight(1f))
                    Stat("Сегодня", "${s.todayMinutes} из ${data.profile.dailyGoal.minutes} мин", Modifier.weight(1f))
                }
                if (s.weakSignIds.isNotEmpty()) {
                    SectionCard {
                        Text("Сложные жесты: ${s.weakSignIds.size}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Скоро здесь появится повторение именно этих жестов.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                data.modules.forEach { module ->
                    SectionCard {
                        Text(module.title, style = MaterialTheme.typography.titleMedium)
                        if (module.stub) {
                            Text("Скоро", color = MaterialTheme.colorScheme.outline)
                        } else {
                            Spacer(Modifier.height(SignoraTheme.spacing.sm))
                            LinearProgressIndicator(progress = { module.progress }, modifier = Modifier.fillMaxWidth())
                            Text("${module.doneCount} из ${module.lessons.size}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                SectionCard {
                    Text("Профиль", style = MaterialTheme.typography.titleMedium)
                    Text("Цель: ${data.profile.goal?.title ?: "не выбрана"}")
                    Text("Каждый день: ${data.profile.dailyGoal.title}")
                    Text(
                        "Напоминание: " + (data.profile.reminder?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "выключено"),
                    )
                    Text("Аккаунт: ${accountLabel(user)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SecondaryButton("Выйти", onSignOut)
            }
        }
    }
}

private fun accountLabel(user: User?): String = when {
    user == null -> "не создан"
    user.email == LocalAuthRepository.GUEST_EMAIL -> "гость (прогресс только на этом телефоне)"
    else -> user.name
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

