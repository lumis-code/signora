package com.signora.app.ui.lesson

import com.signora.app.domain.session.WordStat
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.model.LessonStage
import com.signora.app.domain.model.LevelInfo
import com.signora.app.domain.session.LessonResult
import com.signora.app.domain.session.LetterStat
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.theme.SignifyTheme

/**
 * Итоги урока: с первого раза, исправленные и неисправленные ошибки, тренировка букв
 * и строки по буквам. Только реальные результаты упражнений: не «освоение» и не проверка ИИ.
 */
@Composable
fun LessonStatsCard(
    result: LessonResult,
    xpText: String,
    modifier: Modifier = Modifier,
    /** Глава из слов: сколько новых жестов было в уроке. */
    newGestures: Int? = null,
    /** Глава из слов: проверка жестов недоступна — короткая честная пометка. */
    gestureCheckNote: Boolean = false,
) {
    SignifyCard(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        // Проверенных ответов не было (например, проверка жестов ещё недоступна) — без «0 из 0».
        if (result.graded > 0) {
            StatRow(stringResource(R.string.stats_first_try), stringResource(R.string.n_of_m, result.correctFirstTry, result.graded))
            StatRow(stringResource(R.string.stats_corrected), "${result.mistakesCorrected}")
        }
        newGestures?.let { StatRow(stringResource(R.string.stats_new_gestures), "$it") }
        if (result.unresolved.isNotEmpty()) StatRow(stringResource(R.string.stats_unresolved), "${result.unresolved.size}")
        if (result.letters.isNotEmpty()) {
            val available = result.letters.count { it.available }
            StatRow(stringResource(R.string.stats_practised), stringResource(R.string.n_of_m, result.letters.count { it.practised }, available))
        }
        if (result.words.isNotEmpty()) StatRow(stringResource(R.string.stats_words_practised), "${result.words.size}")
        StatRow(stringResource(R.string.result_xp), xpText)
        if (gestureCheckNote) {
            Spacer(Modifier.height(SignifyTheme.spacing.xs))
            Text(stringResource(R.string.stats_gesture_check_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (result.words.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = SignifyTheme.spacing.sm))
            result.words.forEach { WordRow(it) }
            Spacer(Modifier.height(SignifyTheme.spacing.xs))
            Text(
                stringResource(R.string.stats_note_ai),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (result.letters.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = SignifyTheme.spacing.sm))
            result.letters.forEach { LetterRow(it) }
            Spacer(Modifier.height(SignifyTheme.spacing.xs))
            Text(
                stringResource(if (result.letters.any { it.aiVerified }) R.string.stats_note_ai else R.string.stats_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/** Строка по слову: «3 из 3 с первого раза» или «нужно ещё потренировать». */
@Composable
private fun WordRow(stat: WordStat) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val detail = stringResource(R.string.stats_letter_questions, stat.correctFirstTry, stat.questions)
    val mark = stringResource(if (stat.needsPractice) R.string.stats_word_needs_practice else R.string.stats_word_first_try)
    val cd = "${stat.word}: $detail, $mark"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stat.word, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        com.signora.app.ui.designsystem.StatusBadge(mark, if (stat.needsPractice) c.warning else c.success)
    }
}

@Composable
private fun LetterRow(stat: LetterStat) {
    val scheme = MaterialTheme.colorScheme
    val detail = when {
        !stat.available -> stringResource(R.string.stats_letter_pending)
        else -> buildList {
            if (stat.questions > 0) add(stringResource(R.string.stats_letter_questions, stat.correctFirstTry, stat.questions))
            add(
                when {
                    stat.aiVerified -> stringResource(R.string.stats_letter_ai_verified)
                    stat.aiAttempted -> stringResource(R.string.stats_letter_ai_failed)
                    stat.practised -> stringResource(R.string.stats_letter_practised)
                    else -> stringResource(R.string.stats_letter_camera_skipped)
                },
            )
        }.joinToString(" · ")
    }
    val cd = "${stat.char}: $detail"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).background(if (stat.available) scheme.primaryContainer else scheme.surfaceContainerHighest, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) {
            Text(stat.char, style = MaterialTheme.typography.titleMedium, color = if (stat.available) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(SignifyTheme.spacing.sm))
        Text(detail, color = if (stat.available) scheme.onSurface else scheme.onSurfaceVariant)
    }
}

/** Заголовок этапа урока уровня: «Этап 2 из 5 · Различаем буквы» и честная пометка о материале. */
@Composable
fun StageHeader(stage: LessonStage, level: LevelInfo?, modifier: Modifier = Modifier) {
    val title = stringResource(
        when (stage) {
            LessonStage.LEARN -> R.string.stage_learn
            LessonStage.RECOGNIZE -> R.string.stage_recognize
            LessonStage.PRACTICE -> R.string.stage_practice
            LessonStage.REVIEW -> R.string.stage_review
            LessonStage.WORDS_LEARN -> R.string.stage_words_learn
            LessonStage.WORDS_RECOGNIZE -> R.string.stage_words_recognize
            LessonStage.WORDS_MATCH -> R.string.stage_words_match
            LessonStage.WORDS_PRACTICE -> R.string.stage_words_practice
            LessonStage.WORDS_REVIEW -> R.string.stage_words_review
        },
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            if (stage.total > 0) stringResource(R.string.stage_n_of, stage.number, stage.total, title) else title,
            style = MaterialTheme.typography.labelLarge,
            color = com.signora.app.ui.theme.SignifyTheme.colors.accentText,
        )
        // Буквы, которых нет в вопросах и играх (их нельзя учить: ни урока, ни распознавания).
        val missing = level?.letters?.filterNot { it.available }.orEmpty()
        if (level != null && missing.isNotEmpty() && (stage == LessonStage.RECOGNIZE || stage == LessonStage.REVIEW)) {
            val have = level.available.joinToString(", ") { it.char }
            val soon = missing.joinToString(", ") { it.char }
            Text(
                stringResource(if (stage == LessonStage.RECOGNIZE) R.string.stage_partial_recognize else R.string.stage_partial_review, have, soon),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

