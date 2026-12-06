package com.helga.android.ui.weekplan

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.WeekplanConstraintsEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.NUTRITION_BASELINE_PORTIONS
import com.helga.android.data.model.NewWeekplanEntry
import com.helga.android.data.model.PlanChange
import com.squareup.moshi.Moshi
import java.time.LocalDate

/*
 * Reine Planungslogik des Wochenplans (wochenplan A17) — ohne Room, ohne ViewModel, mit
 * injizierbarem Zufall testbar. Ersetzt die drei fast gleichen Auswahl-Algorithmen aus
 * generateWeekplan(), regenerateProposalDay() und regenerateDay().
 */

/** Grobe Einordnung eines Rezepts für die Wochenbalance. */
enum class ProteinCategory { MEAT, FISH, VEG, OTHER }

private val MEAT_TYPES = setOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein")
private val FISH_TYPES = setOf("fisch", "fish", "meeresfrüchte", "seafood")
private val VEG_TYPES = setOf("vegetarisch", "vegetarian", "vegan")

/** Englische und deutsche Synonyme, unabhängig von Groß-/Kleinschreibung. */
fun proteinCategory(proteinType: String): ProteinCategory = when (proteinType.trim().lowercase()) {
    in MEAT_TYPES -> ProteinCategory.MEAT
    in FISH_TYPES -> ProteinCategory.FISH
    in VEG_TYPES -> ProteinCategory.VEG
    else -> ProteinCategory.OTHER
}

val RecipeEntity.category: ProteinCategory get() = proteinCategory(proteinType)

data class WeekBalance(val meat: Int = 0, val fish: Int = 0, val veg: Int = 0, val other: Int = 0)

/** Zählt Protein-Typen über alle Rezepte einer Woche; unbekannte `recipeId` zählt als „other". */
fun computeWeekBalance(
    recipesByDay: Map<String, List<WeekplanRecipeEntity>>,
    recipesById: Map<String, RecipeEntity>,
): WeekBalance {
    val categories = recipesByDay.values.flatten()
        .map { recipesById[it.recipeId]?.category ?: ProteinCategory.OTHER }
    return WeekBalance(
        meat = categories.count { it == ProteinCategory.MEAT },
        fish = categories.count { it == ProteinCategory.FISH },
        veg = categories.count { it == ProteinCategory.VEG },
        other = categories.count { it == ProteinCategory.OTHER },
    )
}

fun parseAllergenJson(json: String): List<String> = json
    .trim()
    .removePrefix("[")
    .removeSuffix("]")
    .split(",")
    .map { it.trim().trim('"') }
    .filter { it.isNotBlank() }

/** Gegenstück zu [parseAllergenJson] für `WeekplanConstraintsEntity.excludeAllergens`. */
fun allergenJson(allergens: List<String>): String =
    Moshi.Builder().build().adapter(List::class.java).toJson(allergens)

/**
 * Die Klassifikation kennt nur `sommer`/`winter`/`ganzjährig` (server/app/ai.py). In den
 * Übergangsmonaten passen beide, deshalb `null` = kein Saisonfilter.
 */
internal fun currentSeason(today: LocalDate): String? = when (today.monthValue) {
    6, 7, 8 -> "sommer"
    12, 1, 2 -> "winter"
    else -> null
}

/**
 * Gemeinsame Kandidaten-Filter: mealSlot (nur lunch/dinner), Allergene, Kcal-Budget pro Portion
 * (`nutritionKcal` gilt für [NUTRITION_BASELINE_PORTIONS] Portionen), Saison. Jede Stufe fällt
 * auf die vorherige zurück, wenn sie den Pool leer räumen würde.
 */
fun filterCandidateRecipes(
    candidates: List<RecipeEntity>,
    constraints: WeekplanConstraintsEntity,
    ingredientsByRecipe: Map<String, List<String>>,
    warnings: MutableList<String>? = null,
    today: LocalDate = LocalDate.now(),
): List<RecipeEntity> {
    val mealFiltered = candidates.filter { it.mealSlot in listOf("lunch", "dinner") }
    if (mealFiltered.isEmpty()) {
        warnings?.add("⚠️ Zu wenige klassifizierte Hauptgericht-Rezepte. Alle Rezepte werden verwendet.")
    }
    val mealFilteredSafe = mealFiltered.ifEmpty { candidates }

    val excludeAllergens = parseAllergenJson(constraints.excludeAllergens)
    val allergenFiltered = if (excludeAllergens.isEmpty()) {
        mealFilteredSafe
    } else {
        mealFilteredSafe.filter { recipe ->
            val foods = ingredientsByRecipe[recipe.id] ?: emptyList()
            foods.none { food -> excludeAllergens.any { allergen -> food.contains(allergen, ignoreCase = true) } }
        }
    }
    if (allergenFiltered.isEmpty() && excludeAllergens.isNotEmpty()) {
        warnings?.add("⚠️ Keine Rezepte ohne ausgeschlossene Allergene gefunden. Allergen-Filter wird ignoriert.")
    }
    val allergenFilteredSafe = allergenFiltered.ifEmpty { mealFilteredSafe }

    val kcalFiltered = allergenFilteredSafe.filter { recipe ->
        recipe.nutritionKcal <= 0.0 ||
            recipe.nutritionKcal / NUTRITION_BASELINE_PORTIONS <= constraints.maxKcalPerPortion
    }
    val kcalFilteredSafe = kcalFiltered.ifEmpty { allergenFilteredSafe }

    val season = currentSeason(today) ?: return kcalFilteredSafe
    val seasonFiltered = kcalFilteredSafe.filter { recipe ->
        recipe.seasonFit.isBlank() || recipe.seasonFit.lowercase().let { it == "ganzjährig" || it == season }
    }
    return seasonFiltered.ifEmpty { kcalFilteredSafe }
}

