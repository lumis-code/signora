package com.signora.app.ui.lesson

import com.signora.app.ui.lesson.exercise.MatchPairsExercise
import com.signora.app.ui.lesson.exercise.TrueFalseExercise
import com.signora.app.ui.lesson.exercise.QuickRoundExercise
import com.signora.app.ui.lesson.exercise.WordIntroExercise
import com.signora.app.ui.lesson.exercise.MaterialPendingExercise
import com.signora.app.ui.lesson.exercise.LetterIntroExercise
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.createSavedStateHandle
import androidx.compose.runtime.LaunchedEffect
import com.signora.app.ui.achievements.AchievementInlineCard
import com.signora.app.R
import androidx.compose.ui.res.stringResource
import com.signora.app.ui.theme.SignifyMotion
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.session.Grade
import com.signora.app.domain.session.ReplayXp
import com.signora.app.recognition.RecognizerProvider
import com.signora.app.recognition.SignCheck
import androidx.compose.foundation.shape.CornerSize
import com.signora.app.ui.designsystem.Sticker
import com.signora.app.ui.designsystem.popIn
import com.signora.app.ui.designsystem.slapIn
import com.signora.app.ui.designsystem.RoundIconButton
import com.signora.app.ui.designsystem.AnimatedNumber
import com.signora.app.ui.designsystem.Confetti
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.SignifyDialog
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.EmptyView
import com.signora.app.ui.designsystem.LoadingView
import com.signora.app.ui.designsystem.MockBadge
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.lesson.exercise.ChooseSignExercise
import com.signora.app.ui.lesson.exercise.ConversationExercise
import com.signora.app.ui.lesson.exercise.PracticeExercise
import com.signora.app.ui.lesson.exercise.RecallExercise
import com.signora.app.ui.lesson.exercise.RecognizeExercise
import com.signora.app.ui.lesson.exercise.WatchLearnExercise
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.domain.session.Answer
import com.signora.app.domain.plan.ChapterGate
import com.signora.app.ui.designsystem.StatusBadge

@Composable
fun LessonScreen(
    container: AppContainer,
    lessonId: String,
    onClose: () -> Unit,
    /** Открыть другой урок вместо этого (экран «Новая глава открыта!» → первый уровень главы 2). */
    onOpenLesson: (String) -> Unit = {},
) {
    val appContext = LocalContext.current.applicationContext
    val vm: LessonViewModel = viewModel(
        key = "lesson-$lessonId",
        // SavedStateHandle хранит зерно порядка вопросов: поворот экрана и возврат его не меняют.
        factory = viewModelFactory {
            initializer {
                LessonViewModel(
                    lessonId, container.content, container.attemptLog,
                    SignCheck(
                        RecognizerProvider.create(appContext),
                        modelUnavailable = RecognizerProvider::modelUnavailable,
                        release = RecognizerProvider::release,
                    ),
                    container.achievements,
                    savedState = createSavedStateHandle(),
                )
            }
        },
    )
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirmExit by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = ui is LessonUi.Playing) { confirmExit = true }

    if (confirmExit) {
        SignifyDialog(
            title = stringResource(R.string.lesson_exit_title),
            text = stringResource(R.string.lesson_exit_text),
            confirm = stringResource(R.string.action_sign_out),
            // Сначала убираем диалог, потом закрываем экран. Иначе диалог с затемнением
            // оставался поверх уходящего урока до конца анимации — экран «замирал».
            onConfirm = { confirmExit = false; onClose() },
            dismiss = stringResource(R.string.lesson_continue),
            onDismiss = { confirmExit = false },
            pose = MascotPose.Sad,
        )
    }

    ContentWidth {
        when (val state = ui) {
            LessonUi.Loading -> LoadingView()
            is LessonUi.NotFound -> Column(Modifier.fillMaxSize()) {
                EmptyView(stringResource(R.string.lesson_soon, state.lessonId), Modifier.weight(1f))
                PrimaryButton(stringResource(R.string.action_back), onClose, Modifier.padding(SignifyTheme.spacing.md))
            }
            is LessonUi.Playing -> Playing(state, vm, onExit = { confirmExit = true })
            is LessonUi.Finished -> {
                // Новые достижения показаны плашками на итоге — отмечаем их как показанные.
                LaunchedEffect(state.newAchievements) {
                    if (state.newAchievements.isNotEmpty()) vm.achievementsShown(state.newAchievements.map { it.id })
                }
                var showUnlocked by rememberSaveable { mutableStateOf(false) }
                if (showUnlocked) {
                    ChapterUnlockedScreen(
                        onLearnWord = { onOpenLesson(ChapterGate.WORDS_FIRST_LEVEL) },
                        onContinueLetters = onClose,
                    )
                } else {
                    // Глава 2 только что открылась: после итога — экран «Новая глава открыта!».
                    ResultScreen(state, onReview = vm::reviewMistakes, onClose = { if (state.chapterUnlocked) showUnlocked = true else onClose() })
                }
            }
        }
    }
}

