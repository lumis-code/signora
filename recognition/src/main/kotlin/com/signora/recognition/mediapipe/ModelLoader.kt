package com.signora.recognition.mediapipe

import android.content.Context
import android.graphics.Bitmap

/** Откуда распознаватель берёт файлы и модели. В приложении — assets, в тестах — подмена. */
internal interface ModelLoader {
    /** Текст файла из assets (labels.json, signs.csv). Бросает исключение, если файла нет. */
    fun readText(path: String): String

    /** MediaPipe Hand и Pose Landmarker. Бросает исключение, если не загрузились. */
    fun detector(): FrameDetector

    /** Модель TFLite. Бросает исключение, если не загрузилась. */
    fun classifier(model: String, numClasses: Int): LoadedClassifier
}

internal interface FrameDetector : AutoCloseable {
    fun detect(bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long): LandmarkDetector.Detection
}

internal interface LoadedClassifier : Classifier, AutoCloseable

/** Настоящие модели из assets приложения. */
internal class AssetModelLoader(private val context: Context) : ModelLoader {
    override fun readText(path: String): String = context.assets.open(path).bufferedReader().use { it.readText() }

    override fun detector(): FrameDetector {
        val d = LandmarkDetector(context)
        return object : FrameDetector {
            override fun detect(bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long) = d.detect(bitmap, rotationDegrees, timestampMs)
            override fun close() = d.close()
        }
    }

    override fun classifier(model: String, numClasses: Int): LoadedClassifier {
        val c = TfliteClassifier(context, model, numClasses)
        return object : LoadedClassifier {
            override fun predict(window: Array<FloatArray>) = c.predict(window)
            override fun close() = c.close()
        }
    }
}
