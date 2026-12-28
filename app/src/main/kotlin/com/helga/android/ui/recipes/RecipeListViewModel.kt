package com.helga.android.ui.recipes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.remote.dto.AiClassifyRequest
import com.helga.android.data.model.recipeCategoryOf
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.repository.withClassification
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.data.sync.SyncStatus
import com.helga.android.data.sync.SyncStatusHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class RecipeListViewModel @Inject constructor(
    private val repository: RecipeRepository,
    syncStatusHolder: SyncStatusHolder,
    private val syncScheduler: SyncScheduler,
    private val aiRepository: AiRepository,
    private val preferences: AppPreferences,
) : ViewModel() {

    /** Suche, Kategorien, Tags und Sortierung der Liste (rezepte A15). */
    val filter = RecipeFilterState(viewModelScope, repository, preferences)

    val serverUrl: StateFlow<String> = preferences.connection
        .map { it.serverUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val syncStatus: StateFlow<SyncStatus> = syncStatusHolder.status

    fun refresh() = syncScheduler.triggerOneShot()

    // ── Klassifizierung ──────────────────────────────────────────────────────

    data class UnclassifiedRecipe(val id: String, val name: String)

    /** Rezepte ohne Kategorie (Fleisch/Fisch/Vegetarisch/Vegan) — erscheinen unter keinem der vier Chips. */
    val uncategorizedRecipes: StateFlow<List<UnclassifiedRecipe>> = repository.observeAll()
        .map { recipes ->
            recipes.filter { it.deleted == 0 && recipeCategoryOf(it.proteinType) == null }
                .map { UnclassifiedRecipe(it.id, it.name.ifBlank { it.slug }) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Ohne Mahlzeit **oder** ohne Kategorie — das, was „Alle klassifizieren“ anbietet. */
    val unclassifiedRecipes: StateFlow<List<UnclassifiedRecipe>> = repository.observeAll()
        .map { recipes ->
            recipes.filter { it.deleted == 0 && (it.mealSlot == "other" || recipeCategoryOf(it.proteinType) == null) }
                .map { UnclassifiedRecipe(it.id, it.name.ifBlank { it.slug }) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val unclassifiedCount: StateFlow<Int> = unclassifiedRecipes
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun classifyBatch(recipeIds: List<String>, onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }) {
        if (recipeIds.isEmpty()) return
        viewModelScope.launch {
            for ((idx, recipeId) in recipeIds.withIndex()) {
                try {
                    val recipe = repository.findById(recipeId) ?: continue
                    val ingredients = repository.ingredientsForRecipe(recipeId).map { it.food }
                    val tags = repository.tagsByRecipeId(recipeId).map { it.name }

                    val result = aiRepository.classifyRecipe(
                        AiClassifyRequest(
                            name = recipe.name,
                            description = recipe.description,
                            tags = tags,
                            ingredients = ingredients,
                        )
                    )
                    repository.upsertLocal(recipe.withClassification(result))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Fehler bei Klassifizierung von $recipeId")
                }
                onProgress(idx + 1, recipeIds.size)
                delay(100) // Rate-Limiting
            }
            syncScheduler.triggerOneShot()
        }
    }
}
