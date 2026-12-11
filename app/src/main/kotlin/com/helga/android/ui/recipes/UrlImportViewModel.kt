package com.helga.android.ui.recipes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.remote.SyncApiFactory
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.remote.dto.UrlImportRequest
import com.helga.android.data.repository.ImportedRecipeSaver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

sealed interface ImportStatus {
    data object Idle : ImportStatus
    data object Loading : ImportStatus
    data class Success(val recipe: ImportedRecipeDto) : ImportStatus
    data class Error(val message: String) : ImportStatus
}

data class UrlImportState(
    val url: String = "",
    val status: ImportStatus = ImportStatus.Idle,
    val isSaving: Boolean = false,
)

@HiltViewModel
class UrlImportViewModel @Inject constructor(
    private val apiFactory: SyncApiFactory,
    private val saver: ImportedRecipeSaver,
) : ViewModel() {

    private val _state = MutableStateFlow(UrlImportState())
    val state: StateFlow<UrlImportState> = _state.asStateFlow()

    fun setUrl(url: String) = _state.update { it.copy(url = url, status = ImportStatus.Idle) }

    fun prefillUrl(url: String) {
        if (_state.value.url.isBlank()) _state.update { it.copy(url = url) }
    }

    fun import() {
        val url = _state.value.url.trim()
        if (url.isBlank()) return
        _state.update { it.copy(status = ImportStatus.Loading) }
        viewModelScope.launch {
            try {
                val api = apiFactory.api()
                val result = api.importFromUrl(UrlImportRequest(url))
                _state.update { it.copy(status = ImportStatus.Success(result)) }
            } catch (e: HttpException) {
                val detail = e.response()?.errorBody()?.string()?.let(::extractErrorDetail)
                _state.update {
                    it.copy(status = ImportStatus.Error(detail ?: "Import fehlgeschlagen (Fehler ${e.code()})"))
                }
            } catch (e: IOException) {
                _state.update { it.copy(status = ImportStatus.Error("Server nicht erreichbar")) }
            } catch (e: Exception) {
                _state.update { it.copy(status = ImportStatus.Error(e.message ?: "Unbekannter Fehler")) }
            }
        }
    }

    /** Extrahiert das `detail`-Feld aus einer FastAPI-Fehlerantwort, z. B. `{"detail": "..."}`. */
    private fun extractErrorDetail(body: String): String? = try {
        JSONObject(body).optString("detail").ifBlank { null }
    } catch (_: Exception) {
        null
    }

    fun save(recipe: ImportedRecipeDto, onSuccess: () -> Unit) {
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            saver.save(recipe)
            _state.update { it.copy(isSaving = false) }
            onSuccess()
        }
    }
}
