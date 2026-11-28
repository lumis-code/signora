package com.signora.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Дизайн-система Signora: цвета, шрифты, формы, отступы.
 * Все экраны берут значения только отсюда (MaterialTheme + SignoraTheme.spacing / .colors),
 * а не пишут цвета и размеры руками. Временная палитра, заменим на фирменную.
 */

private val Violet = Color(0xFF5B4BDB)
private val VioletLight = Color(0xFFBDB4FF)
private val Mint = Color(0xFF1E9E63)
private val MintLight = Color(0xFF6FDDA8)
private val Coral = Color(0xFFD93A3F)
private val CoralLight = Color(0xFFFF8A8E)
private val Amber = Color(0xFFB7791F)

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E2FF),
    onPrimaryContainer = Color(0xFF1C1259),
    secondary = Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E2FF),
    onSecondaryContainer = Color(0xFF1C1259),
    error = Coral,
    background = Color(0xFFFAF9FF),
    surface = Color(0xFFFAF9FF),
    surfaceVariant = Color(0xFFEDEBF5),
    surfaceContainer = Color(0xFFF1EFF9),
)

private val DarkColors = darkColorScheme(
    primary = VioletLight,
    onPrimary = Color(0xFF1C1259),
    primaryContainer = Color(0xFF3A2FA0),
    onPrimaryContainer = Color(0xFFE6E2FF),
    secondary = VioletLight,
    onSecondary = Color(0xFF1C1259),
    secondaryContainer = Color(0xFF3A2FA0),
    onSecondaryContainer = Color(0xFFE6E2FF),
    error = CoralLight,
)

/** Цвета со смыслом, которых нет в Material: «верно», «неверно», «внимание». */
@Immutable
data class SignoraColors(
    val success: Color,
    val onSuccessContainer: Color,
    val successContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val warning: Color,
)

private val LightSignoraColors = SignoraColors(
    success = Mint,
    successContainer = Color(0xFFDDF6E9),
    onSuccessContainer = Color(0xFF0B4D2E),
    errorContainer = Color(0xFFFFE1E2),
    onErrorContainer = Color(0xFF6B0F13),
    warning = Amber,
)

private val DarkSignoraColors = SignoraColors(
    success = MintLight,
    successContainer = Color(0xFF0B4D2E),
    onSuccessContainer = Color(0xFFDDF6E9),
    errorContainer = Color(0xFF6B0F13),
    onErrorContainer = Color(0xFFFFE1E2),
    warning = Color(0xFFF0B455),
)

/** Отступы: шаг 4 dp. Используем только эти значения. */
@Immutable
data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    /** Минимальная высота нажимаемых элементов (доступность: не меньше 48 dp). */
    val touchTarget: Dp = 48.dp,
    /** Высота главной кнопки. */
    val buttonHeight: Dp = 56.dp,
    /** Максимальная ширина контента на планшетах и в горизонтальной ориентации. */
    val contentMaxWidth: Dp = 600.dp,
)

private val SignoraTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    )
}

private val SignoraShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

private val LocalSpacing = staticCompositionLocalOf { Spacing() }
private val LocalSignoraColors = staticCompositionLocalOf { LightSignoraColors }

/** Доступ к нашим значениям: SignoraTheme.spacing.md, SignoraTheme.colors.success. */
object SignoraTheme {
    val spacing: Spacing
        @Composable get() = LocalSpacing.current
    val colors: SignoraColors
        @Composable get() = LocalSignoraColors.current
}

/** Цвет «верно». Оставлен для совместимости со старым кодом. */
val SuccessColor = Mint

@Composable
fun SignoraTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalSignoraColors provides if (dark) DarkSignoraColors else LightSignoraColors,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = SignoraTypography,
            shapes = SignoraShapes,
            content = content,
        )
    }
}
