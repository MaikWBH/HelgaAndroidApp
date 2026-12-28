package com.helga.android

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.remote.SyncApi
import com.helga.android.data.remote.ApiProvider
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.remote.dto.AiClassifyResponse
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.recipes.RecipeListViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Rezeptliste: Rezepte ohne Kategorie und Sammel-Einordnung (rezepte A15–A17). */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeListViewModelTest {

    private val api = mockk<SyncApi>()
    private val aiRepository = AiRepository(mockk<ApiProvider> { coEvery { api() } returns api })
    private val repository = mockk<RecipeRepository>(relaxed = true) {
        every { observeAll() } returns flowOf(
            listOf(
                RecipeEntity(id = "r1", mealSlot = "dinner"),
                RecipeEntity(id = "r2", proteinType = "fisch", mealSlot = "dinner"),
                RecipeEntity(id = "r3", proteinType = "süß", mealSlot = "dinner"),
                RecipeEntity(id = "r4", proteinType = "fisch", mealSlot = "other"),
            ),
        )
        every { observeTagRows() } returns flowOf(emptyList())
    }
    private val preferences = mockk<AppPreferences>(relaxed = true) {
        every { pinnedRecipeTags } returns flowOf(emptySet())
    }
    private lateinit var viewModel: RecipeListViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = RecipeListViewModel(repository, mockk(relaxed = true), mockk<SyncScheduler>(relaxed = true), aiRepository, preferences)
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `recipes without category are offered for classification`() = runTest {
        assertEquals(listOf("r1", "r3"), viewModel.uncategorizedRecipes.first { it.isNotEmpty() }.map { it.id })
    }

    @Test fun `unclassified now also means without category`() = runTest {
        assertEquals(listOf("r1", "r3", "r4"), viewModel.unclassifiedRecipes.first { it.isNotEmpty() }.map { it.id })
    }

    @Test fun `batch classification fills only empty fields`() = runTest {
        coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", mealSlot = "dinner", cuisine = "italienisch")
        coEvery { api.classifyRecipe(any()) } returns AiClassifyResponse(proteinType = "vegan", cuisine = "mediterran", mealSlot = "lunch")
        viewModel.classifyBatch(listOf("r1"))
        advanceUntilIdle()
        coVerify { repository.upsertLocal(match { it.proteinType == "vegan" && it.cuisine == "italienisch" && it.mealSlot == "dinner" }) }
    }
}