@Composable
private fun Playing(state: LessonUi.Playing, vm: LessonViewModel, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SignifyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(Icons.Filled.Close, stringResource(R.string.lesson_exit_cd), onExit)
            SignifyProgressBar(
                (state.done + if (state.grade != null && !state.retryRound) 1 else 0).toFloat() / state.total,
                Modifier.weight(1f).padding(horizontal = SignifyTheme.spacing.sm),
                height = 14.dp,
            )
            if (state.lesson.mock) MockBadge()
        }
        state.stage?.let { StageHeader(it, state.level, Modifier.padding(horizontal = SignifyTheme.spacing.md)) }
        if (state.retryRound) {
            Text(
                stringResource(R.string.lesson_fixing),
                style = MaterialTheme.typography.labelLarge,
                color = SignifyTheme.colors.warning,
                modifier = Modifier.padding(horizontal = SignifyTheme.spacing.md),
            )
        }
        // Анимация между заданиями. ВАЖНО: в каждом слоте рисуем СВОЁ задание (shown),
        // а не текущее state. Иначе во время перехода экран с камерой появлялся дважды,
        // две копии камеры мешали друг другу и превью оставалось чёрным (баг 0.2.0).
        AnimatedContent(
            targetState = state,
            contentKey = { it.step },
            transitionSpec = { fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(SignifyMotion.QUICK_MS)) },
            label = "exercise",
            modifier = Modifier.weight(1f),
        ) { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.md),
            ) {
                ExerciseContent(shown, vm)
                Spacer(Modifier.height(SignifyTheme.spacing.xl))
            }
        }
        // Пока панель уезжает вниз, показываем в ней прошлый ответ. Раньше она в этот момент
        // становилась пустой и «схлопывалась» рывком.
        var shownFeedback by remember { mutableStateOf<Pair<Exercise, Grade>?>(null) }
        state.grade?.let { shownFeedback = state.exercise to it }
        AnimatedVisibility(
            visible = state.grade != null,
            // Панель «выпрыгивает» с пружинкой (дизайн A+C).
            enter = slideInVertically(spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(SignifyMotion.QUICK_MS)),
            exit = slideOutVertically(tween(SignifyMotion.QUICK_MS)) { it } + fadeOut(tween(SignifyMotion.QUICK_MS)),
        ) {
            shownFeedback?.let { (ex, g) -> Feedback(ex, g, onContinue = vm::next, onRetry = if (state.canRetry) vm::retryPractice else null) }
        }
    }
}

@Composable
private fun ExerciseContent(state: LessonUi.Playing, vm: LessonViewModel) {
    val revealed = state.grade != null
    val mock = state.lesson.mock
    when (val ex = state.exercise) {
        is Exercise.WatchLearn -> WatchLearnExercise(ex, mock, revealed, vm::answer)
        is Exercise.Recognize -> {
            var picked by remember(state.step) { mutableStateOf<String?>(null) }
            RecognizeExercise(ex, picked, revealed, mock) { option ->
                picked = option
                vm.answer(Answer.Option(option))
            }
        }
        is Exercise.ChooseSign -> ChooseSignExercise(ex, mock, revealed, vm::answer)
        is Exercise.Recall -> RecallExercise(ex, mock, revealed, vm::answer)
        is Exercise.LetterIntro -> LetterIntroExercise(ex) { vm.answer(Answer.Acknowledge) }
        is Exercise.WordIntro -> WordIntroExercise(ex) { vm.answer(Answer.Acknowledge) }
        is Exercise.MaterialPending -> MaterialPendingExercise(ex) { vm.answer(Answer.Acknowledge) }
        is Exercise.Practice -> PracticeExercise(
            exercise = ex, mock = mock, revealed = revealed, checking = state.checking,
            aiCheck = state.aiCheck, onPracticed = vm::practiced,
            onStart = vm::startCheck, onSkip = vm::skipCheck, onFrame = vm::onFrame,
        )
        is Exercise.Conversation -> ConversationExercise(ex, mock, revealed, vm::answer)
        is Exercise.MatchPairs -> MatchPairsExercise(ex, mock, revealed, vm::answer)
        is Exercise.TrueFalse -> TrueFalseExercise(ex, mock, revealed, vm::answer)
        is Exercise.QuickRound -> QuickRoundExercise(ex, mock, revealed, vm::answer)
    }
}

