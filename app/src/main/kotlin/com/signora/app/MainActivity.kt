package com.signora.app

import com.signora.app.ui.ProvideAppLocale
import com.signora.app.data.settings.AppLocaleStore
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.signora.app.ui.SignoraNavHost
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.ui.theme.ThemeMode
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Android 8–12: подставляем выбранный язык интерфейса (на 13+ это делает система). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleStore(newBase).wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SignoraApp).container
        setContent {
            // Тема из настроек: «как в системе», светлая или тёмная. Сохраняется между запусками.
            // Пока настройка не прочитана (доли секунды), ничего не рисуем: иначе экран мигает чужой темой.
            val savedMode by container.settings.themeMode.collectAsStateWithLifecycle<ThemeMode?>(initialValue = null)
            val mode = savedMode ?: return@setContent
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Значки статус-бара должны быть светлыми на тёмной теме и тёмными на светлой.
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            val locale by container.appLocale.locale.collectAsStateWithLifecycle()
            ProvideAppLocale(locale) {
                SignifyTheme(mode) {
                    SignoraNavHost(container)
                }
            }
        }
    }

    /** При запуске и при возвращении в приложение: проверить пропущенные дни (заморозка серии). */
    override fun onResume() {
        super.onResume()
        val container = (application as SignoraApp).container
        lifecycleScope.launch {
            runCatching { container.economy.settleStreak() }
            // Открыть достижения за уже сделанное (в том числе после обновления приложения).
            runCatching { container.achievements.evaluate() }
        }
        // Язык приложения могли сменить в настройках телефона (Android 13+).
        container.appLocale.refresh()
    }
}
