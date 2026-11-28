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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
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
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyTheme

/** Состояние варианта ответа или выбора. */
enum class OptionState { Idle, Selected, Correct, Wrong, Disabled }

/**
 * Карточка-вариант: выбор цели, уровня, ответа в задании.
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
        OptionState.Selected -> scheme.primary
        OptionState.Correct -> c.success
        OptionState.Wrong -> scheme.error
        else -> scheme.outlineVariant
    }
    val targetContainer = when (state) {
        OptionState.Selected -> scheme.primaryContainer
        OptionState.Correct -> c.successContainer
        OptionState.Wrong -> c.errorContainer
        else -> scheme.surfaceContainer
    }
    val border by animateColorAsState(targetBorder, label = "border")
    val container by animateColorAsState(targetContainer, label = "container")
    val enabled = state != OptionState.Disabled && state != OptionState.Correct && state != OptionState.Wrong
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = BorderStroke(if (state == OptionState.Idle || state == OptionState.Disabled) 1.5.dp else 2.5.dp, border),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .pressScale(interaction, 0.98f)
            .selectable(
                selected = state == OptionState.Selected || state == OptionState.Correct,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            Modifier.padding(horizontal = SignifyTheme.spacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    Modifier.size(44.dp).background(scheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp)) }
                Spacer(Modifier.width(SignifyTheme.spacing.md))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state == OptionState.Disabled) scheme.outline else Color.Unspecified,
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            when (state) {
                OptionState.Selected, OptionState.Correct -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = border)
                OptionState.Wrong -> Icon(Icons.Filled.Cancel, contentDescription = null, tint = border)
                else -> Unit
            }
        }
    }
}

/** Карточка Signify: белая/тёплая поверхность, крупное скругление, мягкая тень. */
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
            .softShadow(shape, if (SignifyTheme.colors.isDark) 0.dp else 4.dp)
            .then(if (onClick != null) Modifier.pressScale(interaction, 0.98f).clickable(interaction, null, role = Role.Button, onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(SignifyTheme.spacing.md + 4.dp), horizontalAlignment = horizontalAlignment, content = content)
    }
}

/** Старое имя: обычная карточка-контейнер. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    SignifyCard(modifier) { content() }
}

