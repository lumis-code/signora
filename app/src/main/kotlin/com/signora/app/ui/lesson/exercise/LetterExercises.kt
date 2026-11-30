package com.signora.app.ui.lesson.exercise

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.IntroCard
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SectionCard
import com.signora.app.ui.designsystem.SignVideo
import com.signora.app.ui.theme.SignifyTheme

/**
 * Этап 1: знакомство со всеми буквами уровня. Карточки листаются вперёд и назад;
 * к упражнениям — только после последней буквы. Номер карточки переживает поворот экрана.
 */
@Composable
fun LetterIntroExercise(exercise: Exercise.LetterIntro, onDone: () -> Unit) {
    val cards = exercise.cards
    var page by rememberSaveable { mutableIntStateOf(0) }
    val last = page == cards.lastIndex
    Column(verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
        Text(
            stringResource(R.string.intro_card_n, page + 1, cards.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PageDots(cards.size, page)
        AnimatedContent(
            targetState = page,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "intro",
        ) { p -> IntroCardView(cards[p]) }
        Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm)) {
            if (page > 0) SecondaryButton(stringResource(R.string.intro_prev), { page-- }, Modifier.weight(1f))
            PrimaryButton(
                stringResource(if (last) R.string.intro_start else R.string.intro_next),
                { if (last) onDone() else page++ },
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun IntroCardView(card: IntroCard) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
    ) {
        BigLetter(card.char, available = card.available)
        if (card.available) {
            // Видео — только из настоящего урока; пока его нет, SignVideo честно пишет
            // «Обучающее видео скоро появится». Урок от этого не блокируется.
            SignVideo(card.video ?: "placeholder", card.char)
            card.explanation?.let { SectionCard { Text(it) } }
        } else {
            PendingCard()
        }
    }
}

/** Крупная буква. Буква без материала — приглушённая. */
@Composable
fun BigLetter(char: String, available: Boolean = true, size: androidx.compose.ui.unit.Dp = 112.dp) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(size)
            .background(if (available) scheme.primaryContainer else scheme.surfaceContainerHighest, MaterialTheme.shapes.extraLarge)
            .semantics { heading() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            char,
            style = if (size >= 100.dp) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall,
            color = if (available) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PendingCard() {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.HourglassTop, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(SignifyTheme.spacing.sm))
            Text(stringResource(R.string.intro_no_material_title), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(SignifyTheme.spacing.xs))
        Text(stringResource(R.string.intro_no_material_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(if (i == current) 10.dp else 8.dp)
                    .background(
                        if (i <= current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        CircleShape,
                    ),
            )
        }
    }
}

/**
 * Этап 3, буква без материала: не просим показать неизвестный жест — честно говорим,
 * что материал готовится, и идём к следующей букве.
 */
@Composable
fun MaterialPendingExercise(exercise: Exercise.MaterialPending, onNext: () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
    ) {
        Text(
            stringResource(R.string.pending_title, exercise.char),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        BigLetter(exercise.char, available = false)
        Text(
            stringResource(R.string.pending_text),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrimaryButton(stringResource(R.string.pending_next), onNext)
    }
}
