package com.helga.android

import com.helga.android.data.local.dao.TagRow
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.RecipeCategory
import com.helga.android.data.model.RecipeCategory.FISH
import com.helga.android.data.model.RecipeCategory.MEAT
import com.helga.android.data.model.RecipeCategory.VEGAN
import com.helga.android.data.model.RecipeCategory.VEGETARIAN
import com.helga.android.data.model.nextProteinType
import com.helga.android.data.model.recipeCategoryOf
import com.helga.android.ui.recipes.DetailTags
import com.helga.android.ui.recipes.RecipeFilterSelection
import com.helga.android.ui.recipes.SortOrder
import com.helga.android.ui.recipes.TagCount
import com.helga.android.ui.recipes.detailTags
import com.helga.android.ui.recipes.filterRecipes
import com.helga.android.ui.recipes.quickTags
import com.helga.android.ui.recipes.tagKeysByRecipe
import com.helga.android.ui.recipes.tagOverview
import com.helga.android.ui.weekplan.ProteinCategory
import com.helga.android.ui.weekplan.proteinCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kategorien, Tag-Zusammenfassung und Filterlogik der Rezeptsuche (rezepte A15–A17). */
class RecipeFilterTest {

    private fun recipe(id: String, protein: String = "", fav: Int = 0, rating: Int = 0, updatedAt: Long = 0L) =
        RecipeEntity(id = id, name = id, proteinType = protein, isFavorite = fav, rating = rating, updatedAt = updatedAt)

    private fun rows(vararg pairs: Pair<String, String>) = pairs.map { TagRow(it.first, it.second) }

    @Test fun `protein types map to the four categories`() {
        mapOf("Fleisch" to MEAT, " geflügel " to MEAT, "fish" to FISH, "Meeresfrüchte" to FISH,
            "vegetarisch" to VEGETARIAN, "vegetarian" to VEGETARIAN, "Vegan" to VEGAN,
        ).forEach { (value, category) -> assertEquals(value, category, recipeCategoryOf(value)) }
        listOf("", "süß", "other").forEach { assertNull(it, recipeCategoryOf(it)) }
        assertEquals(listOf("fleisch", "fisch", "vegetarisch", "vegan"), RecipeCategory.entries.map { it.storedValue })
    }

    @Test fun `planner keeps its three groups`() {
        assertEquals(ProteinCategory.VEG, proteinCategory("vegan"))
        assertEquals(ProteinCategory.VEG, proteinCategory("Vegetarisch"))
        assertEquals(ProteinCategory.MEAT, proteinCategory("Rind"))
        assertEquals(ProteinCategory.OTHER, proteinCategory("süß"))
    }

    @Test fun `vegetarian includes vegan`() {
        val all = listOf(recipe("veg", "vegetarisch"), recipe("vegan", "vegan"), recipe("fish", "fisch"))
        val shown = filterRecipes(all, emptyMap(), RecipeFilterSelection(categories = setOf(VEGETARIAN)), emptySet())
        assertEquals(listOf("veg", "vegan"), shown.map { it.id })
    }

    @Test fun `categories add up, the other groups narrow down`() {
        val all = listOf(recipe("meat", "fleisch", fav = 1), recipe("fish", "fisch"), recipe("pasta", "vegetarisch", fav = 1))
        val tags = mapOf("meat" to setOf("grill"), "fish" to setOf("grill"))
        val both = RecipeFilterSelection(categories = setOf(MEAT, FISH))
        assertEquals(listOf("meat", "fish"), filterRecipes(all, tags, both, emptySet()).map { it.id })
        assertEquals(listOf("meat"), filterRecipes(all, tags, both.copy(favoritesOnly = true), emptySet()).map { it.id })
        assertEquals(listOf("fish"), filterRecipes(all, tags, both.copy(tagKeys = setOf("grill"), query = "fi"), emptySet()).map { it.id })
    }

    @Test fun `search also takes the tag and ingredient matches from Room`() {
        val shown = filterRecipes(listOf(recipe("Suppe"), recipe("Kuchen")), emptyMap(), RecipeFilterSelection(query = "linsen"), setOf("Suppe"))
        assertEquals(listOf("Suppe"), shown.map { it.id })
    }

