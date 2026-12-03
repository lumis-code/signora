package com.signora.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signora.app.R

/*
 * Дизайн-система Signify.
 * Все экраны берут цвета, шрифты, формы, отступы и анимации только отсюда:
 * MaterialTheme.* и SignifyTheme.colors / .spacing / .motion. Руками цвета не пишем.
 *
 * Палитра снята с референсов бренда (signify.png, signify(variations).png).
 */

/** Сырые цвета бренда. На экранах используем токены ниже, а не эти значения. */
object SignifyPalette {
    val CoralRed = Color(0xFFF4675B)     // основной акцент, логотип
    val DeepCoral = Color(0xFFE05351)    // нажатие, насыщенные плашки
    val SoftCoral = Color(0xFFFD8275)    // вторичные акценты
    val Blush = Color(0xFFFDAEA3)        // мягкие подсветки
    val WarmCream = Color(0xFFFBF0EA)    // светлый фон
    val Peach = Color(0xFFFDE4D9)        // карточки и вторичные поверхности
    val Apricot = Color(0xFFFDB297)      // тёплые акценты (XP, награды)
    val Cocoa = Color(0xFF9D4641)        // фирменный коричнево-красный
    val DarkBrown = Color(0xFF3B1F1B)    // основной текст
    val MidBrown = Color(0xFF7A5450)     // второстепенный текст
    val White = Color(0xFFFFFFFF)

    // Тёмная тема: тёплый «шоколадный» тёмный, а не инверсия светлой.
    val Night = Color(0xFF1C1412)
    val NightSurface = Color(0xFF261B18)
    val NightCard = Color(0xFF30231F)
    val NightHigh = Color(0xFF3C2C27)
    val NightText = Color(0xFFF8EAE4)
    val NightMuted = Color(0xFFC9AFA8)
    val CoralGlow = Color(0xFFFF8579)    // коралл, читаемый на тёмном

    val Leaf = Color(0xFF2E9E6B)         // «верно»
    val LeafLight = Color(0xFF6FD3A2)
}

private val LightColors = lightColorScheme(
    primary = SignifyPalette.CoralRed,
    // Тёмно-коричневый на коралле: 5.0:1 (белый был бы 3.0:1, мало для текста).
    onPrimary = SignifyPalette.DarkBrown,
    primaryContainer = SignifyPalette.Peach,
    onPrimaryContainer = SignifyPalette.DarkBrown,
    secondary = SignifyPalette.SoftCoral,
    onSecondary = SignifyPalette.DarkBrown,
    secondaryContainer = Color(0xFFFFEDE6),
    onSecondaryContainer = SignifyPalette.DarkBrown,
    tertiary = SignifyPalette.Apricot,
    onTertiary = SignifyPalette.DarkBrown,
    background = SignifyPalette.WarmCream,
    onBackground = SignifyPalette.DarkBrown,
    surface = SignifyPalette.WarmCream,
    onSurface = SignifyPalette.DarkBrown,
    surfaceVariant = SignifyPalette.Peach,
    onSurfaceVariant = SignifyPalette.MidBrown,
    surfaceContainerLowest = SignifyPalette.White,
    surfaceContainerLow = Color(0xFFFFF7F3),
    surfaceContainer = SignifyPalette.White,
    surfaceContainerHigh = Color(0xFFFFF1EB),
    surfaceContainerHighest = SignifyPalette.Peach,
    // Рамки вариантов и полей: 3:1 к фону (дизайн A+C). Декоративные линии — outlineVariant.
    outline = Color(0xFFA8857E),
    outlineVariant = Color(0xFFEFDCD4),
    error = Color(0xFFC6362F),
    onError = SignifyPalette.White,
)

