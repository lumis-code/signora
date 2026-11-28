package com.signora.app

/** Версия приложения из манифеста (без включения BuildConfig в сборку). */
object BuildConfigInfo {
    fun versionName(container: AppContainer): String = container.versionName
}
