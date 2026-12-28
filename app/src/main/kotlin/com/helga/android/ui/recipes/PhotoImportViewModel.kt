package com.helga.android.ui.recipes

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.R
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.repository.ImportedRecipeSaver
import com.helga.android.data.repository.PhotoImportOutcome
import com.helga.android.data.util.RecipePhotoEncoder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PhotoImportStatus {
    data object Idle : PhotoImportStatus
    data object Reading : PhotoImportStatus
    data class Success(val recipe: ImportedRecipeDto) : PhotoImportStatus
    data class Failed(@StringRes val message: Int, val detail: String? = null) : PhotoImportStatus
}

data class PhotoImportState(
    val photos: List<String> = emptyList(),
    val status: PhotoImportStatus = PhotoImportStatus.Idle,
    val isSaving: Boolean = false,
)

/** Rezept abfotografieren (rezepte A14): bis zu drei Fotos → Server liest sie in einem Aufruf. */
@HiltViewModel
class PhotoImportViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val aiRepository: AiRepository,
    private val encoder: RecipePhotoEncoder,
    private val saver: ImportedRecipeSaver,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PhotoImportState(photos = savedStateHandle.get<ArrayList<String>>(KEY_PHOTOS).orEmpty())
    )
    val state: StateFlow<PhotoImportState> = _state.asStateFlow()

    fun addPhotos(uris: List<String>) {
        val merged = (_state.value.photos + uris).distinct().take(MAX_PHOTOS)
        setPhotos(merged)
    }

    fun removePhoto(uri: String) = setPhotos(_state.value.photos - uri)

    private fun setPhotos(photos: List<String>) {
        savedStateHandle[KEY_PHOTOS] = ArrayList(photos)
        _state.update { it.copy(photos = photos, status = PhotoImportStatus.Idle) }
    }

    fun recognize() {
        val photos = _state.value.photos
        if (photos.isEmpty() || _state.value.status == PhotoImportStatus.Reading) return
        _state.update { it.copy(status = PhotoImportStatus.Reading) }
        viewModelScope.launch {
            val encoded = photos.map { encoder.encode(it) ?: return@launch fail(R.string.photo_import_unreadable) }
            when (val outcome = aiRepository.importFromPhotos(encoded)) {
                is PhotoImportOutcome.Success ->
                    _state.update { it.copy(status = PhotoImportStatus.Success(outcome.recipe)) }
                PhotoImportOutcome.ServerTooOld -> fail(R.string.photo_import_server_too_old)
                PhotoImportOutcome.Unreachable -> fail(R.string.photo_import_unreachable)
                is PhotoImportOutcome.Failed -> fail(R.string.photo_import_failed, outcome.detail)
            }
        }
    }

    private fun fail(@StringRes message: Int, detail: String? = null) =
        _state.update { it.copy(status = PhotoImportStatus.Failed(message, detail)) }

    fun save(recipe: ImportedRecipeDto, onSaved: (String) -> Unit) {
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val id = saver.save(recipe)
            _state.update { it.copy(isSaving = false) }
            onSaved(id)
        }
    }

    private companion object {
        const val KEY_PHOTOS = "photos"
        const val MAX_PHOTOS = 3
    }
}
