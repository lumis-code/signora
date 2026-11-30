package com.signora.app.ui.course

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import com.signora.app.ui.title
import com.signora.app.domain.model.SignLanguages
import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.data.content.ContentRepository
import com.signora.app.domain.model.Lesson
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.EmptyView
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.StateContent
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.home.HomeViewModel
import com.signora.app.ui.home.LessonItem
import com.signora.app.ui.home.LessonStatus
import com.signora.app.ui.home.ModuleItem
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/*
 * Учебная структура: Курс → Глава → Уровень → Урок.
 * Глава 1 «Алфавит»: уровень = буква. Сейчас готов только уровень «Буква А»,
 * остальные честно помечены «В разработке» (материал готовит Акбота с носителем РЖЯ).
 */

@Composable
private fun overviewVm(container: AppContainer): HomeViewModel =
    viewModel(factory = simpleFactory { HomeViewModel(container.profile, container.content, container.attemptLog) })

@Composable
private fun BackBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Вкладка «Курс»: карта обучения по всем главам. */
@Composable
fun CourseScreen(container: AppContainer, onOpenLevel: (String) -> Unit) {
    val vm = overviewVm(container)
    val state by vm.state.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            LearningPath(
                modules = data.modules,
                onOpenLevel = onOpenLevel,
                header = {
                    item(key = "course-title") {
                        Column(Modifier.padding(top = SignifyTheme.spacing.md)) {
                            Text(stringResource(R.string.tab_course), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                            Text((SignLanguages.byId(data.profile.languageCode) ?: SignLanguages.DEFAULT).title(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
            )
        }
    }
}

/** Страница главы: та же карта, только для одной главы. */
@Composable
fun ChapterScreen(container: AppContainer, chapterId: String, onOpenLevel: (String) -> Unit, onBack: () -> Unit) {
    val vm = overviewVm(container)
    val state by vm.state.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            val chapter = data.modules.firstOrNull { it.id == chapterId }
            Column(Modifier.fillMaxSize()) {
                BackBar(stringResource(R.string.tab_course), onBack)
                if (chapter == null) {
                    EmptyView(stringResource(R.string.chapter_not_found))
                    return@Column
                }
                LearningPath(modules = listOf(chapter), onOpenLevel = onOpenLevel)
            }
        }
    }
}

/**
 * Детали уровня: загружаем урок, который откроет главная кнопка, чтобы знать число заданий.
 * У уровня из букв это урок следующей непройденной буквы, у обычного уровня — сам уровень.
 */
class LevelViewModel(private val content: ContentRepository) : ViewModel() {
    private val _lesson = MutableStateFlow<Lesson?>(null)
    val lesson: StateFlow<Lesson?> = _lesson
    val loaded = mutableStateOf(false)
    private var loadedId: String? = null

    fun load(id: String) {
        if (id == loadedId) return
        loadedId = id
        loaded.value = false
        viewModelScope.launch {
            _lesson.value = content.lesson(id)
            loaded.value = true
        }
    }
}

/** Страница уровня: цель, число заданий, прогресс, кнопка начала. */
@Composable
fun LevelScreen(container: AppContainer, levelId: String, onStart: (String) -> Unit, onBack: () -> Unit) {
    val overview = overviewVm(container)
    val state by overview.state.collectAsStateWithLifecycle()
    val vm: LevelViewModel = viewModel(key = "level-$levelId", factory = simpleFactory { LevelViewModel(container.content) })
    val lesson by vm.lesson.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = overview::retry) { data ->
            val located = data.locate(levelId)
            val chapter = located?.first
            val index = located?.second ?: 0
            val level = chapter?.lessons?.getOrNull(index)
            Column(Modifier.fillMaxSize()) {
                BackBar(chapter?.let { stringResource(R.string.chapter_n_title, it.number, it.title) } ?: stringResource(R.string.action_back), onBack)
                if (level == null) {
                    EmptyView(stringResource(R.string.level_not_found))
                    return@Column
                }
                // Главная кнопка уровня из букв открывает следующую непройденную букву.
                val target = level.nextLetter?.lessonId ?: level.id
                LaunchedEffect(target) { vm.load(target) }
                LevelContent(index, level, target, lesson, vm.loaded.value, onStart)
            }
        }
    }
}

