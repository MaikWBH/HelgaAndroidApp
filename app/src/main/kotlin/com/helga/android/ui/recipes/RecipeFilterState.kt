package com.helga.android.ui.recipes

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.RecipeCategory
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.RecipeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Gemeinsamer Zustand der Rezeptsuche für Rezeptliste und Rezeptauswahl im Wochenplan
 * (rezepte A15/A16): Auswahl, Tag-Übersicht, angeheftete Tags und das gefilterte Ergebnis.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeFilterState(
    private val scope: CoroutineScope,
    private val repository: RecipeRepository,
    private val preferences: AppPreferences,
) {
    private val _selection = MutableStateFlow(RecipeFilterSelection())
    val selection: StateFlow<RecipeFilterSelection> = _selection.asStateFlow()

    private val tagRows = repository.observeTagRows()

    val tagOverview: StateFlow<List<TagCount>> = tagRows.map(::tagOverview)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pinnedTags: StateFlow<Set<String>> = preferences.pinnedRecipeTags
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val quickTags: StateFlow<List<TagCount>> = combine(
        tagOverview, pinnedTags, _selection.map { it.tagKeys }.distinctUntilChanged(),
    ) { overview, pinned, selected -> quickTags(overview, pinned, selected) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Rezept-IDs, deren Tags oder Zutaten die Suchanfrage enthalten — per Room-Query statt
    // In-Memory-Join, da Tags/Zutaten in Nebentabellen liegen (rezepte A5).
    private val searchMatchIds = _selection.map { it.query }.distinctUntilChanged().flatMapLatest { query ->
        if (query.isBlank()) flowOf(emptySet())
        else repository.observeRecipeIdsByTagOrIngredientSearch(query).map { it.toSet() }
    }

    val recipes: StateFlow<List<RecipeEntity>> = combine(
        repository.observeAll(),
        tagRows.map(::tagKeysByRecipe),
        _selection,
        searchMatchIds,
    ) { all, tagKeys, selection, matchIds -> filterRecipes(all, tagKeys, selection, matchIds) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Es gibt überhaupt Rezepte — unterscheidet „Noch keine Rezepte“ von „Keine Treffer“. */
    val hasRecipes: StateFlow<Boolean> = repository.observeAll().map { it.isNotEmpty() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    fun setQuery(query: String) = _selection.update { it.copy(query = query) }

    fun toggleCategory(category: RecipeCategory) = _selection.update {
        it.copy(categories = if (category in it.categories) it.categories - category else it.categories + category)
    }

    fun toggleTag(key: String) = _selection.update {
        it.copy(tagKeys = if (key in it.tagKeys) it.tagKeys - key else it.tagKeys + key)
    }

    fun toggleFavorites() = _selection.update { it.copy(favoritesOnly = !it.favoritesOnly) }

    fun setSort(sort: SortOrder) = _selection.update { it.copy(sort = sort) }

    /** Setzt alles zurück außer der Sortierung — die ist kein Filter. */
    fun reset() = _selection.update { RecipeFilterSelection(sort = it.sort) }

    fun setPinned(key: String, pinned: Boolean) {
        scope.launch { preferences.setRecipeTagPinned(key, pinned) }
    }
}
