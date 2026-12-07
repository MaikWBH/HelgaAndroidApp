package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.cooking.CookingTimerManager
import com.helga.android.data.local.dao.RecipeHistoryDao
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.recipes.RecipeCookViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** „Wie war's?" nach dem Kochen setzt die Sterne des Rezepts (rezepte A11, Frage 9). */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeCookViewModelTest {

    private val repository = mockk<RecipeRepository>(relaxed = true) {
        every { observeById("r1") } returns flowOf(RecipeEntity(id = "r1", rating = 4))
        every { observeInstructions("r1") } returns flowOf(emptyList())
        every { observeIngredients("r1") } returns flowOf(emptyList())
    }
    private val recipeHistoryDao = mockk<RecipeHistoryDao>(relaxed = true) {
        coEvery { markCooked(any(), any(), any()) } returns 1
    }
    private val timerManager = mockk<CookingTimerManager>(relaxed = true) {
        every { activeTimers } returns MutableStateFlow(emptyList())
    }
    private val syncScheduler = mockk<SyncScheduler>(relaxed = true)
    private lateinit var viewModel: RecipeCookViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = RecipeCookViewModel(
            SavedStateHandle(mapOf("recipeId" to "r1")),
            repository,
            recipeHistoryDao,
            syncScheduler,
            timerManager,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `cooking with stars sets the rating and records cooking`() = runTest {
        viewModel.confirmCooked(stars = 2)
        coVerify { recipeHistoryDao.markCooked("r1", any(), any()) }
        coVerify { repository.setRating("r1", 2) }
        verify { syncScheduler.triggerOneShot() }
    }

    @Test
    fun `cook dialog stars set the rating even when it is already set`() = runTest {
        viewModel.confirmCooked(stars = 4)
        coVerify { repository.setRating("r1", 4) }
    }

    @Test
    fun `skipping the rating keeps the stars and still records cooking`() = runTest {
        viewModel.confirmCooked(stars = 0)
        coVerify { recipeHistoryDao.markCooked("r1", any(), any()) }
        coVerify(exactly = 0) { repository.setRating(any(), any()) }
    }
}
