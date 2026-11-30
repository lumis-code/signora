package com.signora.app.ui.settings

import com.signora.app.ui.onboarding.SignLanguageCard
import com.signora.app.domain.model.SignLanguages
import com.signora.app.domain.locale.AppLocale
import androidx.compose.material.icons.filled.Language
import androidx.compose.runtime.remember
import com.signora.app.ui.title
import com.signora.app.R
import androidx.compose.ui.res.stringResource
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
            Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })

            // Два независимых выбора: язык интерфейса и изучаемый жестовый язык.
            Section(stringResource(R.string.settings_app_language))
            val currentLocale by container.appLocale.locale.collectAsStateWithLifecycle()
            AppLocale.supported.forEach { locale ->
                OptionCard(
                    title = locale.nativeName,
                    icon = Icons.Filled.Language,
                    state = if (locale == currentLocale) OptionState.Selected else OptionState.Idle,
                    onClick = { container.appLocale.set(locale) },
                )
            }

            Section(stringResource(R.string.settings_learning_language))
            SignLanguages.all.forEach { language ->
                SignLanguageCard(language, selected = profile.languageCode == language.id) {
                    if (language.available) scope.launch { container.profile.update { it.copy(languageCode = language.id) } }
                }
            }
            Text(
                stringResource(R.string.settings_learning_language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section(stringResource(R.string.settings_theme))
            ThemeMode.entries.forEach { m ->
                OptionCard(
                    title = m.title(),
                    icon = when (m) {
                        ThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                        ThemeMode.LIGHT -> Icons.Filled.LightMode
                        ThemeMode.DARK -> Icons.Filled.DarkMode
                    },
                    state = if (m == mode) OptionState.Selected else OptionState.Idle,
                    onClick = { scope.launch { container.settings.setThemeMode(m) } },
                )
            }

            Section(stringResource(R.string.settings_daily))
            DailyGoal.entries.forEach { g ->
                OptionCard(
                    title = g.title(),
                    icon = Icons.Filled.AccessTime,
                    state = if (g == profile.dailyGoal) OptionState.Selected else OptionState.Idle,
                    onClick = { scope.launch { container.profile.update { it.copy(dailyGoal = g) } } },
                )
            }

            Section(stringResource(R.string.settings_account))
            SignifyCard {
                Text(if (guest) stringResource(R.string.guest) else user?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (guest) stringResource(R.string.settings_guest_note) else user?.email.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                if (guest) SecondaryButton(stringResource(R.string.settings_create_account), onSignIn)
                else QuietButton(stringResource(R.string.action_sign_out), onSignOut)
            }

            Section(stringResource(R.string.settings_demo_section))
            SignifyCard(onClick = onOpenDemo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Science, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.padding(start = SignifyTheme.spacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_demo), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.settings_demo_sub),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MockBadge()
                    Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                }
            }

            Section(stringResource(R.string.settings_about))
            SignifyCard {
                BrandLogo(height = 30.dp)
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                Text(stringResource(R.string.settings_version, BuildConfigInfo.versionName(container)), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.settings_about_text),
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
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                Text(stringResource(R.string.settings_demo), style = MaterialTheme.typography.titleLarge)
            }
            val list = lessons
            when {
                list == null -> LoadingView()
                list.isEmpty() -> EmptyView(stringResource(R.string.demo_none))
                else -> LazyColumn(
                    contentPadding = PaddingValues(SignifyTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
                ) {
                    item {
                        Text(
                            stringResource(R.string.demo_note),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(list, key = { it.id }) { l ->
                        SignifyCard(onClick = { onOpenLesson(l.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(l.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        l.exercises.map { it.type }.distinct().map { typeName(it) }.joinToString(" · "),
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

@Composable
private fun typeName(type: String) = when (type) {
    "watch_learn" -> stringResource(R.string.type_watch_learn)
    "recognize" -> stringResource(R.string.type_recognize)
    "choose_sign" -> stringResource(R.string.type_choose_sign)
    "recall" -> stringResource(R.string.type_recall)
    "practice" -> stringResource(R.string.type_practice)
    "conversation" -> stringResource(R.string.type_conversation)
    else -> type
}
