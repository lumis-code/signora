package com.signora.app.ui.lesson.exercise

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import com.signora.app.ui.designsystem.optionStateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.signora.app.ui.designsystem.MockBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.session.Answer
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.OptionState
import com.signora.app.ui.designsystem.SignVideo
import com.signora.app.ui.theme.SignifyTheme
import kotlinx.coroutines.delay

/*
 * Глава из слов: задания «Соедини пары», «Верно или нет», «Быстрый раунд».
 * Проверка ответа — в domain (Grader). Пока видео нет — серый блок и подсказка с ответом,
 * как в алфавите: без видео ответ можно только угадать.
 */

@Composable
private fun QuizTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

private fun placeholder(video: String) = video == LetterMaterials.PLACEHOLDER

/**
 * «Соедини пары»: строки «видео — слово» одной высоты. Тап по видео, потом по слову (или наоборот).
 * Верная пара становится зелёной и блокируется; неверная на миг краснеет, считается ошибкой,
 * и можно сразу пробовать снова (плитки не блокируются).
 */
@Composable
fun MatchPairsExercise(exercise: Exercise.MatchPairs, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    // Ход задания переживает поворот экрана и возврат в приложение.
    val matched = rememberSaveable(exercise, saver = StringListSaver) { mutableStateListOf<String>() }
    val wrong = rememberSaveable(exercise, saver = StringListSaver) { mutableStateListOf<String>() }
    var video by rememberSaveable(exercise) { mutableStateOf<String?>(null) }
    var word by rememberSaveable(exercise) { mutableStateOf<String?>(null) }
    var flash by remember(exercise) { mutableStateOf<Pair<String, String>?>(null) }

    // Неверная пара подсвечивается красным ненадолго.
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(MATCH_FLASH_MS)
            flash = null
        }
    }

    fun tryPair() {
        val v = video ?: return
        val w = word ?: return
        val pair = exercise.pairs.first { it.itemId == v }
        if (pair.word == w) matched += v else {
            wrong += v
            exercise.pairs.firstOrNull { it.word == w }?.let { wrong += it.itemId }
            flash = v to w
        }
        video = null
        word = null
        if (matched.size == exercise.pairs.size) onAnswer(Answer.Items(wrong.distinct()))
    }

    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        QuizTitle(stringResource(R.string.ex_match_title))
        Text(stringResource(R.string.ex_match_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(SignifyTheme.spacing.xs))
        exercise.pairs.forEachIndexed { i, p ->
            val w = exercise.words.getOrNull(i)
            Row(
                Modifier.fillMaxWidth().height(MATCH_ROW_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
            ) {
                val videoDone = revealed || p.itemId in matched
                MatchTile(
                    state = when {
                        videoDone -> OptionState.Correct
                        flash?.first == p.itemId -> OptionState.Wrong
                        video == p.itemId -> OptionState.Selected
                        else -> OptionState.Idle
                    },
                    description = stringResource(R.string.video_cd, stringResource(R.string.ex_option_n, i + 1)),
                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("match_video_${p.itemId}"),
                    onClick = {
                        if (videoDone) return@MatchTile
                        flash = null
                        video = p.itemId
                        tryPair()
                    },
                ) { tint ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary) }
                        if (placeholder(p.video)) {
                            Spacer(Modifier.height(SignifyTheme.spacing.xs))
                            Text(
                                stringResource(R.string.ex_match_video_hint, p.word),
                                style = MaterialTheme.typography.labelLarge,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (mock) MockBadge()
                    }
                }
                if (w != null) {
                    val owner = exercise.pairs.firstOrNull { it.word == w }?.itemId
                    val wordDone = revealed || owner in matched
                    MatchTile(
                        state = when {
                            wordDone -> OptionState.Correct
                            flash?.second == w -> OptionState.Wrong
                            word == w -> OptionState.Selected
                            else -> OptionState.Idle
                        },
                        description = w,
                        modifier = Modifier.weight(1f).fillMaxHeight().testTag("match_word_$w"),
                        onClick = {
                            if (wordDone) return@MatchTile
                            flash = null
                            word = w
                            tryPair()
                        },
                    ) { tint ->
                        Text(
                            w,
                            style = MaterialTheme.typography.titleLarge,
                            color = tint,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = SignifyTheme.spacing.sm),
                        )
                    }
                }
            }
        }
    }
}

