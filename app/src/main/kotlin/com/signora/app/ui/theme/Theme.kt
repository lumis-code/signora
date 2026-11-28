package com.signora.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Временная палитра. Заменим, когда появится фирменный стиль.
private val Violet = Color(0xFF5B4BDB)
private val VioletLight = Color(0xFFBDB4FF)
private val Mint = Color(0xFF2BB673)
private val Coral = Color(0xFFE5484D)

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E2FF),
    onPrimaryContainer = Color(0xFF1C1259),
    secondary = Mint,
    onSecondary = Color.White,
    error = Coral,
    background = Color(0xFFFAF9FF),
    surface = Color.White,
    surfaceVariant = Color(0xFFEDEBF5),
)

private val DarkColors = darkColorScheme(
    primary = VioletLight,
    onPrimary = Color(0xFF1C1259),
    primaryContainer = Color(0xFF3A2FA0),
    onPrimaryContainer = Color(0xFFE6E2FF),
    secondary = Mint,
    error = Coral,
)

/** Цвет «верно» для ответов. */
val SuccessColor = Mint

@Composable
fun SignoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
