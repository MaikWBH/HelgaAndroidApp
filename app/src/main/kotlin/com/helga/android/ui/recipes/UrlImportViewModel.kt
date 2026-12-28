package com.helga.android.ui.recipes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.repository.ImportOutcome
import com.helga.android.data.repository.ImportedRecipeSaver
import com.helga.android.ui.common.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UrlImportState(
    val url: String = "",
    /** null = noch kein Import gestartet (Idle). */
    val status: UiState<ImportedRecipeDto>? = null,
    val isSaving: Boolean = false,
)

@HiltViewModel
class UrlImportViewModel @Inject constructor(
    private val aiRepository: AiRepository,
    private val saver: ImportedRecipeSaver,
) : ViewModel() {

    private val _state = MutableStateFlow(UrlImportState())
    val state: StateFlow<UrlImportState> = _state.asStateFlow()

    fun setUrl(url: String) = _state.update { it.copy(url = url, status = null) }

    fun prefillUrl(url: String) {
        if (_state.value.url.isBlank()) _state.update { it.copy(url = url) }
    }

    fun import() {
        val url = _state.value.url.trim()
        if (url.isBlank()) return
        _state.update { it.copy(status = UiState.Loading) }
        viewModelScope.launch {
            val status = when (val outcome = aiRepository.importFromUrl(url)) {
                is ImportOutcome.Success -> UiState.Success(outcome.recipe)
                is ImportOutcome.Error -> UiState.Error(outcome.message)
            }
            _state.update { it.copy(status = status) }
        }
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
