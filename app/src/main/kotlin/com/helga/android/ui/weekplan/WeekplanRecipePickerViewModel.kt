package com.helga.android.ui.weekplan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.model.CookedAgo
import com.helga.android.data.model.cookedAgo
import com.helga.android.data.repository.CookedStatsRepository
import com.helga.android.data.repository.RecipeRepository
import java.time.LocalDate
import com.helga.android.data.repository.WeekplanRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.recipes.RecipeFilterState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WeekplanRecipePickerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val recipeRepository: RecipeRepository,
    private val weekplanRepository: WeekplanRepository,
    private val syncScheduler: SyncScheduler,
    preferences: AppPreferences,
    cookedStatsRepository: CookedStatsRepository,
) : ViewModel() {

    val dayId: String = checkNotNull(savedStateHandle["dayId"])

    /** Suche, Kategorien, Tags und Sortierung wie in der Rezeptliste (rezepte A15). */
    val filter = RecipeFilterState(viewModelScope, recipeRepository, preferences)

    val serverUrl: StateFlow<String> = preferences.connection
        .map { it.serverUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    /** Wie lange das Rezept her ist (rezepte A13) — nur Rezepte, die schon gekocht wurden. */
    val lastCooked: StateFlow<Map<String, CookedAgo>> = cookedStatsRepository.observeAll()
        .map { stats ->
            val today = LocalDate.now()
            stats.mapValues { cookedAgo(it.value.lastCooked, today) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun addRecipe(recipeId: String) {
        viewModelScope.launch {
            weekplanRepository.addRecipe(dayId, recipeId)
            syncScheduler.triggerOneShot()
        }
    }

}
