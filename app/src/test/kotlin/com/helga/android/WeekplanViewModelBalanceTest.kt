package com.helga.android

import app.cash.turbine.test
import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.WeekplanRepository
import com.helga.android.ui.weekplan.WeekBalance
import com.helga.android.ui.weekplan.WeekplanViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Die Fleisch/Fisch/Veggie-Zeile der Woche muss Planen, Tauschen und „Rückgängig" folgen
 * (Review wochenplan A17) — diese Aktionen ändern nur `weekplan_recipes`, nicht die Tage.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WeekplanViewModelBalanceTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `week balance follows planned, swapped and undone recipes`() = runTest {
        val day = WeekplanDayEntity(id = "d1", planDate = LocalDate.now().with(DayOfWeek.MONDAY).toString())
        val entries = MutableStateFlow<List<WeekplanRecipeEntity>>(emptyList())
        val repository = mockk<WeekplanRepository>(relaxed = true) {
            every { observeDaysBetween(any(), any()) } returns flowOf(listOf(day))
        }
        val weekplanDao = mockk<WeekplanDao>(relaxed = true) {
            every { observeRecipesForDays(any()) } returns entries
            coEvery { recipesForDay("d1") } answers { entries.value }
        }
        val recipeDao = mockk<RecipeDao>(relaxed = true) {
            every { observeAll() } returns flowOf(
                listOf(RecipeEntity(id = "fish", proteinType = "Fisch"), RecipeEntity(id = "veg", proteinType = "Vegetarisch")),
            )
        }
        val viewModel = WeekplanViewModel(
            repository = repository,
            recipeDao = recipeDao,
            recipeRepository = mockk(relaxed = true),
            recipeHistoryDao = mockk(relaxed = true),
            recipeFeedbackDao = mockk(relaxed = true),
            shoppingDao = mockk(relaxed = true),
            weekplanDao = weekplanDao,
            weekplanSettingsDao = mockk(relaxed = true),
            weekplanConstraintsDao = mockk(relaxed = true),
            preferences = mockk<AppPreferences>(relaxed = true) { every { weekplanDays } returns flowOf(7) },
            syncScheduler = mockk(relaxed = true),
            apiFactory = mockk(relaxed = true),
        )

        viewModel.weekBalance.test {
            assertEquals(WeekBalance(), awaitItem())
            entries.value = listOf(WeekplanRecipeEntity(id = "e1", weekplanDayId = "d1", recipeId = "fish"))
            assertEquals(WeekBalance(fish = 1), awaitItem())
            entries.value = listOf(WeekplanRecipeEntity(id = "e1", weekplanDayId = "d1", recipeId = "veg"))
            assertEquals(WeekBalance(veg = 1), awaitItem())
            entries.value = emptyList()
            assertEquals(WeekBalance(), awaitItem())
        }
    }
}
