package com.helga.android.data.util

import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Verkleinert ein Bild auf höchstens `maxDim` Pixel (längste Seite) und kodiert es als Base64-JPEG. */
object AiImageEncoder {
    fun encodeJpegBase64(bitmap: Bitmap, maxDim: Int, quality: Int): String {
        val scaled = downscale(bitmap, maxDim)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun downscale(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / largest
        return Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true
        )
    }
}
