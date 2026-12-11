package com.helga.android.data.model

/**
 * Die vier Kategorien der Rezeptsuche (rezepte A15), gespeichert im Feld `proteinType` — mit
 * denselben Werten wie `CLASSIFY_VALUES` auf dem Server. Reihenfolge = Reihenfolge der Chips.
 */
enum class RecipeCategory(val storedValue: String) {
    MEAT("fleisch"),
    FISH("fisch"),
    VEGETARIAN("vegetarisch"),
    VEGAN("vegan"),
}

private val MEAT_TYPES = setOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein")
private val FISH_TYPES = setOf("fisch", "fish", "meeresfrüchte", "seafood")
private val VEGETARIAN_TYPES = setOf("vegetarisch", "vegetarian")

/** Deutsche und englische Synonyme, unabhängig von Groß-/Kleinschreibung; sonst `null` (ohne Kategorie). */
fun recipeCategoryOf(proteinType: String): RecipeCategory? = when (proteinType.trim().lowercase()) {
    in MEAT_TYPES -> RecipeCategory.MEAT
    in FISH_TYPES -> RecipeCategory.FISH
    in VEGETARIAN_TYPES -> RecipeCategory.VEGETARIAN
    "vegan" -> RecipeCategory.VEGAN
    else -> null
}

/** Neuer Wert für `proteinType` nach einem Tipp: erneutes Tippen auf die gewählte Kategorie löscht sie. */
fun nextProteinType(current: String, tapped: RecipeCategory): String =
    if (recipeCategoryOf(current) == tapped) "" else tapped.storedValue
