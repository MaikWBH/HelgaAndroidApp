package com.helga.android

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.remote.SyncApi
import com.helga.android.data.remote.SyncApiFactory
import com.helga.android.data.remote.dto.AiClassifyResponse
import com.helga.android.data.remote.dto.ImportedIngredientDto
import com.helga.android.data.remote.dto.ImportedInstructionDto
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.repository.ImportedRecipeSaver
import com.helga.android.data.repository.RecipeClassifier
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.repository.toNewRecipe
import com.helga.android.data.repository.keepingLateClassification
import com.helga.android.data.repository.withClassification
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.recipes.UrlImportViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Gemeinsamer Speicherweg der Importe und Einordnung im Hintergrund (rezepte A14). */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportedRecipeSaverTest {

    private val api = mockk<SyncApi>()
    private val apiFactory = mockk<SyncApiFactory> { coEvery { api() } returns api }
    private val repository = mockk<RecipeRepository>(relaxed = true)
    private val syncScheduler = mockk<SyncScheduler>(relaxed = true)
    private val classifier = mockk<RecipeClassifier>(relaxed = true)
    private val saver = ImportedRecipeSaver(repository, classifier, syncScheduler)

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `meal slot from the import is kept`() {
        assertEquals("dinner", ImportedRecipeDto(name = "A", mealSlot = "dinner").toNewRecipe().recipe.mealSlot)
        assertEquals("other", ImportedRecipeDto(name = "A", mealSlot = "").toNewRecipe().recipe.mealSlot)
    }

    @Test fun `ingredients from 0, steps from 1, all linked to the recipe`() {
        val ids = generateSequence(1) { it + 1 }.map { "id$it" }.iterator()
        val new = ImportedRecipeDto(
            name = "A",
            ingredients = listOf(ImportedIngredientDto(food = "Mehl"), ImportedIngredientDto(food = "Ei")),
            instructions = listOf(ImportedInstructionDto(text = "Rühren")),
            tags = listOf("Kuchen"),
        ).toNewRecipe(now = 5L, newId = { ids.next() })
        assertEquals(Triple("id1", "id1", 5L), Triple(new.recipe.id, new.recipe.slug, new.recipe.createdAt))
        assertEquals(listOf(0, 1), new.ingredients.map { it.position })
        assertEquals(listOf(1), new.instructions.map { it.position })
        val links = new.ingredients.map { it.recipeId } + new.instructions.map { it.recipeId } + new.tags.map { it.recipeId }
        assertEquals(setOf("id1"), links.toSet())
    }

    @Test fun `classification fills only empty fields`() {
        val merged = RecipeEntity(id = "r1", proteinType = "fisch", mealSlot = "other")
            .withClassification(AiClassifyResponse(proteinType = "vegan", mealSlot = "dinner", effort = "schnell", seasonFit = "winter"))
        assertEquals(
            listOf("fisch", "dinner", "schnell", "", "winter"),
            listOf(merged.proteinType, merged.mealSlot, merged.effort, merged.cuisine, merged.seasonFit),
        )
    }

    @Test fun `fully classified imports skip the extra request`() = runTest {
        saver.save(ImportedRecipeDto(name = "A", proteinType = "fisch", effort = "schnell", cuisine = "deutsch", mealSlot = "dinner", seasonFit = "winter"))
        coVerify { repository.saveRecipe(any(), any(), any(), any()) }
        verify { syncScheduler.triggerOneShot() }
        verify(exactly = 0) { classifier.classifyInBackground(any(), any(), any()) }
    }

    @Test fun `classification survives leaving the screen`() = runTest {
        val real = RecipeClassifier(apiFactory, repository, syncScheduler, CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)))
        coEvery { api.classifyRecipe(any()) } coAnswers { delay(5_000); AiClassifyResponse(proteinType = "vegan") }
        coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", name = "Suppe")
        val screen = CoroutineScope(StandardTestDispatcher(testScheduler))
        screen.launch { real.classifyInBackground(RecipeEntity(id = "r1", name = "Suppe"), emptyList(), emptyList()) }
        runCurrent()
        screen.cancel()
        advanceUntilIdle()
        coVerify { repository.upsertLocal(match { it.id == "r1" && it.proteinType == "vegan" }) }
    }

    @Test fun `late classification keeps edits made in the meantime`() = runTest {
        val real = RecipeClassifier(apiFactory, repository, syncScheduler, CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)))
        coEvery { api.classifyRecipe(any()) } returns AiClassifyResponse(proteinType = "vegan", effort = "schnell")
        coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", name = "Neuer Name", proteinType = "fisch")
        real.classifyInBackground(RecipeEntity(id = "r1", name = "Suppe"), emptyList(), emptyList())
        advanceUntilIdle()
        coVerify { repository.upsertLocal(match { it.name == "Neuer Name" && it.proteinType == "fisch" && it.effort == "schnell" }) }
    }

    @Test fun `url import saves through the shared saver and then closes`() = runTest {
        val sharedSaver = mockk<ImportedRecipeSaver> { coEvery { save(any()) } returns "r1" }
        var closed = false
        UrlImportViewModel(com.helga.android.data.repository.AiRepository(apiFactory), sharedSaver).save(ImportedRecipeDto(name = "A")) { closed = true }
        coVerify { sharedSaver.save(ImportedRecipeDto(name = "A")) }
        assertTrue(closed)
    }

    @Test fun `batch classification replaces an unknown category value`() {
        val merged = RecipeEntity(id = "r1", proteinType = "süß", cuisine = "deutsch")
            .withClassification(AiClassifyResponse(proteinType = "fleisch", cuisine = "italienisch"))
        assertEquals(listOf("fleisch", "deutsch"), listOf(merged.proteinType, merged.cuisine))
    }

    @Test fun `saving an edit keeps classification that arrived while the form was open`() {
        val loaded = RecipeEntity(id = "r1", name = "Suppe", mealSlot = "other")
        val current = loaded.copy(proteinType = "vegan", effort = "schnell", mealSlot = "dinner")
        val form = loaded.copy(name = "Neue Suppe", effort = "aufwendig")
        val saved = form.keepingLateClassification(loaded, current)
        assertEquals(
            listOf("Neue Suppe", "vegan", "aufwendig", "dinner"),
            listOf(saved.name, saved.proteinType, saved.effort, saved.mealSlot),
        )
    }
}
