package com.helga.android.data.repository

import com.helga.android.data.remote.ApiProvider
import com.helga.android.data.remote.extractErrorDetail
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.remote.dto.PhotoImportImage
import com.helga.android.data.remote.dto.PhotoImportRequest
import com.helga.android.data.remote.dto.UrlImportRequest
import com.helga.android.data.remote.httpErrorDetail
import com.helga.android.data.remote.dto.AiClassifyRequest
import com.helga.android.data.remote.dto.AiClassifyResponse
import com.helga.android.data.remote.dto.AiNutritionRequest
import com.helga.android.data.remote.dto.AiNutritionResponse
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Ergebnis eines URL-Imports: Rezept oder eine anzeigbare Fehlermeldung. */
sealed interface ImportOutcome {
    data class Success(val recipe: ImportedRecipeDto) : ImportOutcome
    data class Error(val message: String) : ImportOutcome
}

/** Ergebnis eines Foto-Imports; der Bildschirm macht daraus die Meldung. */
sealed interface PhotoImportOutcome {
    data class Success(val recipe: ImportedRecipeDto) : PhotoImportOutcome
    data object ServerTooOld : PhotoImportOutcome
    data object Unreachable : PhotoImportOutcome
    data class Failed(val detail: String?) : PhotoImportOutcome
}

/** Kapselt die KI-Aufrufe des Sync-Servers (Klassifikation, Nährwertschätzung). */
@Singleton
class AiRepository @Inject constructor(
    private val apiProvider: ApiProvider,
) {
    suspend fun classifyRecipe(req: AiClassifyRequest): AiClassifyResponse =
        unavailableAsException { apiProvider.api().classifyRecipe(req) }

    suspend fun estimateNutrition(req: AiNutritionRequest): AiNutritionResponse =
        unavailableAsException { apiProvider.api().estimateNutrition(req) }

    /** Netz- und HTTP-Fehler werden zu [AiUnavailableException]; 502 heißt: der Server erreicht die KI nicht. */
    private suspend fun <T> unavailableAsException(call: suspend () -> T): T = try {
        call()
    } catch (e: HttpException) {
        val kind = if (e.code() == 502) AiUnavailableException.Kind.AI_DOWN else AiUnavailableException.Kind.SERVER
        throw AiUnavailableException(kind, e)
    } catch (e: IOException) {
        throw AiUnavailableException(AiUnavailableException.Kind.OFFLINE, e)
    }

    /** Rezept aus Fotos lesen (rezepte A14). */
    suspend fun importFromPhotos(images: List<String>): PhotoImportOutcome = try {
        val request = PhotoImportRequest(images.map { PhotoImportImage(it) })
        PhotoImportOutcome.Success(apiProvider.api().importFromPhotos(request))
    } catch (e: HttpException) {
        if (e.code() == 404) PhotoImportOutcome.ServerTooOld else PhotoImportOutcome.Failed(httpErrorDetail(e))
    } catch (e: IOException) {
        PhotoImportOutcome.Unreachable
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PhotoImportOutcome.Failed(e.message)
    }

    suspend fun importFromUrl(url: String): ImportOutcome = try {
        ImportOutcome.Success(apiProvider.api().importFromUrl(UrlImportRequest(url)))
    } catch (e: HttpException) {
        val detail = e.response()?.errorBody()?.string()?.let(::extractErrorDetail)
        ImportOutcome.Error(detail ?: "Import fehlgeschlagen (Fehler ${e.code()})")
    } catch (e: IOException) {
        ImportOutcome.Error("Server nicht erreichbar")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ImportOutcome.Error(e.message ?: "Unbekannter Fehler")
    }
}
