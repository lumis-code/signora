package com.signora.app.ui.lesson

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.plan.ChapterGate
import com.signora.app.ui.designsystem.Confetti
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.SignVideo
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.theme.SignifyTheme

/**
 * «Новая глава открыта!» — один раз, после первого прохождения уровня «А, Б, В».
 * Тизер: жест «привет» (пока видео нет — заглушка со словом) и бонус x2 XP за первый урок главы 2.
 * ТЗ «Глава 2», раздел 7.
 */
@Composable
fun ChapterUnlockedScreen(onLearnWord: () -> Unit, onContinueLetters: () -> Unit, teaserVideo: String = LetterMaterials.PLACEHOLDER) {
    Box(Modifier.fillMaxSize().testTag("chapter_unlocked")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SignifyTheme.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.md),
        ) {
            Spacer(Modifier.height(SignifyTheme.spacing.md))
            Mascot(MascotPose.MindBlown, 160.dp)
            Text(
                stringResource(R.string.chapter_unlocked_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.chapter_unlocked_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            SignVideo(
                teaserVideo, stringResource(R.string.chapter_unlocked_teaser_word),
                noVideoHint = stringResource(R.string.chapter_unlocked_teaser_word),
            )
            Text(
                stringResource(R.string.chapter_unlocked_teaser),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            StatusBadge(stringResource(R.string.result_xp_bonus, ChapterGate.FIRST_WORDS_XP_MULTIPLIER), SignifyTheme.colors.warning)
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.chapter_unlocked_learn), onLearnWord, Modifier.testTag("chapter_unlocked_learn"))
            QuietButton(stringResource(R.string.chapter_unlocked_letters), onContinueLetters)
        }
        Confetti()
    }
}
