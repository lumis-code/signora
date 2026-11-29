package com.signora.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.signora.app.AppContainer
import com.signora.app.BuildConfigInfo
import com.signora.app.data.auth.LocalAuthRepository
import com.signora.app.data.auth.User
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.UserProfile
import com.signora.app.ui.designsystem.BrandLogo
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.EmptyView
import com.signora.app.ui.designsystem.LoadingView
import com.signora.app.ui.designsystem.MockBadge
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.OptionState
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/** Настройки: тема, дневная цель, аккаунт, демо заданий, о приложении. */
@Composable
fun SettingsScreen(
    container: AppContainer,
    user: User?,
    onOpenDemo: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    val mode by container.settings.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    val profile by container.profile.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val scope = rememberCoroutineScope()
    val guest = user == null || user.email == LocalAuthRepository.GUEST_EMAIL

    ContentWidth {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
        ) {
            Text("Настройки", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })

            Section("Тема")
            ThemeMode.entries.forEach { m ->
                OptionCard(
                    title = m.title,
                    icon = when (m) {
                        ThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                        ThemeMode.LIGHT -> Icons.Filled.LightMode
                        ThemeMode.DARK -> Icons.Filled.DarkMode
                    },
                    state = if (m == mode) OptionState.Selected else OptionState.Idle,
                    onClick = { scope.launch { container.settings.setThemeMode(m) } },
                )
            }

            Section("Сколько заниматься в день")
            DailyGoal.entries.forEach { g ->
                OptionCard(
                    title = g.title,
                    icon = Icons.Filled.AccessTime,
                    state = if (g == profile.dailyGoal) OptionState.Selected else OptionState.Idle,
                    onClick = { scope.launch { container.profile.update { it.copy(dailyGoal = g) } } },
                )
            }

            Section("Аккаунт")
            SignifyCard {
                Text(if (guest) "Гость" else user?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (guest) "Прогресс хранится только на этом телефоне" else user?.email.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                if (guest) SecondaryButton("Создать аккаунт", onSignIn)
                else QuietButton("Выйти", onSignOut)
            }

            Section("Для показа")
            SignifyCard(onClick = onOpenDemo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Science, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.padding(start = SignifyTheme.spacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text("Демо заданий", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Все 6 типов заданий на демонстрационных данных",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MockBadge()
                    Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                }
            }

            Section("О приложении")
            SignifyCard {
                BrandLogo(height = 30.dp)
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                Text("Версия ${BuildConfigInfo.versionName(container)}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Шрифт Nunito — SIL Open Font License 1.1. Видео камеры обрабатывается только на телефоне.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(SignifyTheme.spacing.lg))
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = SignifyTheme.spacing.md, bottom = 2.dp),
    )
}

/** Демо-уроки со всеми типами заданий (MOCK DATA). Не входят в курс. */
@Composable
fun DemoLessonsScreen(container: AppContainer, onOpenLesson: (String) -> Unit, onBack: () -> Unit) {
    val lessons by produceState<List<Lesson>?>(null) {
        val course = container.content.course("rsl")
        value = course?.demoLessonIds.orEmpty().mapNotNull { container.content.lesson(it) }
    }
    ContentWidth {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
                Text("Демо заданий", style = MaterialTheme.typography.titleLarge)
            }
            val list = lessons
            when {
                list == null -> LoadingView()
                list.isEmpty() -> EmptyView("Демо-уроков нет")
                else -> LazyColumn(
                    contentPadding = PaddingValues(SignifyTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
                ) {
                    item {
                        Text(
                            "Демонстрационные уроки: показывают все типы заданий. Жесты в них не настоящие, видео пока нет.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(list, key = { it.id }) { l ->
                        SignifyCard(onClick = { onOpenLesson(l.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(l.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        l.exercises.map { it.type }.distinct().joinToString(" · ") { typeName(it) },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                MockBadge()
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun typeName(type: String) = when (type) {
    "watch_learn" -> "новый жест"
    "recognize" -> "узнай"
    "choose_sign" -> "выбери жест"
    "recall" -> "вспомни"
    "practice" -> "камера"
    "conversation" -> "диалог"
    else -> type
}
