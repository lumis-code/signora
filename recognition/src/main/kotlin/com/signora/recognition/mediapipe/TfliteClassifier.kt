package com.signora.recognition.mediapipe

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/** Модель жестов из assets (ml/train/train.py -> model.tflite). Вход (1, frames, 204), выход вероятности. */
class TfliteClassifier(context: Context, assetPath: String, private val numClasses: Int) : Classifier, AutoCloseable {
    private val interpreter = Interpreter(load(context, assetPath), Interpreter.Options().setNumThreads(2))

    override fun predict(window: Array<FloatArray>): FloatArray {
        val output = Array(1) { FloatArray(numClasses) }
        interpreter.run(arrayOf(window), output)
        return output[0]
    }

    override fun close() = interpreter.close()

    private fun load(context: Context, path: String): MappedByteBuffer =
        context.assets.openFd(path).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use {
                it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
}
