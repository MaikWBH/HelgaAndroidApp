package com.helga.android.ui.recipes

import com.helga.android.data.local.dao.TagRow
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.RecipeCategory
import com.helga.android.data.model.recipeCategoryOf

enum class SortOrder { NAME, RATING, UPDATED }

/** Alles, was die Rezeptsuche gerade einschränkt (rezepte A15). */
data class RecipeFilterSelection(
    val query: String = "",
    val categories: Set<RecipeCategory> = emptySet(),
    val tagKeys: Set<String> = emptySet(),
    val favoritesOnly: Boolean = false,
    val sort: SortOrder = SortOrder.NAME,
) {
    /** Filter aus dem Filter-Blatt: gewählte Tags und Favoriten. Die Sortierung zählt nicht. */
    val sheetFilterCount: Int get() = tagKeys.size + if (favoritesOnly) 1 else 0
}

/** Ein Tag mit Schlüssel (ohne Rücksicht auf Schreibweise), Anzeigetext und Anzahl Rezepte. */
data class TagCount(val key: String, val label: String, val count: Int)

/** Tags im Rezept: höchstens [visible], der Rest [hidden] hinter „+n“. */
data class DetailTags(val visible: List<String>, val hidden: List<String>)

/** Tags, die nur eine Kategorie doppeln — im Filter-Blatt ausgeblendet (angeheftet erscheinen sie trotzdem). */
val CATEGORY_TAG_KEYS: Set<String> =
    setOf("fleisch", "fisch", "vegetarisch", "vegan", "veggie", "vegetarian", "meat", "fish")

private val WHITESPACE = Regex("\\s+")

private fun cleanTag(name: String) = name.trim().replace(WHITESPACE, " ")

/** Getrimmt, Leerräume zu einem Leerzeichen, klein: „Pasta“, „pasta “ und „PASTA“ sind ein Tag. */
fun tagKey(name: String): String = cleanTag(name).lowercase()

/**
 * Je Schlüssel ein Eintrag; `count` = verschiedene Rezepte, `label` = häufigste Schreibweise (bei
 * Gleichstand die alphabetisch erste). Sortiert nach `count` absteigend, dann `label`.
 */
fun tagOverview(rows: List<TagRow>): List<TagCount> =
    rows.filter { tagKey(it.name).isNotEmpty() }
        .groupBy { tagKey(it.name) }
        .map { (key, group) ->
            val label = group.groupingBy { cleanTag(it.name) }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .first().key
            TagCount(key, label, group.map { it.recipeId }.distinct().size)
        }
        .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.label })

fun tagKeysByRecipe(rows: List<TagRow>): Map<String, Set<String>> =
    rows.groupBy({ it.recipeId }, { tagKey(it.name) }).mapValues { (_, keys) -> keys.filter { it.isNotEmpty() }.toSet() }

/**
 * Tags für das Filter-Blatt: erst die angehefteten (nur vorhandene), dann die häufigsten ohne
 * Kategorie-Doppler bis zusammen [limit]; gewählte Tags, die sonst fehlen würden, kommen dazu.
 */
fun quickTags(overview: List<TagCount>, pinned: Set<String>, selected: Set<String>, limit: Int = 15): List<TagCount> {
    val pinnedTags = overview.filter { it.key in pinned }
    val frequent = overview.filter { it.key !in pinned && it.key !in CATEGORY_TAG_KEYS }
        .take((limit - pinnedTags.size).coerceAtLeast(0))
    val shown = pinnedTags + frequent
    val shownKeys = shown.map { it.key }.toSet()
    return shown + overview.filter { it.key in selected && it.key !in shownKeys }
}

/** Höchstens [limit] Tags im Rezept: angeheftete zuerst, dann nach Platz in der Übersicht, Unbekannte zuletzt. */
fun detailTags(names: List<String>, overview: List<TagCount>, pinned: Set<String>, limit: Int = 5): DetailTags {
    val position = overview.withIndex().associate { it.value.key to it.index }
    val labels = overview.associate { it.key to it.label }
    val ordered = names.filter { tagKey(it).isNotEmpty() }
        .distinctBy { tagKey(it) }
        .map { tagKey(it) to (labels[tagKey(it)] ?: cleanTag(it)) }
        .sortedWith(
            compareBy<Pair<String, String>> { it.first !in pinned }
                .thenBy { position[it.first] ?: Int.MAX_VALUE }
                .thenBy { it.second },
        )
        .map { it.second }
    return DetailTags(ordered.take(limit), ordered.drop(limit))
}

/**
 * Wendet die Auswahl an. Vegetarisch zeigt auch vegane Rezepte; Kategorien und Tags sind je ODER,
 * die Gruppen (Kategorie, Tags, Favoriten, Suche) gelten zusammen. `NAME` behält die Reihenfolge der
 * Eingabe (Room sortiert nach Name), `RATING`/`UPDATED` sortieren absteigend und stabil.
 */
fun filterRecipes(
    recipes: List<RecipeEntity>,
    tagKeys: Map<String, Set<String>>,
    selection: RecipeFilterSelection,
    searchMatchIds: Set<String>,
): List<RecipeEntity> {
    val query = selection.query.trim()
    val filtered = recipes.filter { recipe ->
        val category = recipeCategoryOf(recipe.proteinType)
        val categoryOk = selection.categories.isEmpty() || category in selection.categories ||
            (category == RecipeCategory.VEGAN && RecipeCategory.VEGETARIAN in selection.categories)
        val tagsOk = selection.tagKeys.isEmpty() ||
            tagKeys[recipe.id].orEmpty().any { it in selection.tagKeys }
        val favoriteOk = !selection.favoritesOnly || recipe.isFavorite == 1
        val queryOk = query.isEmpty() ||
            recipe.name.contains(query, ignoreCase = true) ||
            recipe.description.contains(query, ignoreCase = true) ||
            recipe.id in searchMatchIds
        categoryOk && tagsOk && favoriteOk && queryOk
    }
    return when (selection.sort) {
        SortOrder.NAME -> filtered
        SortOrder.RATING -> filtered.sortedByDescending { it.rating }
        SortOrder.UPDATED -> filtered.sortedByDescending { it.updatedAt }
    }
}