@Composable
private fun LevelContent(index: Int, level: LessonItem, target: String, lesson: Lesson?, loaded: Boolean, onStart: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val comingSoon = level.status == LessonStatus.ComingSoon
    val done = level.status == LessonStatus.Done
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
    ) {
        Mascot(
            when {
                comingSoon -> MascotPose.Sleeping
                done -> MascotPose.Cheer
                else -> MascotPose.Hello
            },
            if (comingSoon) 200.dp else 140.dp,
        )
        Text(stringResource(R.string.level_n, index + 1), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Text(level.title, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (level.letters.isNotEmpty()) LettersRow(level, enabled = !comingSoon, onOpen = onStart)
        when {
            comingSoon -> {
                StatusBadge(stringResource(R.string.in_development), scheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.level_preparing),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant,
                )
            }
            else -> {
                if (done) StatusBadge(stringResource(R.string.level_done), c.success)
                SignifyCard {
                    level.goal?.let {
                        Text(stringResource(R.string.level_goal), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        Text(it, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(SignifyTheme.spacing.md))
                    }
                    Row {
                        InfoCell(stringResource(R.string.level_tasks), if (loaded) "${lesson?.exercises?.size ?: 0}" else "…", Modifier.weight(1f))
                        if (level.letters.isNotEmpty()) InfoCell(
                            stringResource(R.string.level_letters_done),
                            stringResource(R.string.n_of_m, level.lettersDone, level.letters.size),
                            Modifier.weight(1f),
                        ) else InfoCell(stringResource(R.string.tab_progress), stringResource(R.string.percent, if (done) 100 else 0), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(SignifyTheme.spacing.md))
                    val share = when {
                        done -> 1f
                        level.letters.isNotEmpty() -> level.lettersDone.toFloat() / level.letters.size
                        else -> 0f
                    }
                    SignifyProgressBar(share, color = c.success)
                }
                if (lesson?.mock == true && !lesson.scaffold) StatusBadge(stringResource(R.string.demo), c.warning)
                if (level.partial) {
                    Text(
                        stringResource(R.string.level_partial_note),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = scheme.onSurfaceVariant,
                    )
                }
                val next = level.nextLetter
                PrimaryButton(
                    when {
                        done -> stringResource(R.string.level_again)
                        next != null && level.lettersDone > 0 -> stringResource(R.string.level_continue_letter, next.char)
                        else -> stringResource(R.string.level_start)
                    },
                    onClick = { onStart(target) },
                    enabled = lesson != null,
                )
                if (level.letters.size > 1) {
                    Text(
                        stringResource(R.string.level_pick_letter),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (done) {
                    Text(
                        stringResource(R.string.level_replay_no_xp),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Буквы уровня. Каждую можно открыть отдельно. Два разных признака не смешиваем:
 * пройдена ли буква (бейдж) и есть ли для неё видео носителя (подпись снизу).
 */
@Composable
private fun LettersRow(level: LessonItem, enabled: Boolean, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        level.letters.forEach { l ->
            val doneText = stringResource(if (l.completed) R.string.letter_done else R.string.letter_not_done)
            val materialText = stringResource(if (l.ready) R.string.letter_material_ready else R.string.letter_material_soon)
            val doneCd = stringResource(if (l.completed) R.string.letter_done_cd else R.string.letter_not_done_cd)
            val cd = stringResource(R.string.letter_tile_cd, l.char, doneCd, materialText)
            val open = enabled && l.lessonId.isNotEmpty()
            Column(
                Modifier
                    .width(96.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = open, role = Role.Button) { onOpen(l.lessonId) }
                    .padding(vertical = 4.dp)
                    .semantics(mergeDescendants = true) { contentDescription = cd },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(64.dp).background(
                        when {
                            l.completed -> c.success.copy(alpha = 0.18f)
                            open -> scheme.primaryContainer
                            else -> scheme.surfaceContainerHighest
                        },
                        MaterialTheme.shapes.medium,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l.char, style = MaterialTheme.typography.headlineMedium, color = if (open) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                StatusBadge(doneText, if (l.completed) c.success else scheme.onSurfaceVariant)
                Text(materialText, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
}