    @Test fun `sorting by rating and by last change`() {
        val all = listOf(recipe("a", rating = 3, updatedAt = 1), recipe("b", rating = 5, updatedAt = 3), recipe("c", rating = 3, updatedAt = 2))
        fun sorted(sort: SortOrder) = filterRecipes(all, emptyMap(), RecipeFilterSelection(sort = sort), emptySet()).map { it.id }
        assertEquals(listOf("a", "b", "c"), sorted(SortOrder.NAME))
        assertEquals(listOf("b", "a", "c"), sorted(SortOrder.RATING))
        assertEquals(listOf("b", "c", "a"), sorted(SortOrder.UPDATED))
    }

    @Test fun `tags differing in case or spaces are one tag`() {
        val rows = rows("r1" to "Pasta", "r2" to "pasta ", "r3" to "PASTA", "r3" to "Pasta", "r4" to "Schnelle  Küche", "r5" to "schnelle Küche")
        assertEquals(listOf(TagCount("pasta", "Pasta", 3), TagCount("schnelle küche", "Schnelle Küche", 2)), tagOverview(rows))
        val shown = filterRecipes((1..5).map { recipe("r$it") }, tagKeysByRecipe(rows), RecipeFilterSelection(tagKeys = setOf("pasta")), emptySet())
        assertEquals(listOf("r1", "r2", "r3"), shown.map { it.id })
    }

    @Test fun `overview counts recipes and sorts by count, then label`() {
        val overview = tagOverview(rows("r1" to "Suppe", "r2" to "Auflauf", "r3" to "Auflauf", "r1" to "Zucchini", "r4" to "suppe"))
        assertEquals(listOf("Auflauf" to 2, "Suppe" to 2, "Zucchini" to 1), overview.map { it.label to it.count })
    }

    private val overview = listOf(TagCount("vegan", "Vegan", 50)) +
        (1..20).map { TagCount("t$it", "T$it", 40 - it) } + TagCount("zucchini", "Zucchini", 1)

    @Test fun `quick tags - pinned first, then the most frequent, no category duplicates, at most 15`() {
        val shown = quickTags(overview, pinned = setOf("zucchini"), selected = emptySet())
        assertEquals(listOf("zucchini") + (1..14).map { "t$it" }, shown.map { it.key })
    }

    @Test fun `a selected tag stays visible outside the top list`() {
        assertEquals((1..15).map { "t$it" } + "t20", quickTags(overview, pinned = emptySet(), selected = setOf("t20")).map { it.key })
    }

    @Test fun `pinned tags without recipes are not shown`() {
        assertFalse("weg" in quickTags(overview, pinned = setOf("weg"), selected = emptySet()).map { it.key })
    }

    @Test fun `detail shows at most five tags, pinned first, then the most frequent`() {
        val counts = tagOverview(rows("x" to "Pasta", "y" to "Pasta", "z" to "Pasta", "x" to "Schnell", "y" to "Schnell", "x" to "Italienisch"))
        val names = listOf("Omas Liebling", "Italienisch", "pasta", "Pasta", "Schnell", "Sommer", "Abendessen")
        val tags = detailTags(names, counts, pinned = setOf("sommer"))
        assertEquals(listOf("Sommer", "Pasta", "Schnell", "Italienisch", "Abendessen"), tags.visible)
        assertEquals(listOf("Omas Liebling"), tags.hidden)
    }

    @Test fun `tags of deleted recipes are not counted`() {
        val sql = querySource("data/local/dao/RecipeDao.kt", "observeTagRows")
        listOf("INNER JOIN recipes", "t.deleted = 0", "r.deleted = 0").forEach { assertTrue(it, it in sql) }
    }

    @Test fun `tapping the chosen category again clears it`() =
        assertEquals("", nextProteinType("fisch", RecipeCategory.FISH))

    @Test fun `tapping a category replaces an old value`() {
        assertEquals("vegan", nextProteinType("süß", RecipeCategory.VEGAN))
        assertEquals("", nextProteinType("meat", RecipeCategory.MEAT))
    }
}
