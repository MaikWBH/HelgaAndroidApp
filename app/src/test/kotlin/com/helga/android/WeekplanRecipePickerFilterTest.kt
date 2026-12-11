package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.local.dao.TagRow
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.CookedStatsRepository
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.ui.weekplan.WeekplanRecipePickerViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Die Rezeptauswahl im Wochenplan filtert wie die Rezeptliste (rezepte A15). */
@OptIn(ExperimentalCoroutinesApi::class)
class WeekplanRecipePickerFilterTest {

    private val recipeRepository = mockk<RecipeRepository>(relaxed = true) {
        every { observeAll() } returns flowOf(
            listOf(
                RecipeEntity(id = "lachs", name = "Lachs", proteinType = "fisch"),
                RecipeEntity(id = "suppe", name = "Suppe", proteinType = "vegan"),
            ),
        )
        every { observeTagRows() } returns flowOf(listOf(TagRow("suppe", "Zucchini")))
        every { observeRecipeIdsByTagOrIngredientSearch("linsen") } returns flowOf(listOf("suppe"))
    }
    private val preferences = mockk<AppPreferences>(relaxed = true) {
        every { pinnedRecipeTags } returns flowOf(emptySet())
    }
    private val cookedStats = mockk<CookedStatsRepository> { every { observeAll(any()) } returns flowOf(emptyMap()) }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `picker search also finds ingredients`() = runTest {
        val viewModel = WeekplanRecipePickerViewModel(
            SavedStateHandle(mapOf("dayId" to "d1")), recipeRepository, mockk(relaxed = true), mockk(relaxed = true),
            preferences, cookedStats,
        )
        viewModel.filter.setQuery("linsen")
        assertEquals(listOf("suppe"), viewModel.filter.recipes.first { it.size == 1 }.map { it.id })
    }
}