private val DarkColors = darkColorScheme(
    primary = SignifyPalette.CoralGlow,
    onPrimary = Color(0xFF3A0F0B),
    primaryContainer = Color(0xFF5A2621),
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = SignifyPalette.Blush,
    onSecondary = Color(0xFF3A0F0B),
    secondaryContainer = Color(0xFF4A2A25),
    onSecondaryContainer = SignifyPalette.NightText,
    tertiary = SignifyPalette.Apricot,
    onTertiary = Color(0xFF3A1A0C),
    background = SignifyPalette.Night,
    onBackground = SignifyPalette.NightText,
    surface = SignifyPalette.Night,
    onSurface = SignifyPalette.NightText,
    surfaceVariant = SignifyPalette.NightHigh,
    onSurfaceVariant = SignifyPalette.NightMuted,
    surfaceContainerLowest = Color(0xFF160F0D),
    surfaceContainerLow = SignifyPalette.NightSurface,
    surfaceContainer = SignifyPalette.NightCard,
    surfaceContainerHigh = SignifyPalette.NightHigh,
    surfaceContainerHighest = Color(0xFF473530),
    outline = Color(0xFF8A6F69),
    outlineVariant = Color(0xFF4A3833),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF410002),
)

/** Цвета со смыслом, которых нет в Material. */
@Immutable
data class SignifyColors(
    val success: Color,
    /** Текст на success (кнопка «Продолжить» после верного ответа). */
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val warning: Color,
    /** XP, серии, награды. */
    val reward: Color,
    /** Фон за маскотом и иллюстрациями. */
    val illustrationBackdrop: Color,
    /** Цвет мягкой тени карточек. */
    val shadow: Color,
    /** Насыщенная «геройская» карточка (продолжить урок). */
    val hero: Color,
    val onHero: Color,
    /** Заморозка серии: «лёд». */
    val freeze: Color,
    val freezeContainer: Color,
    /**
     * Нижние «грани» объёмных кнопок и карточек (дизайн A+C): кнопка стоит на бортике
     * и при нажатии в него проседает.
     */
    val primaryEdge: Color,
    val successEdge: Color,
    val errorEdge: Color,
    /** Грань мягких (персиковых) кнопок и закрытых уровней. */
    val softEdge: Color,
    /** Грань белых карточек, чипов, вариантов. */
    val cardEdge: Color,
    /** Неактивная кнопка: плоская, без грани. */
    val disabledContainer: Color,
    val onDisabled: Color,
    /** Подсказка «Старт!» над текущим уровнем: тёмная плашка. */
    val tooltip: Color,
    val onTooltip: Color,
    /** Светлая кнопка на коралловой «геройской» карточке. */
    val heroButton: Color,
    /** Коралловый текст на фоне (ссылки, «Этап 1 из 5»): темнее коралла, 4.5:1. */
    val accentText: Color,
    val isDark: Boolean,
)

private val LightSignifyColors = SignifyColors(
    // Чуть темнее Leaf, чтобы белый текст на кнопке читался (4.65:1).
    success = Color(0xFF23845A),
    onSuccess = SignifyPalette.White,
    successContainer = Color(0xFFDDF4E8),
    onSuccessContainer = Color(0xFF0E4A30),
    errorContainer = Color(0xFFFFE1DD),
    onErrorContainer = Color(0xFF6B1410),
    warning = Color(0xFFB8651E),
    reward = Color(0xFFE8833A),
    illustrationBackdrop = SignifyPalette.Peach,
    shadow = Color(0xFF9D4641),
    hero = SignifyPalette.CoralRed,
    onHero = SignifyPalette.DarkBrown,
    freeze = Color(0xFF2B6A8E),
    freezeContainer = Color(0xFFDCEFFA),
    primaryEdge = Color(0xFFC9483E),
    successEdge = Color(0xFF17603F),
    errorEdge = Color(0xFF8F231E),
    softEdge = Color(0xFFEBC6B7),
    cardEdge = Color(0xFFEFDCD4),
    disabledContainer = Color(0xFFEFDCD4),
    onDisabled = SignifyPalette.MidBrown,
    tooltip = SignifyPalette.DarkBrown,
    onTooltip = SignifyPalette.WarmCream,
    heroButton = SignifyPalette.White,
    accentText = Color(0xFFC6362F),
    isDark = false,
)

