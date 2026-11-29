package com.signora.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.signora.app.domain.locale.AppLocale
import java.util.Locale

/**
 * Подставляет язык интерфейса во все экраны внутри, без пересоздания Activity.
 *
 * Тексты (stringResource, plurals, даты) берутся из ресурсов выбранного языка.
 * При смене языка содержимое на мгновение мягко приглушается, тексты меняются
 * в самой тихой точке и всё плавно возвращается — без мерцания и без потери состояния:
 * экран, шаг онбординга, прокрутка и ViewModel остаются теми же.
 */
@Composable
fun ProvideAppLocale(target: AppLocale, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(target) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == shown) return@LaunchedEffect
        alpha.animateTo(0.25f, tween(110, easing = FastOutSlowInEasing))
        shown = target
        alpha.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
    }

    val base = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val config = remember(shown, baseConfig) {
        Configuration(baseConfig).apply { setLocales(LocaleList(Locale.forLanguageTag(shown.tag))) }
    }
    val context = remember(base, config) { LocaleContext(base, base.createConfigurationContext(config).resources) }

    CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config) {
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { content() }
    }
}

/**
 * Тот же контекст (Activity остаётся «под ним» — камера и разрешения работают),
 * но ресурсы — выбранного языка.
 */
private class LocaleContext(base: Context, private val localized: Resources) : ContextWrapper(base) {
    override fun getResources(): Resources = localized
}
