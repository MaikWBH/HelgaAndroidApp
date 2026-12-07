package com.helga.android

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.NewWeekplanEntry
import com.helga.android.ui.weekplan.PlanMode
import com.helga.android.ui.weekplan.PlanPreview
import com.helga.android.ui.weekplan.PlanRules
import com.helga.android.ui.weekplan.PlanScoring
import com.helga.android.ui.weekplan.ProteinCategory
import com.helga.android.ui.weekplan.SwapHistory
import com.helga.android.ui.weekplan.allowedCategories
import com.helga.android.ui.weekplan.category
import com.helga.android.ui.weekplan.pickAlternative
import com.helga.android.ui.weekplan.planPreview
import com.helga.android.ui.weekplan.planTargets
import com.helga.android.ui.weekplan.planWeek
import com.helga.android.ui.weekplan.previousWeekChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Reine Planungslogik des Wochenplans (wochenplan A17). */
class WeekplanPlannerTest {

    private fun day(id: String, date: String = "", skipped: Int = 0, quick: Int = 0) =
        WeekplanDayEntity(id = id, planDate = date, isSkipped = skipped, isQuickDay = quick)

    private fun entry(id: String, dayId: String, recipeId: String = "r-$id", locked: Int = 0, mealSlot: String = "") =
        WeekplanRecipeEntity(id = id, weekplanDayId = dayId, recipeId = recipeId, isLocked = locked, mealSlot = mealSlot)

    private fun recipe(id: String, protein: String = "", effort: String = "", favorite: Int = 0, rating: Int = 0) =
        RecipeEntity(id = id, proteinType = protein, effort = effort, isFavorite = favorite, rating = rating)

    private fun pool(prefix: String, protein: String, count: Int) = (1..count).map { recipe("$prefix$it", protein) }

