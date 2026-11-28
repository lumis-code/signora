// Сборка общего контракта. Сам интерфейс (SignRecognizer.kt) здесь не меняется.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.signora.recognition"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
