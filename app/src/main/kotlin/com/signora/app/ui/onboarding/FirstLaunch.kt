package com.signora.app.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.signora.app.R
import com.signora.app.domain.locale.AppLocale
import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.model.SignLanguages
import com.signora.app.ui.designsystem.dashedBorder
import com.signora.app.ui.designsystem.chunky
import com.signora.app.ui.designsystem.BrandWordmark
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.designsystem.pressScale
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.shortTitle
import com.signora.app.ui.theme.SignifyMotion
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.ui.title

/*
 * Первый запуск: Welcome → язык приложения → изучаемый жестовый язык.
 * Дальше идут прежние шаги онбординга (цель, уровень, время, напоминания, тест, план).
 */

/** Экран 1. Знакомство: барс, логотип, коротко о приложении. */
@Composable
fun WelcomeScreen(onStart: () -> Unit, onSignIn: () -> Unit) {
    // Появление один раз за установку экрана (не при каждой перекомпоновке и не при смене языка).
    var appeared by rememberSaveable { mutableStateOf(false) }
    val intro = remember { Animatable(if (appeared) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!appeared) {
            intro.animateTo(1f, tween(420))
            appeared = true
        }
    }
    val backdrop = SignifyTheme.colors.illustrationBackdrop
    val accent = MaterialTheme.colorScheme.primaryContainer
    Column(
        Modifier.fillMaxSize().padding(SignifyTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(280.dp)
                .graphicsLayer {
                    val k = intro.value
                    alpha = k
                    scaleX = 0.92f + 0.08f * k
                    scaleY = 0.92f + 0.08f * k
                }
                .drawBehind {
                    // Мягкие круги за барсом в цветах бренда.
                    drawCircle(backdrop, radius = size.minDimension * 0.46f)
                    drawCircle(accent, radius = size.minDimension * 0.09f, center = Offset(size.width * 0.12f, size.height * 0.22f))
                    drawCircle(accent, radius = size.minDimension * 0.05f, center = Offset(size.width * 0.9f, size.height * 0.78f))
                },
            contentAlignment = Alignment.Center,
        ) { Mascot(MascotPose.Hello, 230.dp) }
        Spacer(Modifier.height(SignifyTheme.spacing.lg))
        Column(
            Modifier.graphicsLayer {
                val k = intro.value
                alpha = k
                translationY = (1f - k) * 24.dp.toPx()
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandWordmark(48.dp)
            Spacer(Modifier.height(SignifyTheme.spacing.md))
            Text(
                stringResource(R.string.fl_welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(
                stringResource(R.string.onb_welcome_text),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(stringResource(R.string.fl_get_started), onStart)
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        QuietButton(stringResource(R.string.onb_have_account), onSignIn)
    }
}

/** Экран 2. Язык интерфейса: язык телефона уже выбран, можно сменить. */
@Composable
fun AppLanguageScreen(current: AppLocale, systemSuggestion: AppLocale?, onSelect: (AppLocale) -> Unit, onContinue: () -> Unit) {
    StepScaffold(
        title = stringResource(R.string.fl_app_language_title),
        subtitle = stringResource(R.string.fl_app_language_sub),
        button = stringResource(R.string.action_next),
        onContinue = onContinue,
    ) {
        AppLocale.supported.forEach { locale ->
            SelectCard(
                selected = locale == current,
                enabled = true,
                onClick = { onSelect(locale) },
                leading = { CodeBadge(locale.tag.uppercase(), active = true) },
                title = locale.nativeName,
                subtitle = null,
                trailing = if (locale == systemSuggestion) {
                    { StatusBadge(stringResource(R.string.fl_phone_language), MaterialTheme.colorScheme.primary) }
                } else null,
            )
        }
    }
}

/** Экран 3. Изучаемый жестовый язык: это отдельные языки, а не переводы одного. */
@Composable
fun SignLanguageScreen(selectedId: String, onSelect: (SignLanguage) -> Unit, onContinue: () -> Unit) {
    StepScaffold(
        title = stringResource(R.string.fl_sign_language_title),
        subtitle = null,
        button = stringResource(R.string.action_next),
        onContinue = onContinue,
        canContinue = SignLanguages.byId(selectedId)?.available == true,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Row(Modifier.padding(SignifyTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(SignifyTheme.spacing.sm))
                Text(stringResource(R.string.fl_sign_language_note), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(4.dp))
        SignLanguages.all.forEach { language ->
            SignLanguageCard(language, selected = language.id == selectedId) { onSelect(language) }
        }
    }
}

/** Карточка жестового языка: код, название, где на нём говорят, статус. */
@Composable
fun SignLanguageCard(language: SignLanguage, selected: Boolean, onSelect: () -> Unit) {
    val available = language.available
    SelectCard(
        selected = selected && available,
        enabled = available,
        onClick = onSelect,
        leading = { CodeBadge(language.shortTitle(), active = available) },
        title = language.title(),
        subtitle = stringResource(regionOf(language)),
        trailing = null,
        footer = {
            // Статус под названием: длинные названия языков не сжимаются в три строки.
            if (available) StatusBadge(stringResource(R.string.sl_available), SignifyTheme.colors.success)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                StatusBadge(stringResource(R.string.soon), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

private fun regionOf(language: SignLanguage): Int = when (language.id) {
    SignLanguages.RSL_ID -> R.string.sl_rsl_region
    SignLanguages.ASL_ID -> R.string.sl_asl_region
    SignLanguages.BSL_ID -> R.string.sl_bsl_region
    else -> R.string.empty
}

/** Общий каркас шага: заголовок, содержимое с прокруткой, кнопка внизу. */
@Composable
private fun StepScaffold(
    title: String,
    subtitle: String?,
    button: String,
    onContinue: () -> Unit,
    canContinue: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = SignifyTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
        ) {
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(SignifyTheme.spacing.sm))
            content()
        }
        PrimaryButton(button, onContinue, enabled = canContinue, modifier = Modifier.padding(vertical = SignifyTheme.spacing.md))
    }
}

/**
 * Карточка выбора. Выбранная: коралловая рамка, тёплый фон, лёгкий «подъём» и галочка,
 * которая появляется с пружиной. Цвета и масштаб меняются плавно.
 */
@Composable
private fun SelectCard(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    trailing: (@Composable () -> Unit)?,
    footer: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    // Дизайн A+C: рамка 3:1, выбранный — тёмная рамка и галочка (не коралл, чтобы не путать с ошибкой).
    val border by animateColorAsState(if (selected) scheme.onSurface else scheme.outline, tween(SignifyMotion.QUICK_MS), label = "border")
    val container by animateColorAsState(
        when { selected -> if (c.isDark) scheme.surfaceContainerHigh else scheme.primaryContainer; !enabled -> scheme.surfaceContainerLow; else -> scheme.surfaceContainer },
        tween(SignifyMotion.QUICK_MS), label = "bg",
    )
    val lift by animateFloatAsState(if (selected) 1.015f else 1f, SignifyMotion.bouncy(), label = "lift")
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.large
    Surface(
        shape = shape,
        color = container,
        border = if (enabled) BorderStroke(if (selected) 3.dp else 2.dp, border) else null,
        modifier = Modifier
            .fillMaxWidth()
            .chunky(interaction, if (selected && !c.isDark) scheme.onSurface else c.cardEdge, depth = 4.dp, cornerRadius = 28.dp, enabled = enabled)
            .heightIn(min = 76.dp)
            .graphicsLayer { scaleX = lift; scaleY = lift }
            .then(if (!enabled) Modifier.dashedBorder(2.dp, scheme.outline, 28.dp) else Modifier)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = SignifyTheme.spacing.md, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(SignifyTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (footer != null) {
                    Spacer(Modifier.height(6.dp))
                    footer()
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(SignifyTheme.spacing.sm))
                trailing()
            }
            Box(Modifier.size(28.dp).offset(x = 4.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(visible = selected, enter = scaleIn(SignifyMotion.bouncy()) + fadeIn(), exit = scaleOut() + fadeOut()) {
                    Box(Modifier.size(28.dp).background(scheme.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, null, tint = scheme.surface, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** Круглая плашка с кодом (EN, RU, РЖЯ, ASL…). */
@Composable
private fun CodeBadge(code: String, active: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp).background(if (active) scheme.primary else scheme.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            code,
            style = if (code.length > 3) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
