package com.signora.app.ui

import com.signora.app.domain.model.SignLanguages
import com.signora.app.domain.model.SignLanguage
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.signora.app.R
import com.signora.app.domain.check.SignCriterion
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.domain.profile.SelfLevel
import com.signora.app.ui.theme.ThemeMode

/*
 * Подписи для значений из домена. Домен хранит только смысл (enum),
 * а текст на языке интерфейса берётся из string resources здесь.
 */

@Composable
fun LearningGoal.title(): String = stringResource(
    when (this) {
        LearningGoal.COMMUNICATION -> R.string.goal_communication
        LearningGoal.EDUCATION -> R.string.goal_education
        LearningGoal.WORK -> R.string.goal_work
        LearningGoal.PERSONAL -> R.string.goal_personal
    },
)

@Composable
fun LearningGoal.subtitle(): String = stringResource(
    when (this) {
        LearningGoal.COMMUNICATION -> R.string.goal_communication_sub
        LearningGoal.EDUCATION -> R.string.goal_education_sub
        LearningGoal.WORK -> R.string.goal_work_sub
        LearningGoal.PERSONAL -> R.string.goal_personal_sub
    },
)

@Composable
fun SelfLevel.title(): String = stringResource(
    when (this) {
        SelfLevel.NEW -> R.string.self_level_new
        SelfLevel.FEW_SIGNS -> R.string.self_level_few
        SelfLevel.BASICS -> R.string.self_level_basics
        SelfLevel.CONVERSANT -> R.string.self_level_conversant
    },
)

@Composable
fun DailyGoal.title(): String = stringResource(
    when (this) {
        DailyGoal.LIGHT -> R.string.daily_light
        DailyGoal.REGULAR -> R.string.daily_regular
        DailyGoal.INTENSE -> R.string.daily_intense
    },
)

@Composable
fun ThemeMode.title(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)

/** Название жестового языка на языке интерфейса. Неизвестный id показываем как есть. */
@Composable
fun SignLanguage.title(): String = when (id) {
    SignLanguages.RSL_ID -> stringResource(R.string.sl_rsl)
    SignLanguages.ASL_ID -> stringResource(R.string.sl_asl)
    SignLanguages.BSL_ID -> stringResource(R.string.sl_bsl)
    else -> id.uppercase()
}

/** Короткое название: РЖЯ, ASL, BSL. */
@Composable
fun SignLanguage.shortTitle(): String = when (id) {
    SignLanguages.RSL_ID -> stringResource(R.string.sl_rsl_short)
    SignLanguages.ASL_ID -> stringResource(R.string.sl_asl_short)
    SignLanguages.BSL_ID -> stringResource(R.string.sl_bsl_short)
    else -> id.uppercase()
}

@Composable
fun SignCriterion.title(): String = stringResource(
    when (this) {
        SignCriterion.HANDSHAPE -> R.string.criterion_handshape
        SignCriterion.LOCATION -> R.string.criterion_location
        SignCriterion.MOVEMENT -> R.string.criterion_movement
        SignCriterion.ORIENTATION -> R.string.criterion_orientation
        SignCriterion.NON_MANUAL -> R.string.criterion_non_manual
    },
)
