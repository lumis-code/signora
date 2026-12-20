package com.signora.app.ui.lesson.exercise

import com.signora.app.R
import androidx.compose.ui.res.stringResource
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.signora.app.domain.model.ConversationTurn
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.session.Answer
import com.signora.app.ui.camera.CameraStatus
import com.signora.app.ui.camera.SignCameraView
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.OptionState
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.designsystem.SignVideo
import com.signora.app.ui.theme.SignifyTheme

/*
 * Экраны шести типов заданий. Каждый показывает задание и отдаёт ответ через onAnswer.
 * Проверка ответа — в domain (Grader), не здесь. revealed = ответ уже проверен.
 */

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

/** Watch and Learn: посмотри жест и запомни. */
@Composable
fun WatchLearnExercise(exercise: Exercise.WatchLearn, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Title(stringResource(R.string.ex_new_sign))
        SignVideo(exercise.video, exercise.meaning, mock = mock)
        SectionCard {
            Text(stringResource(R.string.ex_meaning), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(exercise.meaning, style = MaterialTheme.typography.headlineMedium)
            exercise.explanation?.let {
                Spacer(Modifier.height(SignifyTheme.spacing.xs))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!revealed) PrimaryButton(stringResource(R.string.ex_got_it), { onAnswer(Answer.Acknowledge) })
    }
}

/** Multiple Choice: значение → выбери верный жест. */
@Composable
fun ChooseSignExercise(exercise: Exercise.ChooseSign, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Title(stringResource(R.string.ex_choose_title, exercise.prompt))
        if (exercise.options.all { it.video == "placeholder" }) {
            val right = exercise.options.indexOfFirst { it.signId == exercise.answerSignId } + 1
            Text(
                stringResource(R.string.ex_choose_hint, right),
                color = SignifyTheme.colors.warning,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        exercise.options.forEachIndexed { i, option ->
            val state = when {
                !revealed -> if (picked == option.signId) OptionState.Selected else OptionState.Idle
                option.signId == exercise.answerSignId -> OptionState.Correct
                option.signId == picked -> OptionState.Wrong
                else -> OptionState.Disabled
            }
            Column {
                SignVideo(option.video, stringResource(R.string.ex_option_n, i + 1), mock = mock, height = 140.dp)
                Spacer(Modifier.height(SignifyTheme.spacing.xs))
                OptionCard(
                    title = stringResource(R.string.ex_option_n, i + 1),
                    state = state,
                    onClick = {
                        picked = option.signId
                        onAnswer(Answer.Sign(option.signId))
                    },
                )
            }
        }
    }
}

/** Recall: покажи жест по памяти, потом сравни с эталоном и оцени себя. */
@Composable
fun RecallExercise(exercise: Exercise.Recall, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Title(stringResource(R.string.ex_recall_title))
        SectionCard {
            Text(stringResource(R.string.ex_recall_show), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(exercise.prompt, style = MaterialTheme.typography.headlineMedium)
        }
        if (shown || revealed) {
            Text(stringResource(R.string.ex_reference), style = MaterialTheme.typography.labelLarge)
            SignVideo(
                exercise.video, exercise.prompt, mock = mock,
                noVideoHint = stringResource(R.string.ex_recall_no_video),
            )
            if (!revealed) {
                Text(stringResource(R.string.ex_recall_same), style = MaterialTheme.typography.titleMedium)
                PrimaryButton(stringResource(R.string.ex_recall_yes), { onAnswer(Answer.SelfReport(true)) })
                SecondaryButton(stringResource(R.string.ex_recall_no), { onAnswer(Answer.SelfReport(false)) })
            }
        } else {
            Text(
                stringResource(R.string.ex_recall_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryButton(stringResource(R.string.ex_show_reference), { shown = true })
        }
    }
}

/** Practice: повтори жест перед камерой. Проверяет SignCheck (сейчас заглушка Алихана). */
@Composable
fun PracticeExercise(
    exercise: Exercise.Practice,
    mock: Boolean,
    revealed: Boolean,
    checking: Boolean,
    /** Подключена ли ИИ-проверка. Если нет — честный режим тренировки. */
    aiCheck: Boolean,
    onPracticed: () -> Unit,
    onStart: () -> Unit,
    onSkip: () -> Unit,
    onFrame: (Bitmap, Long, Int) -> Unit,
) {
    // «Я готов» доступна только когда камера реально показывает изображение.
    var cameraStatus by remember { mutableStateOf(CameraStatus.Starting) }
    val cameraReady = cameraStatus == CameraStatus.Streaming
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        val target = exercise.target
        when {
            // Слово: крупно, какой жест показать.
            target != null && exercise.word -> Text(
                stringResource(R.string.practice_word_title, target),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            target != null -> {
                // Урок уровня: какую букву показываем — крупно.
                Title(stringResource(R.string.practice_letter_title, target))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { BigLetter(target, size = 72.dp) }
            }
            else -> Title(stringResource(R.string.ex_practice_title))
        }
        exercise.hint?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        // Слово: видео-эталон, а пока его нет — пустая область того же размера.
        if (exercise.word) GestureVideoArea(exercise.video.takeIf { it != "placeholder" }, target ?: "", height = 120.dp)
        // TalkBack читает букву или слово задания, а не служебный id жеста.
        else SignVideo(exercise.video, target ?: exercise.signId, mock = mock, height = 120.dp)
        // Место интеграции распознавания: кадры уходят в LessonViewModel.onFrame → SignCheck → SignRecognizer.
        SignCameraView(
            analyzing = checking,
            onFrame = onFrame,
            onStatusChange = { cameraStatus = it },
            onSkip = if (revealed) null else onSkip,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.large),
        )
        if (!revealed && !aiCheck && !exercise.selfPractice) {
            // Проверки нет, а засчитать «сам» нечего: честно говорим и идём дальше без XP.
            SectionCard {
                Text(stringResource(R.string.practice_check_unavailable), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.practice_check_unavailable_text), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            PrimaryButton(stringResource(R.string.practice_check), {}, enabled = false)
            QuietButton(stringResource(R.string.pending_next), onSkip)
        } else if (!revealed && !aiCheck) {
            // Заглушка вместо ИИ: не делаем вид, что жест проверен.
            SectionCard {
                Text(stringResource(R.string.ex_ai_off), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.ex_ai_off_text),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PrimaryButton(stringResource(R.string.ex_practiced), onPracticed, enabled = cameraReady)
            QuietButton(stringResource(R.string.ex_cant_now), onSkip)
        } else if (!revealed) {
            if (checking) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(SignifyTheme.spacing.sm))
                    Text(stringResource(R.string.ex_watching), Modifier.weight(1f))
                    QuietButton(stringResource(R.string.action_skip), onSkip)
                }
            } else {
                PrimaryButton(stringResource(R.string.ex_ready), onStart, enabled = cameraReady)
                QuietButton(stringResource(R.string.ex_cant_now), onSkip)
            }
        }
    }
}

/** Conversation: реплики собеседника и ходы ученика по очереди. */
@Composable
fun ConversationExercise(exercise: Exercise.Conversation, mock: Boolean, revealed: Boolean, onAnswer: (Answer) -> Unit) {
    var turn by remember { mutableIntStateOf(0) }
    var mistakes by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<String?>(null) }
    val visible = exercise.turns.take(turn + 1)

    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Title(exercise.title)
        visible.forEachIndexed { i, t ->
            when (t) {
                is ConversationTurn.Partner -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(SignifyTheme.spacing.sm))
                        Text(t.caption, style = MaterialTheme.typography.bodyLarge)
                    }
                    val nextAnswer = exercise.turns.drop(i + 1)
                        .filterIsInstance<ConversationTurn.LearnerChoice>().firstOrNull()?.answer
                    SignVideo(
                        t.video, t.caption, mock = mock, height = 180.dp,
                        noVideoHint = nextAnswer?.let { stringResource(R.string.ex_hint_quote, it) },
                    )
                    if (i == turn && !revealed) PrimaryButton(stringResource(R.string.action_next), { turn++ })
                }
                is ConversationTurn.LearnerChoice -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.Chat, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(SignifyTheme.spacing.sm))
                        Text(t.prompt, style = MaterialTheme.typography.titleMedium)
                    }
                    val active = i == turn && !revealed
                    t.options.forEach { option ->
                        val state = when {
                            active && picked == null -> OptionState.Idle
                            option == t.answer && (!active || picked == t.answer) -> OptionState.Correct
                            active && option == picked -> OptionState.Wrong
                            else -> OptionState.Disabled
                        }
                        OptionCard(
                            title = option,
                            state = state,
                            onClick = {
                                if (option == t.answer) {
                                    picked = null
                                    if (turn == exercise.turns.lastIndex) onAnswer(Answer.Dialog(mistakes)) else turn++
                                } else {
                                    mistakes++
                                    picked = option
                                }
                            },
                        )
                    }
                    if (active && picked != null) {
                        Text(stringResource(R.string.ex_wrong_try_again), color = MaterialTheme.colorScheme.error)
                        QuietButton(stringResource(R.string.ex_again), { picked = null })
                    }
                }
            }
        }
        // Диалог закончился репликой собеседника: засчитываем.
        if (!revealed && turn == exercise.turns.lastIndex && exercise.turns.last() is ConversationTurn.Partner) {
            PrimaryButton(stringResource(R.string.ex_finish_dialog), { onAnswer(Answer.Dialog(mistakes)) })
        }
    }
}
