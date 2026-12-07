package com.helga.android

import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.repository.RecipeRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Sterne werden als lokale Änderung gespeichert (rezepte A11). */
class RecipeRepositoryRatingTest {

    private val recipeDao = mockk<RecipeDao>(relaxed = true)
    private val repository = RecipeRepository(
        recipeDao = recipeDao,
        recipeFeedbackDao = mockk(relaxed = true),
        shoppingRepository = mockk(relaxed = true),
    )

    @Test
    fun `setRating stores the stars as a local change`() = runTest {
        repository.setRating("r1", 4)
        coVerify { recipeDao.updateRating("r1", 4, any()) }
    }

    @Test
    fun `setRating keeps the value between zero and five`() = runTest {
        repository.setRating("r1", 9)
        repository.setRating("r2", -1)
        coVerify { recipeDao.updateRating("r1", 5, any()) }
        coVerify { recipeDao.updateRating("r2", 0, any()) }
    }
}
