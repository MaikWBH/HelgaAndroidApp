package com.helga.android.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import com.helga.android.data.local.dao.ReceiptDao
import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.util.ImageUrls
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Download-Pendant zu [ImageUploadWorker] (sync A4): lädt Bilder, die bereits auf dem Server
 * liegen (`imagePath` gesetzt) aber auf diesem Gerät noch nicht lokal gecacht sind
 * (`localImageUri` leer), proaktiv in Coils Disk-Cache — sonst wären sie auf einem neuen/zweiten
 * Gerät erst offline sichtbar, nachdem die jeweilige Detailansicht schon einmal online geöffnet
 * wurde. Schreibt bewusst nicht in `localImageUri` zurück: dieses Feld markiert für
 * [ImageUploadWorker], dass ein Bild noch hochgeladen werden muss — ein heruntergeladenes Bild,
 * das schon auf dem Server liegt, darf dort nicht erneut landen.
 */
@HiltWorker
class ImageDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val recipeDao: RecipeDao,
    private val receiptDao: ReceiptDao,
    private val preferences: AppPreferences,
) : CoroutineWorker(context, params) {

    // diskCache/openSnapshot sind in Coil 2 als experimentell markiert.
    @OptIn(ExperimentalCoilApi::class)
    override suspend fun doWork(): Result {
        val conn = preferences.currentConnection()
        if (!conn.isConfigured) return Result.success()

        val recipeImagePaths = recipeDao.recipesNeedingImageDownload().map { it.imagePath }
        val receiptImagePaths = receiptDao.receiptsNeedingImageDownload().map { it.imagePath }
        val imagePaths = (recipeImagePaths + receiptImagePaths).distinct()
        if (imagePaths.isEmpty()) return Result.success()

        val loader = applicationContext.imageLoader
        val urls = imagePaths.map { ImageUrls.serverImageUrl(conn.serverUrl, it) }
        val retry = prefetchImages(
            urls = urls,
            // sync A5: Was schon im Cache liegt, nicht erneut laden. Snapshot immer schließen.
            isCached = { url -> loader.diskCache?.openSnapshot(url)?.use { true } ?: false },
            fetch = { url ->
                val request = ImageRequest.Builder(applicationContext)
                    .data(url)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
                (loader.execute(request) as? ErrorResult)?.throwable
            },
        )
        return if (retry) Result.retry() else Result.success()
    }
}