/** Плитка «Соедини пары»: рамка и фон по состоянию, галочка у верной пары. */
@Composable
private fun MatchTile(
    state: OptionState,
    description: String,
    modifier: Modifier,
    onClick: () -> Unit,
    content: @Composable (tint: Color) -> Unit,
) {
    val c = SignifyTheme.colors
    val scheme = MaterialTheme.colorScheme
    val border by animateColorAsState(
        when (state) {
            // Дизайн A+C: выбранное — тёмная рамка, рамка покоя 3:1.
            OptionState.Selected -> scheme.onSurface
            OptionState.Correct -> c.success
            OptionState.Wrong -> scheme.error
            else -> scheme.outline
        },
        label = "matchBorder",
    )
    val container by animateColorAsState(
        when (state) {
            OptionState.Selected -> scheme.primaryContainer
            OptionState.Correct -> c.successContainer
            OptionState.Wrong -> c.errorContainer
            else -> c.illustrationBackdrop
        },
        label = "matchContainer",
    )
    // Неверная пара мигает красным — TalkBack слышит это словами.
    val stateText = optionStateDescription(state, wrong = stringResource(R.string.match_pair_wrong))
    val tint = when (state) {
        OptionState.Correct -> c.onSuccessContainer
        OptionState.Selected -> scheme.onPrimaryContainer
        else -> scheme.onSurface
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        border = BorderStroke(if (state == OptionState.Idle) 2.dp else 3.dp, border),
        modifier = modifier
            .selectable(
                selected = state == OptionState.Selected || state == OptionState.Correct,
                enabled = state != OptionState.Correct,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                if (stateText != null) stateDescription = stateText
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            content(tint)
            if (state == OptionState.Correct) {
                Icon(
                    Icons.Filled.CheckCircle, null, tint = c.success,
                    modifier = Modifier.align(Alignment.TopEnd).padding(SignifyTheme.spacing.xs).size(20.dp),
                )
            }
        }
    }
}

/** Список строк в состоянии экрана, который сохраняется при повороте (rememberSaveable). */
private val StringListSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

private val MATCH_ROW_HEIGHT = 104.dp
private const val MATCH_FLASH_MS = 700L

/** «Верно или нет»: видео жеста и слово рядом. */
@Composable
fun TrueFalseExercise(exercise: Exercise.TrueFalse, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var picked by rememberSaveable(exercise) { mutableStateOf<Boolean?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        QuizTitle(stringResource(R.string.ex_true_false_title, exercise.shown))
        SignVideo(
            exercise.video, stringResource(R.string.ex_riddle), mock = mock,
            noVideoHint = stringResource(R.string.ex_hint_answer, exercise.answer),
        )
        Spacer(Modifier.height(SignifyTheme.spacing.xs))
        listOf(true to stringResource(R.string.ex_yes), false to stringResource(R.string.ex_no)).forEach { (value, label) ->
            OptionCard(
                title = label,
                state = when {
                    !revealed -> if (picked == value) OptionState.Selected else OptionState.Idle
                    value == exercise.isMatch -> OptionState.Correct
                    value == picked -> OptionState.Wrong
                    else -> OptionState.Disabled
                },
                onClick = {
                    if (revealed) return@OptionCard
                    picked = value
                    onAnswer(Answer.YesNo(value))
                },
            )
        }
    }
}

/** «Быстрый раунд»: видео подряд, на каждое — слово из двух. Ответ — после последнего видео. */
@Composable
fun QuickRoundExercise(exercise: Exercise.QuickRound, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var index by rememberSaveable(exercise) { mutableIntStateOf(0) }
    var picked by rememberSaveable(exercise) { mutableStateOf<String?>(null) }
    val wrong = rememberSaveable(exercise, saver = StringListSaver) { mutableStateListOf<String>() }
    val item = exercise.items.getOrNull(index) ?: exercise.items.last()

    // После выбора — полсекунды показываем верно/неверно и идём к следующему видео.
    LaunchedEffect(exercise, index, picked) {
        if (picked == null || revealed) return@LaunchedEffect
        delay(QUICK_STEP_MS)
        if (index < exercise.items.lastIndex) {
            index++
            picked = null
        } else {
            onAnswer(Answer.Items(wrong.toList()))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        QuizTitle(stringResource(R.string.ex_quick_title))
        Text(
            stringResource(R.string.n_of_m, index + 1, exercise.items.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        SignVideo(
            item.video, stringResource(R.string.ex_riddle), mock = mock,
            noVideoHint = stringResource(R.string.ex_hint_answer, item.answer),
        )
        Spacer(Modifier.height(SignifyTheme.spacing.xs))
        item.options.forEach { option ->
            OptionCard(
                title = option,
                state = optionState(option, picked, item.answer, revealed = picked != null),
                onClick = {
                    if (picked != null || revealed) return@OptionCard
                    picked = option
                    if (option != item.answer) wrong += item.itemId
                },
            )
        }
    }
}

private const val QUICK_STEP_MS = 600L
