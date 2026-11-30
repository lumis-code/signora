package com.signora.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SignoraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Язык интерфейса выбираем один раз до первого экрана: системный, если он поддерживается.
        // Кто учился до этого обновления (онбординг пройден), остаётся на русском.
        if (container.appLocale.saved() == null) {
            val existingUser = runBlocking { runCatching { container.profile.profile.first().onboardingCompleted }.getOrDefault(false) }
            container.appLocale.initOnce(existingUser)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { container.migrate() } }
    }
}
