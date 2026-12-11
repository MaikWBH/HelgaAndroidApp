package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.TagEntity
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.CookedStatsRepository
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.ui.recipes.RecipeDetailViewModel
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

/** Höchstens fünf Tags im Rezept (rezepte A16). */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeDetailTagsTest {

    private val repository = mockk<RecipeRepository>(relaxed = true) {
        every { observeById("r1") } returns flowOf(RecipeEntity(id = "r1"))
        every { observeIngredients("r1") } returns flowOf(emptyList())
        every { observeInstructions("r1") } returns flowOf(emptyList())
        every { observeTags("r1") } returns flowOf((1..7).map { TagEntity(id = "t$it", recipeId = "r1", name = "T$it") })
        every { observeTagRows() } returns flowOf(emptyList())
    }
    private val preferences = mockk<AppPreferences>(relaxed = true) {
        every { pinnedRecipeTags } returns flowOf(setOf("t7"))
    }
    private val cookedStats = mockk<CookedStatsRepository> { every { observe("r1", any()) } returns flowOf(null) }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `detail shows at most five tags`() = runTest {
        val viewModel = RecipeDetailViewModel(
            SavedStateHandle(mapOf("recipeId" to "r1")),
            repository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), preferences, mockk(relaxed = true), mockk(relaxed = true), cookedStats,
        )
        val tags = viewModel.shownTags.first { it.visible.isNotEmpty() }
        assertEquals(listOf("T7", "T1", "T2", "T3", "T4"), tags.visible)
        assertEquals(listOf("T5", "T6"), tags.hidden)
    }
}
