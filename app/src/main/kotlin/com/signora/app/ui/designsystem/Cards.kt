package com.signora.app.ui.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import com.signora.app.R
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyTheme

/** Состояние варианта ответа или выбора. */
enum class OptionState { Idle, Selected, Correct, Wrong, Disabled }

/**
 * Состояние варианта словами для TalkBack: цвет рамки он не видит. Так же на iOS (те же ключи).
 * [wrong] — текст для неверного варианта (в «Соедини пары» — «Неверная пара»).
 */
@Composable
fun optionStateDescription(state: OptionState, wrong: String = stringResource(R.string.option_state_wrong)): String? = when (state) {
    OptionState.Selected -> stringResource(R.string.option_state_selected)
    OptionState.Correct -> stringResource(R.string.option_state_correct)
    OptionState.Wrong -> wrong
    OptionState.Idle, OptionState.Disabled -> null
}

/**
 * Карточка-вариант: выбор цели, уровня, ответа в задании (дизайн A+C).
 * Рамка 3:1 к фону и объёмная грань снизу. Выбор, «верно» и «неверно» видны
 * не только цветом: справа значок ✓ или ✕. Выбранный, ещё не проверенный вариант
 * с тёмной рамкой, чтобы не путать его с ошибкой. Неактивный вариант с пунктирной
 * рамкой, без прозрачности (текст остаётся читаемым).
 * Для TalkBack это переключатель (Role.RadioButton). Цвет меняется плавно.
 */
@Composable
fun OptionCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    state: OptionState = OptionState.Idle,
) {
    val c = SignifyTheme.colors
    val scheme = MaterialTheme.colorScheme
    val targetBorder = when (state) {
        OptionState.Selected -> scheme.onSurface
        OptionState.Correct -> c.success
        OptionState.Wrong -> scheme.error
        else -> scheme.outline
    }
    val targetContainer = when (state) {
        OptionState.Selected -> if (c.isDark) scheme.surfaceContainerHigh else scheme.primaryContainer
        OptionState.Correct -> c.successContainer
        OptionState.Wrong -> c.errorContainer
        OptionState.Disabled -> scheme.surfaceContainerLow
        OptionState.Idle -> scheme.surfaceContainer
    }
    val edge = when {
        c.isDark -> c.cardEdge
        state == OptionState.Selected -> scheme.onSurface
        state == OptionState.Correct -> lerp(c.successContainer, c.success, 0.3f)
        state == OptionState.Wrong -> lerp(c.errorContainer, scheme.error, 0.3f)
        else -> c.cardEdge
    }
    val border by animateColorAsState(targetBorder, label = "border")
    val container by animateColorAsState(targetContainer, label = "container")
    val enabled = state != OptionState.Disabled && state != OptionState.Correct && state != OptionState.Wrong
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium
    val thick = state == OptionState.Selected || state == OptionState.Correct || state == OptionState.Wrong
    val stateText = optionStateDescription(state)
    Box(
        modifier
            .fillMaxWidth()
            .chunky(interaction, edge, depth = 4.dp, cornerRadius = 20.dp, enabled = state != OptionState.Disabled)
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(container)
            .then(
                if (state == OptionState.Disabled) Modifier.dashedBorder(2.dp, border, 20.dp)
                else Modifier.border(if (thick) 3.dp else 2.dp, border, shape),
            )
            .selectable(
                selected = state == OptionState.Selected || state == OptionState.Correct,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .then(if (stateText != null) Modifier.semantics { stateDescription = stateText } else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.padding(horizontal = SignifyTheme.spacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    Modifier.size(44.dp).background(if (c.isDark) scheme.surfaceContainerHigh else scheme.primaryContainer, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(24.dp)) }
                Spacer(Modifier.width(SignifyTheme.spacing.md))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = when (state) {
                        OptionState.Disabled -> scheme.onSurfaceVariant
                        OptionState.Correct -> c.onSuccessContainer
                        OptionState.Wrong -> c.onErrorContainer
                        else -> scheme.onSurface
                    },
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            when (state) {
                OptionState.Selected -> StateMark(Icons.Filled.Check, scheme.onSurface, scheme.surface)
                OptionState.Correct -> StateMark(Icons.Filled.Check, c.success, c.onSuccess)
                OptionState.Wrong -> StateMark(Icons.Filled.Close, scheme.error, scheme.onError)
                else -> Unit
            }
        }
    }
}

/** Кружок ✓ / ✕ справа у варианта. */
@Composable
private fun StateMark(icon: ImageVector, bg: Color, fg: Color) {
    Spacer(Modifier.width(SignifyTheme.spacing.sm))
    Box(Modifier.size(28.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
    }
}

/** Пунктирная рамка (неактивные карточки и варианты). */
fun Modifier.dashedBorder(width: Dp, color: Color, radius: Dp): Modifier = this.drawWithContent {
    drawContent()
    val w = width.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx() - w / 2),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * w, 3 * w))),
    )
}

/** Карточка Signify: белая/тёплая поверхность, крупное скругление, объёмная грань снизу. */
@Composable
fun SignifyCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = shape,
        color = color,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.chunky(interaction, SignifyTheme.colors.cardEdge, depth = 4.dp, cornerRadius = 28.dp)
                    .clickable(interaction, null, role = Role.Button, onClick = onClick)
                else Modifier.cardEdge(shape),
            ),
    ) {
        Column(Modifier.padding(SignifyTheme.spacing.md + 4.dp), horizontalAlignment = horizontalAlignment, content = content)
    }
}

/** Старое имя: обычная карточка-контейнер. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    SignifyCard(modifier) { content() }
}

