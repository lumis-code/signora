package com.signora.app.ui.designsystem

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.R

/*
 * Бренд Signify: логотип и маскот (снежный барс).
 * Картинки маскота — из исходников художника (PSD и signify-final.png) без фона,
 * обрезаны по краю рисунка. Внешний вид маскота не меняем.
 */

/** Позы (эмоции) маскота и где их уместно показывать. */
enum class MascotPose(@DrawableRes val res: Int, @StringRes val description: Int, /** ширина / высота картинки */ val aspect: Float) {
    /** Приветствие: первый запуск, главная, путь. */
    Hello(R.drawable.mascot_hello, R.string.mascot_hello, 523f / 640f),
    /** Учёба, план, подсказки. */
    Reading(R.drawable.mascot_reading, R.string.mascot_reading, 348f / 360f),
    /** «Скоро», закрытая глава, всё пройдено. Картинка широкая (лежит). */
    Sleeping(R.drawable.mascot_sleeping, R.string.mascot_sleeping, 521f / 277f),
    /** Успех: урок пройден, заморозка спасла серию. */
    Cheer(R.drawable.mascot_cheer, R.string.mascot_cheer, 529f / 640f),
    /** Загрузка: барс думает. */
    Thinking(R.drawable.mascot_thinking, R.string.mascot_thinking, 441f / 640f),
    /** Пусто или «не нашли»: барс удивлённо спрашивает. */
    Question(R.drawable.mascot_question, R.string.mascot_question, 446f / 640f),
    /** Пропуск проверки жеста: барс скрестил лапы. */
    Judging(R.drawable.mascot_judging, R.string.mascot_judging, 469f / 640f),
    /** Новая глава открыта (итог урока без ошибок — Cheer, решение 2026-12-20). */
    MindBlown(R.drawable.mascot_mindblown, R.string.mascot_mindblown, 500f / 640f),
    /** Грустит: выход из урока на середине. */
    Sad(R.drawable.mascot_sad, R.string.mascot_sad, 498f / 640f),
    /** Ошибка в ответе: «упс», без упрёка. */
    Oops(R.drawable.mascot_oops, R.string.mascot_oops, 472f / 640f),
    /** Сонный, с кофе: ещё не начинали, напоминание. */
    Sleepy(R.drawable.mascot_sleepy, R.string.mascot_sleepy, 464f / 640f),
    /** Поднял палец: совет, «повтори ошибки». */
    Finger(R.drawable.mascot_finger, R.string.mascot_finger, 493f / 640f),
    /** Плачет: что-то сломалось (экран ошибки). */
    Cry(R.drawable.mascot_cry, R.string.mascot_cry, 614f / 640f),
}

/**
 * Маскот. [size] — большая сторона картинки. Рамка повторяет пропорции картинки,
 * поэтому ничего не обрезается и нет пустых полей (раньше широкий «спящий» барс
 * ужимался в квадрат и выглядел крошечным). По умолчанию спокойно «дышит».
 */
@Composable
fun Mascot(pose: MascotPose, size: Dp, modifier: Modifier = Modifier, animated: Boolean = true) {
    val w = if (pose.aspect >= 1f) size else size * pose.aspect
    val h = if (pose.aspect >= 1f) size / pose.aspect else size
    Image(
        painter = painterResource(pose.res),
        contentDescription = stringResource(pose.description),
        contentScale = ContentScale.Fit,
        modifier = modifier.size(w, h).gentleFloat(animated),
    )
}

/** Плитка логотипа (иконка приложения). */
@Composable
fun BrandLogoTile(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.brand_logo_tile),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size * 296f / 302f, size),
    )
}

/** Только надпись «signify». */
@Composable
fun BrandWordmark(height: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.brand_wordmark),
        contentDescription = "Signify",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height).width(height * 412f / 150f),
    )
}

/** Логотип Signify: плитка + надпись. Для шапки главной и splash. */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, height: Dp = 36.dp) {
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "Signify" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(height / 4),
    ) {
        BrandLogoTile(height, Modifier.clearAndSetSemantics { })
        Image(
            painter = painterResource(R.drawable.brand_wordmark),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(height * 0.8f).width(height * 0.8f * 412f / 150f).clearAndSetSemantics { },
        )
    }
}