private val DarkSignifyColors = SignifyColors(
    success = SignifyPalette.LeafLight,
    onSuccess = Color(0xFF0E3A26),
    successContainer = Color(0xFF173A2A),
    onSuccessContainer = Color(0xFFCFF3E0),
    errorContainer = Color(0xFF5C1C17),
    onErrorContainer = Color(0xFFFFDAD4),
    warning = Color(0xFFF4B26B),
    reward = SignifyPalette.Apricot,
    illustrationBackdrop = SignifyPalette.NightHigh,
    shadow = Color(0xFF000000),
    hero = SignifyPalette.CoralGlow,
    onHero = Color(0xFF3A0F0B),
    freeze = Color(0xFF9FD3F0),
    freezeContainer = Color(0xFF1E3442),
    primaryEdge = Color(0xFFA9483F),
    successEdge = Color(0xFF3F9A6E),
    errorEdge = Color(0xFFB0524A),
    softEdge = Color(0xFF0D0807),
    cardEdge = Color(0xFF0D0807),
    disabledContainer = SignifyPalette.NightHigh,
    onDisabled = Color(0xFFA08A84),
    tooltip = SignifyPalette.NightText,
    onTooltip = SignifyPalette.Night,
    heroButton = Color(0xFFFFF1EB),
    accentText = SignifyPalette.CoralGlow,
    isDark = true,
)

/** Отступы: шаг 4 dp. */
@Immutable
data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
    /** Минимальный размер нажимаемых элементов (доступность). */
    val touchTarget: Dp = 48.dp,
    val buttonHeight: Dp = 56.dp,
    /** Максимальная ширина контента на планшетах. */
    val contentMaxWidth: Dp = 600.dp,
)

/** Анимации: пружины вместо линейных переходов (идея из Motion, средствами Compose). */
object SignifyMotion {
    fun <T> gentle() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    fun <T> bouncy() = spring<T>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    const val QUICK_MS = 150
    const val STANDARD_MS = 280
    const val SLOW_MS = 450
}

/** Nunito (SIL OFL 1.1, лицензия в app/licenses/Nunito-OFL.txt): округлый, как надпись в логотипе. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun nunito(weight: FontWeight) = Font(
    R.font.nunito_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Nunito = FontFamily(
    nunito(FontWeight.Normal),
    nunito(FontWeight.Medium),
    nunito(FontWeight.SemiBold),
    nunito(FontWeight.Bold),
    nunito(FontWeight.ExtraBold),
    nunito(FontWeight.Black),
)

private val SignifyTypography = Typography().let { b ->
    fun TextStyle.n(w: FontWeight) = copy(fontFamily = Nunito, fontWeight = w)
    b.copy(
        displayLarge = b.displayLarge.n(FontWeight.Black),
        displayMedium = b.displayMedium.n(FontWeight.Black),
        displaySmall = b.displaySmall.n(FontWeight.ExtraBold),
        headlineLarge = b.headlineLarge.n(FontWeight.ExtraBold),
        headlineMedium = b.headlineMedium.n(FontWeight.ExtraBold),
        headlineSmall = b.headlineSmall.n(FontWeight.ExtraBold),
        titleLarge = b.titleLarge.n(FontWeight.Bold),
        titleMedium = b.titleMedium.n(FontWeight.Bold),
        titleSmall = b.titleSmall.n(FontWeight.Bold),
        bodyLarge = b.bodyLarge.n(FontWeight.Medium).copy(fontSize = 17.sp, lineHeight = 24.sp),
        bodyMedium = b.bodyMedium.n(FontWeight.Medium),
        // Мелкий текст не меньше 13 sp (дизайн A+C).
        bodySmall = b.bodySmall.n(FontWeight.Medium).copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, lineHeight = 22.sp),
        labelMedium = b.labelMedium.n(FontWeight.ExtraBold).copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelSmall = b.labelSmall.n(FontWeight.Bold).copy(fontSize = 13.sp, lineHeight = 18.sp),
    )
}

private val SignifyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val LocalSpacing = staticCompositionLocalOf { Spacing() }
private val LocalSignifyColors = staticCompositionLocalOf { LightSignifyColors }

/** Доступ к токенам: SignifyTheme.spacing.md, SignifyTheme.colors.success. */
object SignifyTheme {
    val spacing: Spacing
        @Composable get() = LocalSpacing.current
    val colors: SignifyColors
        @Composable get() = LocalSignifyColors.current
}

/** Выбор темы пользователя. Хранится в настройках, по умолчанию — как в системе. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Цвет «верно» для старого кода. */
val SuccessColor = SignifyPalette.Leaf

@Composable
fun SignifyTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalSignifyColors provides if (dark) DarkSignifyColors else LightSignifyColors,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = SignifyTypography,
            shapes = SignifyShapes,
            content = content,
        )
    }
}
