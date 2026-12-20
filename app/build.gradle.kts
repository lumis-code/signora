import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.signora.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.signora.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Язык интерфейса меняется в самом приложении (AppLocaleStore): в App Bundle нужны все языки сразу,
    // иначе Play поставит только язык телефона и выбранный в приложении язык не найдётся.
    bundle {
        language {
            enableSplit = false
        }
    }
}

/**
 * Уроки живут в content/lessons/ (зона Акботы). При сборке копируем их
 * в assets приложения как assets/lessons/. Сами файлы уроков не трогаем.
 */
abstract class CopyLessonsTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val lessonsDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("lessons")
        target.deleteRecursively()
        target.mkdirs()
        lessonsDir.get().asFile
            .listFiles { f -> f.extension == "json" }
            ?.forEach { it.copyTo(target.resolve(it.name), overwrite = true) }
    }
}

val copyLessons = tasks.register<CopyLessonsTask>("copyLessons") {
    lessonsDir.set(rootProject.layout.projectDirectory.dir("content/lessons"))
}

/** Словари глав из слов: content/vocabulary/ → assets/vocabulary/ (только читаем). */
abstract class CopyVocabularyTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val vocabularyDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("vocabulary")
        target.deleteRecursively()
        target.mkdirs()
        vocabularyDir.get().asFile
            .listFiles { f -> f.extension == "json" }
            ?.forEach { it.copyTo(target.resolve(it.name), overwrite = true) }
    }
}

val copyVocabulary = tasks.register<CopyVocabularyTask>("copyVocabulary") {
    vocabularyDir.set(rootProject.layout.projectDirectory.dir("content/vocabulary"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyLessons, CopyLessonsTask::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(copyVocabulary, CopyVocabularyTask::outputDir)
    }
}

dependencies {
    implementation(project(":core:recognition-api"))
    implementation(project(":recognition"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
