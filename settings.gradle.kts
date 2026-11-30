pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Signora"

// :app                  приложение (Ассем)
// :core:recognition-api общий интерфейс SignRecognizer (Ассем + Алихан)
// :recognition          настоящий распознаватель (Алихан)
include(":app")
include(":core:recognition-api")
include(":recognition")
