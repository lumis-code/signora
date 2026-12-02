package com.signora.app.ui.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signora.app.R
import com.signora.app.ui.theme.SignifyTheme

/*
 * Стикеры (дизайн A+C): каждая выученная буква становится стикером в альбоме.
 * Альбом собирается из уже пройденных уровней, новых данных не нужно.
 */

/** Буква в альбоме: [collected] — уровень с ней пройден. */
data class StickerSlot(val char: String, val collected: Boolean)

private val Tilts = floatArrayOf(-5f, 3f, -2f, 4f)

/** Один стикер: цветной квадрат с белой каймой, слегка наклонён. Пустой — пунктир. */
@Composable
fun Sticker(char: String, index: Int, size: Dp, modifier: Modifier = Modifier, collected: Boolean = true) {
    val c = SignifyTheme.colors
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (index % 4) {
        0 -> c.successContainer to c.onSuccessContainer
        1 -> c.freezeContainer to c.freeze
        2 -> scheme.primaryContainer to scheme.onPrimaryContainer
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    val shape = RoundedCornerShape(size * 0.31f)
    val cd = stringResource(if (collected) R.string.sticker_cd else R.string.sticker_empty_cd, char)
    Box(
        modifier
            .size(size)
            .graphicsLayer { if (collected) rotationZ = Tilts[index % 4] }
            .then(
                if (collected) Modifier.background(bg, shape).border(2.dp, scheme.onSurface, shape)
                    // Белая кайма внутри, как у наклейки.
                    .padding(2.dp).border(size * 0.06f, if (c.isDark) scheme.surface else Color.White, RoundedCornerShape(size * 0.28f))
                else Modifier.background(scheme.surfaceContainerLow, shape).dashedBorder(2.dp, scheme.outline, size * 0.31f),
            )
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            char,
            color = if (collected) fg else scheme.onSurfaceVariant,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = (size.value * 0.46f).sp, lineHeight = (size.value * 0.5f).sp),
        )
    }
}

/**
 * Стикер «шлёпается» в альбом: падает крупным и с поворотом, потом встаёт на место.
 * [delayMs] — задержка, чтобы стикеры прилетали по очереди.
 */
@Composable
fun Modifier.slapIn(delayMs: Int = 0): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(700, delayMs, CubicBezierEasing(0.3f, 1.5f, 0.5f, 1f))) }
    return this.graphicsLayer {
        val k = p.value
        val s = 1.6f - 0.6f * k
        scaleX = s; scaleY = s
        rotationZ = -20f * (1f - k)
        alpha = (k * 1.5f).coerceAtMost(1f)
    }
}

/** Альбом стикеров (экран «Прогресс»): собранные и пустые ячейки. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StickerAlbum(slots: List<StickerSlot>, modifier: Modifier = Modifier) {
    val got = slots.count { it.collected }
    val cd = stringResource(R.string.stickers_album_cd, got, slots.size)
    SignifyCard(modifier.semantics(mergeDescendants = true) { contentDescription = cd }) {
        Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.stickers_album), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.stickers_count, got, slots.size), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        FlowRow(
            Modifier.clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            slots.forEachIndexed { i, s -> Sticker(s.char, i, 52.dp, collected = s.collected) }
        }
    }
}
