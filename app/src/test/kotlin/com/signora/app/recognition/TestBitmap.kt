package com.signora.app.recognition

import android.graphics.Bitmap

/** Bitmap из android.jar на JVM не создать обычным способом: кадр без пикселей, подделки распознавателя его не читают. */
internal fun emptyTestBitmap(): Bitmap {
    val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
    val unsafe = field.get(null)
    return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
}
