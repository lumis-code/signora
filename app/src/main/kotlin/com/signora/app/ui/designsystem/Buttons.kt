package com.signora.app.ui.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyMotion
import com.signora.app.ui.theme.SignifyTheme

/*
 * Кнопки Signify (дизайн A+C): «кубик» с нижней гранью. При нажатии лицо кнопки
 * проседает на грань с пружинкой. Неактивная кнопка плоская, без грани.
 */

/** Глубина грани у кнопок. */
private val ButtonDepth = 5.dp

/**
 * Модификатор «объёма»: рисует под элементом грань [edge] глубиной [depth] и
 * опускает элемент на неё при нажатии. Сам элемент рисуйте внутри с формой [shape].
 */
@Composable
fun Modifier.chunky(
    interaction: MutableInteractionSource,
    edge: Color,
    depth: Dp = ButtonDepth,
    cornerRadius: Dp = 999.dp,
    enabled: Boolean = true,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed && enabled) 1f else 0f, SignifyMotion.bouncy(), label = "sink")
    return this
        .padding(bottom = depth)
        .drawBehind {
            if (!enabled) return@drawBehind
            val r = cornerRadius.toPx().coerceAtMost(size.height / 2)
            drawRoundRect(edge, Offset(0f, depth.toPx()), Size(size.width, size.height), CornerRadius(r, r))
        }
        .graphicsLayer { translationY = sink * depth.toPx() }
}

/** Общая «кубическая» кнопка. */
@Composable
private fun ChunkyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    face: Color,
    content: Color,
    edge: Color,
) {
    val c = SignifyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxWidth()
            .chunky(interaction, edge, enabled = enabled)
            .heightIn(min = SignifyTheme.spacing.buttonHeight)
            .background(if (enabled) face else c.disabledContainer, CircleShape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SignifyTheme.spacing.lg, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) content else c.onDisabled,
            textAlign = TextAlign.Center,
        )
    }
}

/** Грань для произвольного цвета кнопки: известные цвета берут свою грань из темы. */
@Composable
private fun edgeFor(container: Color): Color {
    val c = SignifyTheme.colors
    val scheme = MaterialTheme.colorScheme
    return when (container) {
        scheme.primary -> c.primaryEdge
        c.success -> c.successEdge
        scheme.error -> c.errorEdge
        c.heroButton -> c.primaryEdge
        scheme.primaryContainer -> c.softEdge
        else -> lerp(container, Color.Black, 0.25f)
    }
}

/** Главная кнопка экрана: коралловый «кубик» с гранью. Одна на экран. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) = ChunkyButton(text, onClick, modifier, enabled, containerColor, contentColor, edgeFor(containerColor))

/** Второстепенное действие: мягкий персиковый «кубик». */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = SignifyTheme.colors
    val face = if (c.isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
    ChunkyButton(text, onClick, modifier, enabled, face, MaterialTheme.colorScheme.onSurface, c.softEdge)
}

/** Тихое действие: «Пропустить», «Позже». */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = SignifyTheme.spacing.touchTarget)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = SignifyTheme.colors.accentText)
    }
}

/** Круглая кнопка 44 dp с гранью: «назад», «закрыть». */
@Composable
fun RoundIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = SignifyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    // Зона нажатия — весь внешний квадрат 48 dp, сама кнопка 44 dp (нажатие по краю тоже срабатывает).
    Box(
        modifier
            .size(SignifyTheme.spacing.touchTarget)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .chunky(interaction, c.cardEdge, depth = 3.dp)
                .size(44.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp)) }
    }
}

/** Форма объёмной карточки: обычная поверхность + грань [edge] снизу. */
@Composable
fun Modifier.cardEdge(shape: Shape, edge: Color = SignifyTheme.colors.cardEdge, depth: Dp = 4.dp): Modifier =
    this.padding(bottom = depth).drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        translate(0f, depth.toPx()) {
            drawOutline(outline, edge)
        }
    }
