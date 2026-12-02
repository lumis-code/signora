package com.signora.app.ui.lesson.exercise

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.model.ContentStatus
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.session.Answer
import com.signora.app.ui.designsystem.OptionCard
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.theme.SignifyTheme

/*
 * Глава из слов: экран «Новый жест». Практика жеста — общий экран камеры (PracticeExercise).
 */

/**
 * «Новый жест»: слово крупно, под ним место для видео жеста, кнопка «Далее».
 * Видео нет — область пустая и того же размера; объяснение жеста — только если его написал автор.
 */
@Composable
fun WordIntroExercise(exercise: Exercise.WordIntro, onDone: () -> Unit) {
    val card = exercise.card
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
    ) {
        Text(
            card.word,
            style = MaterialTheme.typography.displayMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        GestureVideoArea(card.video, card.word)
        card.gestureExplanation?.let { Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
        PrimaryButton(stringResource(R.string.intro_next_word), onDone)
    }
}

/**
 * Область видео жеста. Видео есть — плеер (SignVideo); нет — пустая аккуратная область того же
 * размера, без надписей и картинок: ничего не выдаём за жест.
 */
@Composable
fun GestureVideoArea(video: String?, label: String, height: androidx.compose.ui.unit.Dp? = null) {
    if (video != null) {
        com.signora.app.ui.designsystem.SignVideo(video, label, height = height)
        return
    }
    val cd = stringResource(R.string.word_video_cd, label)
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.heightIn(min = height, max = height) else Modifier.aspectRatio(4f / 3f))
            .background(SignifyTheme.colors.illustrationBackdrop, MaterialTheme.shapes.large)
            .semantics { contentDescription = cd },
    )
}

