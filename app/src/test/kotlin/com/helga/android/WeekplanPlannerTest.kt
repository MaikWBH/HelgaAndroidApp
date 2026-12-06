package com.helga.android

import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.NewWeekplanEntry
import com.helga.android.ui.weekplan.PlanMode
import com.helga.android.ui.weekplan.PlanPreview
import com.helga.android.ui.weekplan.planPreview
import com.helga.android.ui.weekplan.planTargets
import com.helga.android.ui.weekplan.previousWeekChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reine Planungslogik des Wochenplans (wochenplan A17). */
class WeekplanPlannerTest {

    private fun day(id: String, date: String = "", skipped: Int = 0, quick: Int = 0) =
        WeekplanDayEntity(id = id, planDate = date, isSkipped = skipped, isQuickDay = quick)

    private fun entry(id: String, dayId: String, recipeId: String = "r-$id", locked: Int = 0, mealSlot: String = "") =
        WeekplanRecipeEntity(id = id, weekplanDayId = dayId, recipeId = recipeId, isLocked = locked, mealSlot = mealSlot)

    // ── planTargets / planPreview ────────────────────────────────────────────────

    @Test
    fun `fill mode keeps everything and fills only empty days`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("e1", "mon")),
            "thu" to listOf(entry("e2", "thu", locked = 1)),
        )
        val targets = planTargets(days, byDay, PlanMode.FILL_EMPTY)
        assertEquals(listOf("tue"), targets.daysToFill.map { it.id })
        assertEquals(listOf("e1", "e2"), targets.kept.map { it.id })
        assertTrue(targets.removals.isEmpty())
    }

    @Test
    fun `replan mode keeps only locked entries and refills days without one`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("loose1", "mon")),
            "wed" to listOf(entry("skippedEntry", "wed")),
            "thu" to listOf(entry("fixed", "thu", locked = 1), entry("loose2", "thu")),
        )
        val targets = planTargets(days, byDay, PlanMode.REPLAN)
        assertEquals(listOf("loose1", "loose2"), targets.removals.map { it.id })
        assertEquals(listOf("mon", "tue"), targets.daysToFill.map { it.id })
        assertEquals(listOf("fixed"), targets.kept.map { it.id })
    }

    @Test
    fun `preview counts free days, replanned days and locked recipes`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("loose", "mon")),
            "thu" to listOf(entry("fixed", "thu", locked = 1)),
        )
        assertEquals(PlanPreview(freeDays = 1, replanDays = 2, lockedRecipes = 1), planPreview(days, byDay))
    }

    // ── previousWeekChange ───────────────────────────────────────────────────────

    @Test
    fun `previous week replaces loose days but keeps locked, skipped and source-less days`() {
        val window = listOf(
            day("mon", "2026-12-07"),
            day("tue", "2026-12-08"),
            day("wed", "2026-12-09", skipped = 1),
            day("thu", "2026-12-10"),
        )
        val byDay = mapOf(
            "mon" to listOf(entry("old", "mon")),
            "tue" to listOf(entry("fixed", "tue", locked = 1)),
            "thu" to listOf(entry("stay", "thu")),
        )
        val previousDays = listOf(day("pMon", "2026-11-30"), day("pTue", "2026-12-01"), day("pWed", "2026-12-02"))
        val previousByDay = mapOf(
            "pMon" to listOf(entry("p1", "pMon", "soup", mealSlot = "lunch"), entry("p2", "pMon", "cake")),
            "pTue" to listOf(entry("p3", "pTue", "fish")),
            "pWed" to listOf(entry("p4", "pWed", "pasta")),
        )
        val change = previousWeekChange(window, byDay, previousDays, previousByDay)
        assertEquals(listOf("old"), change.removals.map { it.id })
        assertEquals(
            listOf(NewWeekplanEntry("mon", "soup", "lunch"), NewWeekplanEntry("mon", "cake", "")),
            change.additions,
        )
    }
}
