package com.helga.android

import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.NewWeekplanEntry
import com.helga.android.data.model.PlanChange
import com.helga.android.data.model.WeekplanUndo
import com.helga.android.data.repository.WeekplanRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Schreibpfade von „Plan erstellen", Tausch-Knopf, Schloss und „Rückgängig" (wochenplan A17). */
class WeekplanRepositoryPlanTest {

    private val dao = mockk<WeekplanDao>(relaxed = true)
    private val repository = WeekplanRepository(
        dao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

    private fun entry(id: String, dayId: String = "d1", position: Int = 0, locked: Int = 0) = WeekplanRecipeEntity(
        id = id, weekplanDayId = dayId, recipeId = "r-$id", position = position, mealSlot = "dinner",
        isLocked = locked, updatedAt = 1L,
    )

    @Test
    fun `plan change soft-deletes removals and appends additions per day`() = runTest {
        coEvery { dao.maxRecipePosition("d1") } returns 2
        coEvery { dao.maxRecipePosition("d2") } returns null
        val saved = slot<List<WeekplanRecipeEntity>>()
        coEvery { dao.upsertWeekplanRecipes(capture(saved)) } returns Unit
        val removal = entry("old")

        val undo = repository.applyPlanChange(
            PlanChange(
                removals = listOf(removal),
                additions = listOf(
                    NewWeekplanEntry("d1", "a"),
                    NewWeekplanEntry("d1", "b", mealSlot = "lunch"),
                    NewWeekplanEntry("d2", "c"),
                ),
            ),
        )

        coVerify { dao.softDeleteWeekplanRecipe("old", any()) }
        assertEquals(listOf(3, 4, 0), saved.captured.map { it.position })
        assertEquals(listOf("a", "b", "c"), saved.captured.map { it.recipeId })
        assertEquals("lunch", saved.captured[1].mealSlot)
        assertTrue(saved.captured.all { it.dirty == 1 && it.isLocked == 0 && it.updatedAt > 0 })
        assertEquals(WeekplanUndo(restore = listOf(removal), removeIds = saved.captured.map { it.id }), undo)
    }

    @Test
    fun `plan change without additions writes no entries`() = runTest {
        repository.applyPlanChange(PlanChange(removals = listOf(entry("old"))))
        coVerify(exactly = 0) { dao.upsertWeekplanRecipes(any()) }
    }

    @Test
    fun `swap keeps position, meal slot and lock and returns the old entry for undo`() = runTest {
        val saved = slot<WeekplanRecipeEntity>()
        coEvery { dao.upsertWeekplanRecipe(capture(saved)) } returns Unit
        val old = entry("e1", position = 5)

        val undo = repository.replaceRecipe(old, "new")

        assertEquals(old.copy(recipeId = "new", updatedAt = saved.captured.updatedAt, dirty = 1), saved.captured)
        assertTrue(saved.captured.updatedAt > old.updatedAt)
        assertEquals(WeekplanUndo(restore = listOf(old)), undo)
    }

    @Test
    fun `undo removes added entries and restores the old ones with a fresh timestamp`() = runTest {
        val restored = slot<List<WeekplanRecipeEntity>>()
        coEvery { dao.upsertWeekplanRecipes(capture(restored)) } returns Unit

        repository.undo(WeekplanUndo(restore = listOf(entry("old").copy(deleted = 1)), removeIds = listOf("added")))

        coVerify { dao.softDeleteWeekplanRecipe("added", any()) }
        val back = restored.captured.single()
        assertEquals("old", back.id)
        assertEquals(0, back.deleted)
        assertEquals(1, back.dirty)
        assertTrue(back.updatedAt > 1L)
    }

    @Test
    fun `lock flag is written as 1 and 0`() = runTest {
        repository.setRecipeLocked(entry("e1"), locked = true)
        repository.setRecipeLocked(entry("e1"), locked = false)
        coVerify { dao.setRecipeLocked("e1", 1, any()) }
        coVerify { dao.setRecipeLocked("e1", 0, any()) }
    }

    @Test
    fun `moving puts the entry locked behind the target day's recipes and undo brings it back`() = runTest {
        coEvery { dao.findDayByDate("2026-12-15") } returns WeekplanDayEntity(id = "t", planDate = "2026-12-15")
        coEvery { dao.maxRecipePosition("t") } returns 1
        val moved = slot<WeekplanRecipeEntity>()
        coEvery { dao.upsertWeekplanRecipe(capture(moved)) } returns Unit
        val original = entry("e")

        val undo = repository.moveRecipe(original, "2026-12-15")

        assertEquals(
            original.copy(weekplanDayId = "t", position = 2, isLocked = 1, updatedAt = moved.captured.updatedAt, dirty = 1),
            moved.captured,
        )
        assertTrue(moved.captured.updatedAt > original.updatedAt)
        coVerify(exactly = 0) { dao.setSkipped(any(), any(), any()) }
        assertEquals(WeekplanUndo(restore = listOf(original)), undo)
    }

    @Test
    fun `moving onto a no-cooking day lifts the mark and undo sets it again`() = runTest {
        coEvery { dao.findDayByDate("2026-12-15") } returns WeekplanDayEntity(id = "t", planDate = "2026-12-15", isSkipped = 1)
        val original = entry("e")

        val undo = repository.moveRecipe(original, "2026-12-15")

        coVerify { dao.setSkipped("t", 0, any()) }
        assertEquals(listOf("t"), undo.reskipDayIds)

        val restored = slot<List<WeekplanRecipeEntity>>()
        coEvery { dao.upsertWeekplanRecipes(capture(restored)) } returns Unit
        repository.undo(undo)

        assertEquals("d1", restored.captured.single().weekplanDayId)
        assertTrue(restored.captured.single().updatedAt > original.updatedAt)
        coVerify { dao.setSkipped("t", 1, any()) }
    }

    @Test
    fun `moving to a day nobody opened yet creates that day`() = runTest {
        coEvery { dao.findDayByDate("2026-12-15") } returns null
        val created = slot<WeekplanDayEntity>()
        coEvery { dao.upsertDay(capture(created)) } returns Unit
        val moved = slot<WeekplanRecipeEntity>()
        coEvery { dao.upsertWeekplanRecipe(capture(moved)) } returns Unit

        repository.moveRecipe(entry("e"), "2026-12-15")

        assertEquals("2026-12-15", created.captured.planDate)
        assertEquals(created.captured.id, moved.captured.weekplanDayId)
    }

    @Test
    fun `detaching a day only clears its week link`() = runTest {
        repository.setAppendedToWeek("t", "")

        coVerify { dao.setAppendedToWeek("t", "", any()) }
        coVerify(exactly = 0) { dao.softDeleteDay(any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteWeekplanRecipe(any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteExtra(any(), any()) }
    }
}
