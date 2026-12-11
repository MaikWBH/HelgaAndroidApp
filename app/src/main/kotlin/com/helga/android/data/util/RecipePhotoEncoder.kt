package com.helga.android.data.util

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Liest ein Rezeptfoto aufrecht ein und kodiert es für die KI (rezepte A14). */
@Singleton
class RecipePhotoEncoder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** `null`, wenn das Bild fehlt oder sich nicht lesen lässt (auch bei abgelaufener Freigabe). */
    suspend fun encode(uri: String): String? = withContext(Dispatchers.IO) {
        try {
            ReceiptImagePreprocessor.loadUprightBitmap(context, Uri.parse(uri), maxDim = MAX_DIM)
                ?.let { AiImageEncoder.encodeJpegBase64(it, MAX_DIM, QUALITY) }
        } catch (_: SecurityException) {
            null
        } catch (_: java.io.IOException) {
            null
        }
    }

    private companion object {
        const val MAX_DIM = 1600
        const val QUALITY = 85
    }
}
