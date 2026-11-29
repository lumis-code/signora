package com.signora.app.ui.lesson.exercise

import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.signora.app.domain.model.Exercise
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.OptionState
import com.signora.app.ui.designsystem.SignVideo
import com.signora.app.ui.theme.SignifyTheme
import androidx.compose.ui.Modifier

/** Recognition: видео жеста → выбери значение. */
@Composable
fun RecognizeExercise(
    exercise: Exercise.Recognize,
    picked: String?,
    revealed: Boolean,
    mock: Boolean,
    onPick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Text(stringResource(R.string.ex_recognize_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(SignifyTheme.spacing.xs))
        SignVideo(
            exercise.video, label = stringResource(R.string.ex_riddle), mock = mock,
            noVideoHint = stringResource(R.string.ex_hint_answer, exercise.answer),
        )
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        exercise.options.forEach { option ->
            OptionCard(
                title = option,
                onClick = { onPick(option) },
                state = optionState(option, picked, exercise.answer, revealed),
            )
        }
    }
}

/** Общая логика подсветки вариантов после ответа. */
fun optionState(option: String, picked: String?, answer: String, revealed: Boolean): OptionState = when {
    !revealed -> if (option == picked) OptionState.Selected else OptionState.Idle
    option == answer -> OptionState.Correct
    option == picked -> OptionState.Wrong
    else -> OptionState.Disabled
}