/** Панель после ответа: верно/неверно, правильный ответ, объяснение. */
@Composable
private fun Feedback(exercise: Exercise, grade: Grade, onContinue: () -> Unit, onRetry: (() -> Unit)? = null) {
    val colors = SignifyTheme.colors
    val (title, icon, container, content) = when {
        !exercise.graded -> Quad(stringResource(R.string.fb_remembered), Icons.Filled.Check, colors.successContainer, colors.onSuccessContainer)
        grade.skipped -> Quad(stringResource(R.string.fb_skipped), Icons.Filled.SkipNext, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        grade.unchecked -> Quad(stringResource(R.string.fb_practice_counted), Icons.Filled.Check, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        grade.correct && grade.fixedMistakes > 0 -> Quad(stringResource(R.string.fb_dialog_done), Icons.Filled.Check, colors.successContainer, colors.onSuccessContainer)
        grade.correct -> Quad(stringResource(R.string.fb_correct), Icons.Filled.Check, colors.successContainer, colors.onSuccessContainer)
        else -> Quad(stringResource(R.string.fb_wrong), Icons.Filled.Close, colors.errorContainer, colors.onErrorContainer)
    }
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(SignifyTheme.spacing.md).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val good = grade.correct || grade.skipped || !exercise.graded
                // Значок ✓ / ✕ в кружке: ответ виден не только по цвету панели.
                Box(
                    Modifier.size(44.dp).popIn().background(if (good) colors.success else MaterialTheme.colorScheme.error, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = if (good) colors.onSuccess else MaterialTheme.colorScheme.onError, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(SignifyTheme.spacing.sm + 4.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                // Барс реагирует на ответ: «упс» при ошибке, скрестил лапы при пропуске.
                val pose = when {
                    grade.skipped -> MascotPose.Judging
                    exercise.graded && !grade.correct -> MascotPose.Oops
                    else -> null
                }
                if (pose != null) Mascot(pose, 64.dp, Modifier.popIn(), animated = false)
            }
            if (exercise.graded && !grade.correct && !grade.skipped && grade.correctAnswer != null) {
                Text(stringResource(R.string.fb_right_answer, grade.correctAnswer), style = MaterialTheme.typography.titleMedium)
            }
            // Подсказка распознавателя после неудачи: что поправить («Руку почти не видно…»).
            if (!grade.correct && !grade.skipped) grade.hints.forEach { Text(it, style = MaterialTheme.typography.titleSmall) }
            if (exercise.graded && !grade.correct && !grade.skipped) {
                Text(stringResource(R.string.fb_back_later))
            }
            if (grade.correct && grade.fixedMistakes > 0) {
                Text(stringResource(R.string.fb_dialog_fixed, grade.fixedMistakes))
            }
            if (grade.aiChecked && grade.correct) Text(stringResource(R.string.fb_ai_checked))
            if (grade.unchecked) {
                Text(stringResource(R.string.fb_unchecked))
            } else if (exercise.graded) {
                exercise.explanation?.let { Text(it) }
            }
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            val good = grade.correct || grade.skipped || !exercise.graded
            PrimaryButton(
                stringResource(R.string.action_continue),
                onContinue,
                containerColor = if (good) colors.success else MaterialTheme.colorScheme.error,
                contentColor = if (good) colors.onSuccess else MaterialTheme.colorScheme.onError,
            )
            // Камера не засчитала жест: можно сразу попробовать ещё раз.
            onRetry?.let {
                Spacer(Modifier.height(SignifyTheme.spacing.xs))
                SecondaryButton(stringResource(R.string.practice_retry), it)
            }
        }
    }
}

/**
 * Барс на итоге урока: при любом исходе радуется (Cheer), и без ошибок, и с ошибками.
 * Решение 2026-12-20: картинка MindBlown с паром из ушей выглядела злой, поэтому для урока без ошибок её не показываем.
 */
@Suppress("UNUSED_PARAMETER")
internal fun resultMascotPose(graded: Int, mistakes: Int): MascotPose = MascotPose.Cheer

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun ResultScreen(state: LessonUi.Finished, onReview: () -> Unit, onClose: () -> Unit) {
    val r = state.result
    val level = if (state.isReview) null else state.lesson.level
    val vocab = if (state.isReview) null else state.lesson.vocabulary
    val minutes = ((r.finishedAtMs - r.startedAtMs) / 60_000).coerceAtLeast(1)
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
    ) {
        Spacer(Modifier.height(SignifyTheme.spacing.md))
        Mascot(resultMascotPose(r.graded, r.mistakes.size), 200.dp)
        Text(
            when {
                state.isReview -> stringResource(R.string.result_review_done)
                level != null -> stringResource(R.string.result_level_n_done, level.number)
                vocab != null -> stringResource(R.string.result_level_n_done, vocab.number)
                else -> stringResource(R.string.result_level_done)
            },
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            level?.letters?.joinToString(" · ") { it.char } ?: state.lesson.title,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = if (level != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        )
        // «+20 XP» выпрыгивает с отскоком, когда награда посчитана (повторы дают меньше).
        state.award?.let { award ->
            Text(
                stringResource(R.string.result_xp_value, award.xp),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.popIn(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
            // Точность — только если были проверенные ответы (иначе «100%» ничего не значит).
            if (r.graded > 0) Stat(stringResource(R.string.result_accuracy), stringResource(R.string.percent, (r.accuracy * 100).toInt()), Modifier.weight(1f))
            Stat(stringResource(R.string.result_time), stringResource(R.string.minutes_short, minutes.toInt()), Modifier.weight(1f))
        }
        when (state.award?.kind) {
            ReplayXp.Kind.Replay -> Text(
                stringResource(R.string.result_replay_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            ReplayXp.Kind.First -> if (state.xpMultiplier > 1) {
                StatusBadge(stringResource(R.string.result_xp_bonus, state.xpMultiplier), SignifyTheme.colors.warning)
            }
            else -> Unit
        }
        // Буквы уровня, пройденного впервые, «шлёпаются» стикерами в альбом.
        if (level != null && state.award?.kind == ReplayXp.Kind.First && level.letters.isNotEmpty()) {
            Text(stringResource(R.string.stickers_new), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md)) {
                level.letters.forEachIndexed { i, l ->
                    Sticker(l.char, (level.number - 1) * 3 + i, 64.dp, Modifier.slapIn(250 * i))
                }
            }
        }
        // Итоги урока: с первого раза, исправленные ошибки, тренировка и строки по буквам.
        LessonStatsCard(
            r,
            state.award?.let { stringResource(R.string.result_xp_value, it.xp) } ?: "…",
            newGestures = vocab?.words?.count { it.isNew }?.takeIf { vocab.words.isNotEmpty() },
            gestureCheckNote = vocab != null && r.graded == 0,
        )
        state.newAchievements.forEach { AchievementInlineCard(it) }
        if (r.newSignIds.isNotEmpty()) {
            Text(stringResource(R.string.result_new_signs, r.newSignIds.size), style = MaterialTheme.typography.titleMedium)
        }
        if (r.mistakes.isNotEmpty()) {
            SectionCard {
                // Барс с поднятым пальцем: совет повторить ошибки.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.result_mistakes, r.mistakes.size), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.result_review_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Mascot(MascotPose.Finger, 72.dp, animated = false)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(stringResource(R.string.action_continue), onClose)
        if (r.mistakes.isNotEmpty()) SecondaryButton(stringResource(R.string.result_review), onReview)
    }
    Confetti()
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    SignifyCard(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