    private val week = (1..7).map { day("d$it") }
    private val openRules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 0)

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

    // ── allowedCategories ────────────────────────────────────────────────────────

    @Test
    fun `both upper limits reached leaves only veggie and other`() {
        val counts = mapOf(ProteinCategory.MEAT to 2, ProteinCategory.FISH to 1)
        val allowed = allowedCategories(counts, PlanRules(maxMeat = 2, maxFish = 1, minVeg = 0), 3, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.VEG, ProteinCategory.OTHER), allowed)
    }

    @Test
    fun `missing minimums are forced once the remaining slots are just enough`() {
        val rules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 2)
        val all = ProteinCategory.entries.toSet()
        assertEquals(4, allowedCategories(emptyMap(), rules, 4, all).size)
        assertEquals(setOf(ProteinCategory.VEG, ProteinCategory.FISH), allowedCategories(emptyMap(), rules, 3, all))
    }

    @Test
    fun `fish is not forced when the pool has none or the fish limit is zero`() {
        val rules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 2)
        val noFish = setOf(ProteinCategory.MEAT, ProteinCategory.VEG)
        assertEquals(setOf(ProteinCategory.VEG), allowedCategories(emptyMap(), rules, 2, noFish))
        val noFishAllowed = allowedCategories(emptyMap(), PlanRules(maxMeat = 7, maxFish = 0, minVeg = 0), 1, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.MEAT, ProteinCategory.VEG, ProteinCategory.OTHER), noFishAllowed)
    }

    @Test
    fun `swap mode never forces minimums`() {
        val rules = PlanRules(maxMeat = 1, maxFish = 7, minVeg = 5)
        val allowed = allowedCategories(mapOf(ProteinCategory.MEAT to 1), rules, null, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.FISH, ProteinCategory.VEG, ProteinCategory.OTHER), allowed)
    }

    // ── planWeek ─────────────────────────────────────────────────────────────────

    @Test
    fun `a full week respects both limits and contains at least one fish dish`() {
        val pool = pool("m", "Fleisch", 6) + pool("f", "Fisch", 6) + pool("v", "Vegetarisch", 6) + pool("o", "", 6)
        val byId = pool.associateBy { it.id }
        val rules = PlanRules(maxMeat = 2, maxFish = 1, minVeg = 2)
        repeat(50) { seed ->
            val plan = planWeek(week, pool, emptyList(), rules, PlanScoring(), Random(seed))
            val categories = plan.map { byId.getValue(it.recipeId).category }
            assertEquals(7, plan.size)
            assertTrue("seed $seed: $categories", categories.count { it == ProteinCategory.MEAT } <= 2)
            assertEquals("seed $seed: $categories", 1, categories.count { it == ProteinCategory.FISH })
            assertTrue("seed $seed: $categories", categories.count { it == ProteinCategory.VEG } >= 2)
            assertEquals(7, plan.map { it.recipeId }.toSet().size)
        }
    }

    @Test
    fun `minimum veggie dishes win over better-rated meat dishes`() {
        val favorites = (1..6).map { recipe("m$it", "Fleisch", favorite = 1) }
        val pool = favorites + pool("v", "Vegetarisch", 3)
        val byId = pool.associateBy { it.id }
        repeat(20) { seed ->
            val plan = planWeek(week, pool, emptyList(), PlanRules(maxMeat = 7, maxFish = 7, minVeg = 3), PlanScoring(), Random(seed))
            assertEquals(3, plan.count { byId.getValue(it.recipeId).category == ProteinCategory.VEG })
        }
    }

    @Test
    fun `kept recipes count towards the limits and are not picked again`() {
        val kept = listOf(recipe("f1", "Fisch"))
        val pool = kept + pool("f", "Fisch", 4).drop(1) + pool("v", "Vegetarisch", 4)
        val byId = pool.associateBy { it.id }
        repeat(20) { seed ->
            val plan = planWeek(week.take(3), pool, kept, PlanRules(maxMeat = 7, maxFish = 1, minVeg = 0), PlanScoring(), Random(seed))
            assertTrue(plan.none { byId.getValue(it.recipeId).category == ProteinCategory.FISH })
        }
    }

    @Test
    fun `quick days prefer quick recipes over better-rated elaborate ones`() {
        val pool = listOf(recipe("fancy", effort = "aufwendig", favorite = 1), recipe("fast", effort = "Schnell"))
        repeat(10) { seed ->
            val plan = planWeek(listOf(day("d1", quick = 1)), pool, emptyList(), openRules, PlanScoring(), Random(seed))
            assertEquals(listOf(NewWeekplanEntry(dayId = "d1", recipeId = "fast")), plan)
        }
    }

    @Test
    fun `small pools repeat recipes and an empty pool plans nothing`() {
        val single = listOf(recipe("only"))
        assertEquals(List(3) { "only" }, planWeek(week.take(3), single, emptyList(), openRules, PlanScoring()).map { it.recipeId })
        assertTrue(planWeek(week, emptyList(), emptyList(), openRules, PlanScoring()).isEmpty())
    }

    @Test
    fun `stars and organic scoring rank recipes before the random pick`() {
        val pool = pool("o", "", 5).map { if (it.id == "o4") it.copy(rating = 5) else it }
        val scoring = PlanScoring(organicIds = setOf("o5"))
        repeat(10) { seed ->
            val plan = planWeek(week.take(1), pool, emptyList(), openRules, scoring, Random(seed))
            assertTrue(plan.single().recipeId in setOf("o4", "o5"))
        }
    }

    @Test
    fun `more stars rank first`() {
        val pool = listOf(recipe("five", rating = 5), recipe("four", rating = 4), recipe("u"),
            recipe("two", rating = 2), recipe("one", rating = 1))
        repeat(20) { seed ->
            val plan = planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed))
            assertTrue(plan.single().recipeId in setOf("five", "four"))
        }
    }

    @Test
    fun `unrated recipes count as three stars`() {
        val pool = listOf(recipe("two", rating = 2), recipe("u"), recipe("one", rating = 1))
        repeat(20) { seed ->
            val plan = planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed))
            assertEquals("u", plan.single().recipeId)
        }
    }

    @Test
    fun `equally rated recipes are not picked in alphabetical order`() {
        val pool = (0..9).map { recipe("a$it") }
        val chosen = (0 until 100).map { seed ->
            planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed)).single().recipeId
        }.toSet()
        assertTrue("only $chosen", chosen.size > 4)
    }

    // ── pickAlternative ──────────────────────────────────────────────────────────

    @Test
    fun `alternative prefers the same category as the current recipe`() {
        val current = recipe("m1", "Fleisch")
        val pool = listOf(current, recipe("m2", "Fleisch"), recipe("v1", "Vegetarisch"), recipe("f1", "Fisch"))
        repeat(10) { seed ->
            val alternative = pickAlternative(day("d1"), current, pool, emptyList(), setOf("m1"), openRules, PlanScoring(), Random(seed))
            assertEquals("m2", alternative?.id)
        }
    }

    @Test
    fun `alternative leaves the category when the rest of the week hits its limit`() {
        val current = recipe("m1", "Fleisch")
        val pool = listOf(current, recipe("m2", "Fleisch"), recipe("v1", "Vegetarisch"))
        val alternative = pickAlternative(
            day("d1"), current, pool, weekOthers = listOf(recipe("m9", "Fleisch")), excludeIds = setOf("m1"),
            rules = PlanRules(maxMeat = 1, maxFish = 7, minVeg = 0), scoring = PlanScoring(),
        )
        assertEquals("v1", alternative?.id)
    }

    @Test
    fun `alternative skips excluded recipes and the rest of the week`() {
        val pool = listOf(recipe("a"), recipe("b"), recipe("c"))
        val alternative = pickAlternative(day("d1"), recipe("a"), pool, listOf(recipe("b")), setOf("a"), openRules, PlanScoring())
        assertEquals("c", alternative?.id)
        assertNull(pickAlternative(day("d1"), recipe("a"), pool, listOf(recipe("b")), setOf("a", "c"), openRules, PlanScoring()))
    }

    @Test
    fun `alternative for a deleted recipe still finds something`() {
        val alternative = pickAlternative(day("d1"), null, listOf(recipe("x")), emptyList(), setOf("ghost"), openRules, PlanScoring())
        assertEquals("x", alternative?.id)
    }

    @Test
    fun `swap history remembers every recipe shown for an entry`() {
        val history = SwapHistory()
        assertEquals(setOf("bratkartoffeln"), history.excluded("e1", "bratkartoffeln"))
        assertEquals(setOf("bratkartoffeln", "salat"), history.excluded("e1", "salat"))
        assertEquals(setOf("suppe"), history.excluded("e2", "suppe"))
    }

    @Test
    fun `swap history restart keeps only the current recipe`() {
        val history = SwapHistory()
        history.excluded("e1", "a")
        history.excluded("e1", "b")
        history.restart("e1", "b")
        assertEquals(setOf("b"), history.excluded("e1", "b"))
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
