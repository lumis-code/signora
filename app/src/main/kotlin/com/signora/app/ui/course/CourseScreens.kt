package com.signora.app.ui.course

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
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Вкладка «Курс»: список глав. */
@Composable
fun CourseScreen(container: AppContainer, onOpenChapter: (String) -> Unit) {
    val vm = overviewVm(container)
    val state by vm.state.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SignifyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
            ) {
                item {
                    Text("Курс", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text(data.course.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(data.modules, key = { it.id }) { chapter -> ChapterCard(chapter, onOpenChapter) }
            }
        }
    }
}

@Composable
private fun ChapterCard(chapter: ModuleItem, onOpenChapter: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    SignifyCard(
        onClick = if (chapter.stub) null else ({ onOpenChapter(chapter.id) }),
        color = if (chapter.stub) scheme.surfaceContainerLow else scheme.surfaceContainer,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Глава ${chapter.number}, ${chapter.title}" + if (chapter.stub) ", скоро" else ", пройдено ${chapter.doneCount} из ${chapter.lessons.size}"
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).background(if (chapter.stub) scheme.surfaceContainerHighest else scheme.primary, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                Text("${chapter.number}", style = MaterialTheme.typography.titleLarge, color = if (chapter.stub) scheme.onSurfaceVariant else scheme.onPrimary)
            }
            Spacer(Modifier.width(SignifyTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(chapter.title, style = MaterialTheme.typography.titleLarge, color = if (chapter.stub) scheme.onSurfaceVariant else Color.Unspecified)
                Text(chapter.description, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (chapter.stub) StatusBadge("Скоро", scheme.onSurfaceVariant)
            else Icon(Icons.Filled.ChevronRight, null, tint = scheme.primary)
        }
        if (!chapter.stub) {
            Spacer(Modifier.height(SignifyTheme.spacing.md))
            SignifyProgressBar(chapter.progress)
            Spacer(Modifier.height(4.dp))
            Text("${chapter.doneCount} из ${chapter.lessons.size} уровней", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** Страница главы: описание, прогресс и карта уровней. */
@Composable
fun ChapterScreen(container: AppContainer, chapterId: String, onOpenLevel: (String) -> Unit, onBack: () -> Unit) {
    val vm = overviewVm(container)
    val state by vm.state.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = vm::retry) { data ->
            val chapter = data.modules.firstOrNull { it.id == chapterId }
            Column(Modifier.fillMaxSize()) {
                BackBar("Курс", onBack)
                if (chapter == null) {
                    EmptyView("Глава не найдена")
                    return@Column
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = SignifyTheme.spacing.md, end = SignifyTheme.spacing.md, bottom = SignifyTheme.spacing.xl),
                ) {
                    item { ChapterHeader(chapter) }
                    itemsIndexed(chapter.lessons, key = { _, l -> l.id }) { i, level -> LevelNode(i, level, onOpenLevel) }
                }
            }
        }
    }
}

@Composable
private fun ChapterHeader(chapter: ModuleItem) {
    SignifyCard(Modifier.padding(bottom = SignifyTheme.spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Глава ${chapter.number}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(chapter.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(chapter.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Mascot(MascotPose.Hello, 96.dp)
        }
        Spacer(Modifier.height(SignifyTheme.spacing.md))
        SignifyProgressBar(chapter.progress)
        Spacer(Modifier.height(4.dp))
        Text("Пройдено ${chapter.doneCount} из ${chapter.lessons.size} уровней", style = MaterialTheme.typography.bodySmall)
    }
}

/** Узел карты обучения. Узлы идут «змейкой», как тропинка. */
@Composable
private fun LevelNode(index: Int, level: LessonItem, onOpenLevel: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val shift = listOf(0, 56, 84, 56, 0, -56, -84, -56)[index % 8].dp
    val letter = level.title.substringAfterLast(' ')
    val (bg, fg) = when (level.status) {
        LessonStatus.Done -> c.success to Color.White
        LessonStatus.Next, LessonStatus.Available -> scheme.primary to scheme.onPrimary
        LessonStatus.ComingSoon -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    val statusText = when (level.status) {
        LessonStatus.Done -> "пройден"
        LessonStatus.Next -> "следующий"
        LessonStatus.Available -> "доступен"
        LessonStatus.ComingSoon -> "в разработке"
    }
    val pulse = if (level.status == LessonStatus.Next) {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(1f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "s")
    } else null
    Column(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .offset(x = shift)
                .size(76.dp)
                .graphicsLayer { val k = pulse?.value ?: 1f; scaleX = k; scaleY = k }
                .softShadow(CircleShape, if (level.status == LessonStatus.ComingSoon) 0.dp else 6.dp)
                .background(bg, CircleShape)
                .then(if (level.status == LessonStatus.Next) Modifier.border(4.dp, scheme.primaryContainer, CircleShape) else Modifier)
                .clickable(role = Role.Button) { onOpenLevel(level.id) }
                .semantics(mergeDescendants = true) { contentDescription = "Уровень ${index + 1}, ${level.title}, $statusText" },
            contentAlignment = Alignment.Center,
        ) {
            when (level.status) {
                LessonStatus.Done -> Icon(Icons.Filled.Check, null, tint = fg, modifier = Modifier.size(34.dp))
                LessonStatus.ComingSoon -> Icon(Icons.Filled.Lock, null, tint = fg, modifier = Modifier.size(26.dp))
                else -> Text(letter, style = MaterialTheme.typography.headlineMedium, color = fg)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "${index + 1}. ${level.title}",
            style = MaterialTheme.typography.labelLarge,
            color = if (level.status == LessonStatus.ComingSoon) scheme.onSurfaceVariant else scheme.onSurface,
            modifier = Modifier.offset(x = shift),
        )
    }
}

/** Детали уровня: загружаем урок, чтобы знать число заданий. */
class LevelViewModel(private val content: ContentRepository, levelId: String) : ViewModel() {
    private val _lesson = MutableStateFlow<Lesson?>(null)
    val lesson: StateFlow<Lesson?> = _lesson
    val loaded = mutableStateOf(false)

    init {
        viewModelScope.launch {
            _lesson.value = content.lesson(levelId)
            loaded.value = true
        }
    }
}

/** Страница уровня: цель, число заданий, прогресс, кнопка начала. */
@Composable
fun LevelScreen(container: AppContainer, levelId: String, onStart: (String) -> Unit, onBack: () -> Unit) {
    val overview = overviewVm(container)
    val state by overview.state.collectAsStateWithLifecycle()
    val vm: LevelViewModel = viewModel(key = "level-$levelId", factory = simpleFactory { LevelViewModel(container.content, levelId) })
    val lesson by vm.lesson.collectAsStateWithLifecycle()
    ContentWidth {
        StateContent(state, onRetry = overview::retry) { data ->
            val located = data.locate(levelId)
            val chapter = located?.first
            val index = located?.second ?: 0
            val level = chapter?.lessons?.getOrNull(index)
            Column(Modifier.fillMaxSize()) {
                BackBar(chapter?.let { "Глава ${it.number} · ${it.title}" } ?: "Назад", onBack)
                if (level == null) {
                    EmptyView("Уровень не найден")
                    return@Column
                }
                LevelContent(index, level, lesson, vm.loaded.value, onStart)
            }
        }
    }
}

@Composable
private fun LevelContent(index: Int, level: LessonItem, lesson: Lesson?, loaded: Boolean, onStart: (String) -> Unit) {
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
        Text("Уровень ${index + 1}", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Text(level.title, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        when {
            comingSoon -> {
                StatusBadge("В разработке", scheme.onSurfaceVariant)
                Text(
                    "Этот уровень ещё готовим вместе с носителями русского жестового языка. Он откроется, как только будет готов.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant,
                )
            }
            else -> {
                if (done) StatusBadge("Пройден", c.success)
                SignifyCard {
                    level.goal?.let {
                        Text("Цель", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        Text(it, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(SignifyTheme.spacing.md))
                    }
                    Row {
                        InfoCell("Заданий", if (loaded) "${lesson?.exercises?.size ?: 0}" else "…", Modifier.weight(1f))
                        InfoCell("Прогресс", if (done) "100%" else "0%", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(SignifyTheme.spacing.md))
                    SignifyProgressBar(if (done) 1f else 0f, color = c.success)
                }
                if (lesson?.mock == true) StatusBadge("ДЕМО", c.warning)
                PrimaryButton(
                    if (done) "Пройти ещё раз" else "Начать",
                    onClick = { onStart(level.id) },
                    enabled = lesson != null,
                )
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
