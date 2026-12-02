package com.signora.app.ui.lesson.exercise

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
 * «Соедини пары»: слева видео, справа слова. Тап по видео, потом по слову (или наоборот).
 * Верная пара становится зелёной и блокируется, неверная подсвечивается красным и считается ошибкой.
 */
@Composable
fun MatchPairsExercise(exercise: Exercise.MatchPairs, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    val matched = remember(exercise) { mutableStateListOf<String>() }
    val wrong = remember(exercise) { mutableStateListOf<String>() }
    var video by remember(exercise) { mutableStateOf<String?>(null) }
    var word by remember(exercise) { mutableStateOf<String?>(null) }
    var flash by remember(exercise) { mutableStateOf<Pair<String, String>?>(null) }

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
        Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
                exercise.pairs.forEachIndexed { i, p ->
                    val done = revealed || p.itemId in matched
                    val state = when {
                        done -> OptionState.Correct
                        flash?.first == p.itemId -> OptionState.Wrong
                        video == p.itemId -> OptionState.Selected
                        else -> OptionState.Idle
                    }
                    Column {
                        SignVideo(
                            p.video, stringResource(R.string.ex_option_n, i + 1), mock = mock, height = 96.dp,
                            noVideoHint = if (placeholder(p.video)) p.word else null,
                        )
                        Spacer(Modifier.height(SignifyTheme.spacing.xs))
                        OptionCard(
                            title = stringResource(R.string.ex_option_n, i + 1),
                            state = state,
                            modifier = Modifier.testTag("match_video_${p.itemId}"),
                            onClick = {
                                if (done) return@OptionCard
                                flash = null
                                video = p.itemId
                                tryPair()
                            },
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
                exercise.words.forEach { w ->
                    val owner = exercise.pairs.firstOrNull { it.word == w }?.itemId
                    val done = revealed || owner in matched
                    val state = when {
                        done -> OptionState.Correct
                        flash?.second == w -> OptionState.Wrong
                        word == w -> OptionState.Selected
                        else -> OptionState.Idle
                    }
                    OptionCard(
                        title = w,
                        state = state,
                        modifier = Modifier.testTag("match_word_$w"),
                        onClick = {
                            if (done) return@OptionCard
                            flash = null
                            word = w
                            tryPair()
                        },
                    )
                }
            }
        }
    }
}

/** «Верно или нет»: видео жеста и слово рядом. */
@Composable
fun TrueFalseExercise(exercise: Exercise.TrueFalse, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var picked by remember(exercise) { mutableStateOf<Boolean?>(null) }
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
    var index by remember(exercise) { mutableIntStateOf(0) }
    var picked by remember(exercise) { mutableStateOf<String?>(null) }
    val wrong = remember(exercise) { mutableStateListOf<String>() }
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