enum class PlanMode { FILL_EMPTY, REPLAN }

/**
 * Was ein Plan-Lauf anfasst: [removals] (nur [PlanMode.REPLAN]: alle losen Einträge),
 * [daysToFill] (Tage ohne verbleibendes Rezept) und [kept] (bleibt stehen, zählt zur Balance).
 * „Kein Kochen"-Tage werden nie angefasst.
 */
data class PlanTargets(
    val removals: List<WeekplanRecipeEntity>,
    val daysToFill: List<WeekplanDayEntity>,
    val kept: List<WeekplanRecipeEntity>,
)

fun planTargets(
    days: List<WeekplanDayEntity>,
    recipesByDay: Map<String, List<WeekplanRecipeEntity>>,
    mode: PlanMode,
): PlanTargets {
    val removals = mutableListOf<WeekplanRecipeEntity>()
    val daysToFill = mutableListOf<WeekplanDayEntity>()
    val kept = mutableListOf<WeekplanRecipeEntity>()
    days.filter { it.isSkipped == 0 }.forEach { day ->
        val entries = recipesByDay[day.id].orEmpty()
        when (mode) {
            PlanMode.FILL_EMPTY -> {
                kept += entries
                if (entries.isEmpty()) daysToFill += day
            }
            PlanMode.REPLAN -> {
                val (locked, loose) = entries.partition { it.isLocked == 1 }
                kept += locked
                removals += loose
                if (locked.isEmpty()) daysToFill += day
            }
        }
    }
    return PlanTargets(removals, daysToFill, kept)
}

/** Zahlen für das Erstellen-Sheet. */
data class PlanPreview(val freeDays: Int = 0, val replanDays: Int = 0, val lockedRecipes: Int = 0)

fun planPreview(days: List<WeekplanDayEntity>, recipesByDay: Map<String, List<WeekplanRecipeEntity>>): PlanPreview {
    val replan = planTargets(days, recipesByDay, PlanMode.REPLAN)
    return PlanPreview(
        freeDays = planTargets(days, recipesByDay, PlanMode.FILL_EMPTY).daysToFill.size,
        replanDays = replan.daysToFill.size,
        lockedRecipes = replan.kept.size,
    )
}

/**
 * „Letzte Woche übernehmen": Die Rezepte vom selben Datum minus 7 Tage (alle Einträge, mit
 * Mahlzeiten-Tag, ohne Schloss) ersetzen die Einträge des Tages. Tage mit festem Rezept,
 * „Kein Kochen"-Tage und Tage ohne Vorwochen-Rezept bleiben unverändert.
 */
fun previousWeekChange(
    window: List<WeekplanDayEntity>,
    recipesByDay: Map<String, List<WeekplanRecipeEntity>>,
    previousDays: List<WeekplanDayEntity>,
    previousRecipesByDay: Map<String, List<WeekplanRecipeEntity>>,
): PlanChange {
    val previousByDate = previousDays.associateBy { it.planDate }
    val removals = mutableListOf<WeekplanRecipeEntity>()
    val additions = mutableListOf<NewWeekplanEntry>()
    window.filter { it.isSkipped == 0 }.forEach { day ->
        val entries = recipesByDay[day.id].orEmpty()
        if (entries.any { it.isLocked == 1 }) return@forEach
        val previousDate = runCatching { LocalDate.parse(day.planDate).minusDays(7).toString() }
            .getOrNull() ?: return@forEach
        val source = previousByDate[previousDate]?.let { previousRecipesByDay[it.id] }.orEmpty()
        if (source.isEmpty()) return@forEach
        removals += entries
        additions += source.map { NewWeekplanEntry(dayId = day.id, recipeId = it.recipeId, mealSlot = it.mealSlot) }
    }
    return PlanChange(removals = removals, additions = additions)
}
