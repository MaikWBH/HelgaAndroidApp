package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.CookedAgo
import com.helga.android.data.model.CookedLine
import com.helga.android.data.model.CookedStat
import com.helga.android.data.repository.CookedStatsRepository
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.ui.recipes.RecipeDetailViewModel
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
import java.time.LocalDate

/** „Zuletzt gekocht“ im Rezeptdetail und in der Rezeptauswahl (rezepte A13). */
@OptIn(ExperimentalCoroutinesApi::class)
class CookedDisplayTest {

    private val cookedStatsRepository = mockk<CookedStatsRepository>()
    private val repository = mockk<RecipeRepository>(relaxed = true) {
        every { observeById("r1") } returns flowOf(RecipeEntity(id = "r1"))
        every { observeIngredients("r1") } returns flowOf(emptyList())
        every { observeInstructions("r1") } returns flowOf(emptyList())
        every { observeTags("r1") } returns flowOf(emptyList())
        every { observeAll() } returns flowOf(emptyList())
        every { observeAllTagNames() } returns flowOf(emptyList())
    }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun detailViewModel() = RecipeDetailViewModel(
        SavedStateHandle(mapOf("recipeId" to "r1")),
        repository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        cookedStatsRepository,
    )

    private fun pickerViewModel() = WeekplanRecipePickerViewModel(
        SavedStateHandle(mapOf("dayId" to "d1")),
        repository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        cookedStatsRepository,
    )

    @Test fun `detail shows last cooking and count`() = runTest {
        every { cookedStatsRepository.observe("r1", any()) } returns flowOf(CookedStat(LocalDate.now().minusDays(21), 7))
        assertEquals(CookedLine.Last(CookedAgo.Weeks(3), 7), detailViewModel().cooked.first { it != null })
    }

    @Test fun `detail without cooking says never`() = runTest {
        every { cookedStatsRepository.observe("r1", any()) } returns flowOf(null)
        assertEquals(CookedLine.Never, detailViewModel().cooked.first { it != null })
    }

    @Test fun `picker labels only cooked recipes`() = runTest {
        every { cookedStatsRepository.observeAll(any()) } returns flowOf(mapOf("r1" to CookedStat(LocalDate.now().minusDays(1), 3)))
        assertEquals(mapOf("r1" to CookedAgo.Yesterday), pickerViewModel().lastCooked.first { it.isNotEmpty() })
    }
}
