package com.signora.app.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignoraTheme

/** Состояние варианта ответа или выбора. */
enum class OptionState { Idle, Selected, Correct, Wrong, Disabled }

/**
 * Карточка-вариант: выбор цели, уровня, ответа в задании.
 * Для TalkBack это переключатель (Role.RadioButton) с понятным текстом.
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
    val colors = SignoraTheme.colors
    val (border, container) = when (state) {
        OptionState.Selected -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        OptionState.Correct -> colors.success to colors.successContainer
        OptionState.Wrong -> MaterialTheme.colorScheme.error to colors.errorContainer
        else -> MaterialTheme.colorScheme.outlineVariant to MaterialTheme.colorScheme.surface
    }
    val enabled = state != OptionState.Disabled && state != OptionState.Correct && state != OptionState.Wrong
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = BorderStroke(if (state == OptionState.Idle || state == OptionState.Disabled) 1.dp else 2.dp, border),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(
                selected = state == OptionState.Selected || state == OptionState.Correct,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Row(
            Modifier.padding(horizontal = SignoraTheme.spacing.md, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(SignoraTheme.spacing.md))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state == OptionState.Disabled) MaterialTheme.colorScheme.outline else Color.Unspecified,
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state == OptionState.Selected || state == OptionState.Correct) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = border)
            }
        }
    }
}

/** Обычная карточка-контейнер с отступами. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(SignoraTheme.spacing.md)) { content() }
    }
}
