// Корневой файл сборки: только объявляем плагины, настройки в модулях.
// Kotlin встроен в Android Gradle Plugin 9, плагин kotlin-android не нужен.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
