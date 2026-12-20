import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.net.URI

// Настоящий распознаватель жестов (Алихан). Зависит только от :core:recognition-api.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.signora.recognition.mediapipe"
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

    // Модели читаются из assets напрямую (memory-map), сжимать их нельзя.
    androidResources {
        noCompress += listOf("tflite", "task")
    }

    // Юнит-тесты на JVM: android.util.Log в них ничего не делает, а не падает.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

/**
 * Модели MediaPipe (~16 МБ) не храним в git: скачиваем с серверов Google при сборке.
 * Те же версии, что в ml/landmarks/extract.py (hand_landmarker, pose_landmarker_full).
 */
abstract class DownloadMediaPipeModels : DefaultTask() {
    @get:Input
    abstract val models: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun download() {
        val dir = outputDir.get().asFile.resolve("models").apply { mkdirs() }
        models.get().forEach { (name, url) ->
            val target = dir.resolve(name)
            if (target.length() > 0) return@forEach
            logger.lifecycle("Скачиваю $name")
            val tmp = dir.resolve("$name.part")
            URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            check(tmp.renameTo(target)) { "не удалось сохранить $target" }
        }
    }
}

/** signs.csv (зона Акботы) только читаем: кладём копию в assets, чтобы связать signId с буквой. */
abstract class CopySignsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val signsCsv: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("signs.csv")
        target.parentFile.mkdirs()
        signsCsv.get().asFile.copyTo(target, overwrite = true)
    }
}

val mediapipeBase = "https://storage.googleapis.com/mediapipe-models"
val downloadModels = tasks.register<DownloadMediaPipeModels>("downloadMediaPipeModels") {
    models.put("hand_landmarker.task", "$mediapipeBase/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task")
    models.put("pose_landmarker_full.task", "$mediapipeBase/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task")
}

val copySigns = tasks.register<CopySignsTask>("copySigns") {
    signsCsv.set(rootProject.layout.projectDirectory.file("content/signs.csv"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(downloadModels, DownloadMediaPipeModels::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(copySigns, CopySignsTask::outputDir)
    }
}

dependencies {
    api(project(":core:recognition-api"))

    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.litert)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
