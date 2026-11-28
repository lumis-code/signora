package com.signora.app.ui.splash

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import com.signora.app.ui.designsystem.BrandLogoTile
import com.signora.app.ui.designsystem.BrandWordmark
import com.signora.app.ui.theme.SignifyMotion

/**
 * Фирменный экран загрузки, пока читаем профиль с диска (обычно доли секунды).
 * До него Android 12+ показывает системный splash с иконкой Signify (values-v31/themes.xml).
 */
@Composable
fun BrandSplash() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val s by animateFloatAsState(if (shown) 1f else 0.85f, SignifyMotion.bouncy(), label = "splash")
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BrandLogoTile(120.dp, Modifier.scale(s))
        Spacer(Modifier.height(20.dp))
        BrandWordmark(48.dp, Modifier.alpha(if (shown) 1f else 0f))
    }
}
