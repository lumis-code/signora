package com.signora.app.ui.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyMotion
import com.signora.app.ui.theme.SignifyTheme
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * Анимации и эффекты Signify. Идеи взяты из Motion и Magic UI (веб-библиотеки из твоих GitHub Stars),
 * но сделаны средствами Jetpack Compose — без сторонних зависимостей.
 */

/** Мягкая тёплая тень карточек (в тёмной теме почти незаметна). */
@Composable
fun Modifier.softShadow(shape: Shape, elevation: Dp = 6.dp): Modifier {
    val c = SignifyTheme.colors
    val alpha = if (c.isDark) 0.5f else 0.18f
    return this.shadow(elevation, shape, clip = false, ambientColor = c.shadow.copy(alpha = alpha), spotColor = c.shadow.copy(alpha = alpha))
}

/** Пружинное «сжатие» при нажатии (кнопки, карточки). */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.96f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val s = animateFloatAsState(if (isPressed) pressed else 1f, SignifyMotion.bouncy(), label = "press")
    return this.graphicsLayer { scaleX = s.value; scaleY = s.value }
}

/** Плавное «покачивание» маскота: дышит, а не стоит картинкой. */
@Composable
fun Modifier.gentleFloat(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val t = rememberInfiniteTransition(label = "float")
    val dy = t.animateFloat(0f, -5f, infiniteRepeatable(tween(2000), RepeatMode.Reverse), label = "dy")
    // Значение читаем только внутри graphicsLayer: каждый кадр меняется слой, а не вся разметка
    // (раньше покачивание вызывало перекомпоновку экрана 60 раз в секунду).
    return this.graphicsLayer { translationY = dy.value * density }
}

/** Бегущий счётчик (XP, серия). Идея NumberTicker из Magic UI. */
@Composable
fun AnimatedNumber(value: Int, style: TextStyle, modifier: Modifier = Modifier, suffix: String = "", color: Color = Color.Unspecified) {
    val shown by animateIntAsState(value, tween(SignifyMotion.SLOW_MS * 2), label = "ticker")
    Text("$shown$suffix", style = style, modifier = modifier, color = color)
}

/** Мерцание вместо спиннера на месте карточек. Идея Shimmer из Magic UI. */
@Composable
fun Modifier.shimmer(): Modifier {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val hi = MaterialTheme.colorScheme.surfaceContainerLowest
    return this.drawWithContent {
        val w = size.width
        drawRect(Brush.linearGradient(listOf(base, hi, base), start = Offset(w * x - w, 0f), end = Offset(w * x, size.height)))
    }
}

/** Конфетти один раз при успехе (итог урока). Идея Confetti из Magic UI. */
@Composable
fun Confetti(modifier: Modifier = Modifier, pieces: Int = 70) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary,
        SignifyTheme.colors.success,
        SignifyTheme.colors.reward,
    )
    val parts = remember {
        val r = Random(7)
        List(pieces) {
            floatArrayOf(r.nextFloat(), r.nextFloat() * 0.3f, (r.nextFloat() - 0.5f) * 0.6f, 0.6f + r.nextFloat() * 0.8f, r.nextFloat() * 360f, r.nextInt(colors.size).toFloat())
        }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(2600, easing = LinearEasing)) }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        parts.forEach { (x0, delay, drift, speed, angle, ci) ->
            val t = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
            if (t <= 0f) return@forEach
            val x = size.width * (x0 + drift * t + 0.03f * sin(t * 12f + angle))
            val y = size.height * (-0.05f + t * speed)
            rotate(angle + t * 540f, Offset(x, y)) {
                drawRect(colors[ci.toInt()].copy(alpha = 1f - t * 0.6f), Offset(x - 6f, y - 3f), Size(12f, 6f + 4f * cos(t * 9f)))
            }
        }
    }
}

private operator fun FloatArray.component6() = this[5]

/** Появление с отскоком: 0.6 → 1.12 → 1 («+XP», значок ответа). Дизайн A+C. */
@Composable
fun Modifier.popIn(delayMs: Int = 0): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(600, delayMs, androidx.compose.animation.core.CubicBezierEasing(0.3f, 1.6f, 0.5f, 1f)))
    }
    return this.graphicsLayer {
        val s = 0.6f + 0.4f * p.value
        scaleX = s; scaleY = s
    }
}
