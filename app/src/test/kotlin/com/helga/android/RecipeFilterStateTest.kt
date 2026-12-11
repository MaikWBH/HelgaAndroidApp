package com.helga.android

import com.helga.android.data.local.dao.TagRow
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.RecipeCategory
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.ui.recipes.RecipeFilterSelection
import com.helga.android.ui.recipes.RecipeFilterState
import com.helga.android.ui.recipes.SortOrder
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gemeinsamer Filter-Zustand von Rezeptliste und Rezeptauswahl (rezepte A15/A16). */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeFilterStateTest {

    private val repository = mockk<RecipeRepository>(relaxed = true) {
        every { observeAll() } returns flowOf(
            listOf(
                RecipeEntity(id = "lachs", name = "Lachs", proteinType = "fisch"),
                RecipeEntity(id = "suppe", name = "Suppe", proteinType = "vegan"),
            ),
        )
        every { observeTagRows() } returns flowOf(listOf(TagRow("suppe", "Zucchini"), TagRow("lachs", "Pasta")))
        every { observeRecipeIdsByTagOrIngredientSearch("linsen") } returns flowOf(listOf("suppe"))
    }
    private val preferences = mockk<AppPreferences>(relaxed = true) {
        every { pinnedRecipeTags } returns flowOf(setOf("zucchini"))
    }

    @Test fun `choosing Fisch shows only fish recipes`() = runTest {
        val state = RecipeFilterState(backgroundScope, repository, preferences)
        state.toggleCategory(RecipeCategory.FISH)
        assertEquals(listOf("lachs"), state.recipes.first { it.size == 1 }.map { it.id })
    }

    @Test fun `search still finds ingredients and tags`() = runTest {
        val state = RecipeFilterState(backgroundScope, repository, preferences)
        state.setQuery("linsen")
        assertEquals(listOf("suppe"), state.recipes.first { it.size == 1 }.map { it.id })
    }

    @Test fun `pinned tags of this phone come first`() = runTest {
        val state = RecipeFilterState(backgroundScope, repository, preferences)
        assertEquals(listOf("zucchini", "pasta"), state.quickTags.first { it.size == 2 }.map { it.key })
    }

    @Test fun `pinning is stored on this phone`() = runTest {
        RecipeFilterState(backgroundScope, repository, preferences).setPinned("pasta", true)
        runCurrent()
        coVerify { preferences.setRecipeTagPinned("pasta", true) }
    }

    @Test fun `reset clears everything but the sort order`() = runTest {
        val state = RecipeFilterState(backgroundScope, repository, preferences)
        state.setSort(SortOrder.RATING); state.toggleCategory(RecipeCategory.FISH); state.toggleTag("pasta")
        state.toggleFavorites(); state.setQuery("x")
        state.reset()
        assertEquals(RecipeFilterSelection(sort = SortOrder.RATING), state.selection.value)
    }

    @Test fun `an empty filter result is not an empty recipe book`() = runTest {
        val state = RecipeFilterState(backgroundScope, repository, preferences)
        state.recipes.first { it.isNotEmpty() }
        state.toggleCategory(RecipeCategory.MEAT)
        state.recipes.first { it.isEmpty() }
        assertTrue(state.hasRecipes.first { it })
    }
}
