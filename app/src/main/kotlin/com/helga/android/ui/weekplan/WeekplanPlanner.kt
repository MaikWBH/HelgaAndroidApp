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
import kotlin.random.Random

/*
 * Reine Planungslogik des Wochenplans (wochenplan A17) — ohne Room, ohne ViewModel, mit
 * injizierbarem Zufall testbar. Ersetzt die drei fast gleichen Auswahl-Algorithmen, die vorher
 * im ViewModel standen (Woche generieren, Vorschlagstag und einzelnen Tag neu würfeln).
 */

/** Grobe Einordnung eines Rezepts für die Wochenbalance. */
enum class ProteinCategory { MEAT, FISH, VEG, OTHER }

private val MEAT_TYPES = setOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein")
private val FISH_TYPES = setOf("fisch", "fish", "meeresfrüchte", "seafood")
private val VEG_TYPES = setOf("vegetarisch", "vegetarian", "vegan")
private val QUICK_EFFORTS = setOf("einfach", "easy", "schnell", "quick", "15min", "20min", "30min")
private val FANCY_EFFORTS = setOf("aufwendig", "elaborate", "gourmet", "fancy")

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

/** Wochen-Regeln aus den Reglern; [minFish] ist fest 1 (Vereinfachungs-Interview Frage 15). */
data class PlanRules(
    val maxMeat: Int,
    val maxFish: Int,
    val minVeg: Int,
    val minFish: Int = 1,
)

fun WeekplanConstraintsEntity.toPlanRules(): PlanRules =
    PlanRules(maxMeat = maxMeatPerWeek, maxFish = maxFishPerWeek, minVeg = minVegetarianPerWeek)

/** Vorlieben fürs Ranking: Feedback-Summe je Rezept, Favorit (+2), Bio-Tag (+1). */
data class PlanScoring(
    val feedbackScores: Map<String, Int> = emptyMap(),
    val organicIds: Set<String> = emptySet(),
)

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
 * Erlaubte Kategorien für den nächsten Platz: Obergrenzen für Fleisch und Fisch gelten immer
 * unabhängig voneinander. [remainingSlots] = noch zu belegende Plätze inklusive diesem; reichen
 * sie gerade noch für die fehlenden Veggie-/Fisch-Gerichte, sind nur diese erlaubt. `null` =
 * Mindestwerte nicht erzwingen (Tausch-Knopf). Fehlt eine Kategorie im Pool, wird sie nicht
 * erzwungen.
 */
internal fun allowedCategories(
    counts: Map<ProteinCategory, Int>,
    rules: PlanRules,
    remainingSlots: Int?,
    available: Set<ProteinCategory>,
): Set<ProteinCategory> {
    val meat = counts[ProteinCategory.MEAT] ?: 0
    val fish = counts[ProteinCategory.FISH] ?: 0
    val veg = counts[ProteinCategory.VEG] ?: 0
    val allowed = buildSet {
        add(ProteinCategory.VEG)
        add(ProteinCategory.OTHER)
        if (meat < rules.maxMeat) add(ProteinCategory.MEAT)
        if (fish < rules.maxFish) add(ProteinCategory.FISH)
    }
    if (remainingSlots == null) return allowed
    val needVeg = if (ProteinCategory.VEG in available) (rules.minVeg - veg).coerceAtLeast(0) else 0
    val needFish = if (ProteinCategory.FISH in available) {
        (minOf(rules.minFish, rules.maxFish) - fish).coerceAtLeast(0)
    } else {
        0
    }
    val required = buildSet {
        if (needVeg > 0) add(ProteinCategory.VEG)
        if (needFish > 0) add(ProteinCategory.FISH)
    }
    return if (required.isNotEmpty() && needVeg + needFish >= remainingSlots) required else allowed
}

private fun score(recipe: RecipeEntity, scoring: PlanScoring): Int =
    (scoring.feedbackScores[recipe.id] ?: 0) +
        (if (recipe.isFavorite == 1) 2 else 0) +
        (if (recipe.id in scoring.organicIds) 1 else 0)

/**
 * Wählt ein Rezept für einen Platz: erlaubte Kategorie → [prefer] (gleiche Art beim Tauschen)
 * → Aufwand passend zu Schnell-/Gästetag → Ranking (Score absteigend, dann seltenere Küche) →
 * Zufall aus den besten 40 %. Jede Stufe fällt auf die vorherige zurück, wenn sie leer wäre.
 * Vor dem (stabilen) Sortieren wird gemischt — sonst gewännen bei Gleichstand immer die
 * alphabetisch ersten Rezepte, weil der Pool nach Namen sortiert aus Room kommt.
 */
internal fun pickRecipe(
    day: WeekplanDayEntity,
    candidates: List<RecipeEntity>,
    counts: Map<ProteinCategory, Int>,
    rules: PlanRules,
    remainingSlots: Int?,
    usedCuisines: List<String>,
    scoring: PlanScoring,
    random: Random,
    prefer: ProteinCategory? = null,
): RecipeEntity? {
    if (candidates.isEmpty()) return null
    val allowed = allowedCategories(counts, rules, remainingSlots, candidates.map { it.category }.toSet())
    val byCategory = candidates.filter { it.category in allowed }.ifEmpty { candidates }
    val byPreference = byCategory.filter { it.category == prefer }.ifEmpty { byCategory }
    val byEffort = when {
        day.isQuickDay == 1 -> byPreference.filter { it.effort.lowercase() in QUICK_EFFORTS }
        day.isGuestDay == 1 -> byPreference.filter { it.effort.lowercase() in FANCY_EFFORTS }
        else -> byPreference
    }.ifEmpty { byPreference }
    val ranked = byEffort.shuffled(random).sortedWith(
        compareByDescending<RecipeEntity> { score(it, scoring) }
            .thenBy { recipe ->
                val cuisine = recipe.cuisine.lowercase()
                if (cuisine.isBlank()) 0 else usedCuisines.count { it == cuisine }
            },
    )
    return ranked.take(maxOf(1, (ranked.size * 0.4).toInt())).random(random)
}

private fun cuisinesOf(recipes: List<RecipeEntity>): List<String> =
    recipes.map { it.cuisine.lowercase() }.filter { it.isNotBlank() }

/**
 * Belegt [daysToFill] mit je einem Rezept aus dem bereits gefilterten [pool]. [kept] bleibt in
 * der Woche: zählt zur Balance und wird nicht noch einmal gewählt. Reicht der Pool nicht,
 * dürfen sich Rezepte wiederholen.
 */
fun planWeek(
    daysToFill: List<WeekplanDayEntity>,
    pool: List<RecipeEntity>,
    kept: List<RecipeEntity>,
    rules: PlanRules,
    scoring: PlanScoring,
    random: Random = Random.Default,
): List<NewWeekplanEntry> {
    val counts = kept.groupingBy { it.category }.eachCount().toMutableMap()
    val usedIds = kept.map { it.id }.toMutableSet()
    val usedCuisines = cuisinesOf(kept).toMutableList()
    val entries = mutableListOf<NewWeekplanEntry>()
    daysToFill.forEachIndexed { index, day ->
        val chosen = pickRecipe(
            day = day,
            candidates = pool.filter { it.id !in usedIds }.ifEmpty { pool },
            counts = counts,
            rules = rules,
            remainingSlots = daysToFill.size - index,
            usedCuisines = usedCuisines,
            scoring = scoring,
            random = random,
        ) ?: return@forEachIndexed
        entries += NewWeekplanEntry(dayId = day.id, recipeId = chosen.id)
        usedIds += chosen.id
        counts.merge(chosen.category, 1, Int::plus)
        cuisinesOf(listOf(chosen)).forEach(usedCuisines::add)
    }
    return entries
}

/**
 * Alternative für einen Eintrag (Tausch-Knopf): gleiche Art wie [current] bevorzugt,
 * Obergrenzen der übrigen Woche eingehalten, Mindestwerte nicht erzwungen. [weekOthers] = alle
 * anderen Rezepte der Woche, [excludeIds] = aktuelles und bereits verworfene Rezepte.
 * `null`, wenn nichts mehr passt.
 */
fun pickAlternative(
    day: WeekplanDayEntity,
    current: RecipeEntity?,
    pool: List<RecipeEntity>,
    weekOthers: List<RecipeEntity>,
    excludeIds: Set<String>,
    rules: PlanRules,
    scoring: PlanScoring,
    random: Random = Random.Default,
): RecipeEntity? {
    val otherIds = weekOthers.map { it.id }.toSet()
    return pickRecipe(
        day = day,
        candidates = pool.filter { it.id !in excludeIds && it.id !in otherIds },
        counts = weekOthers.groupingBy { it.category }.eachCount(),
        rules = rules,
        remainingSlots = null,
        usedCuisines = cuisinesOf(weekOthers),
        scoring = scoring,
        random = random,
        prefer = current?.category,
    )
}

/**
 * Merkt je Eintrag, welche Rezepte der Tausch-Knopf schon gezeigt hat, damit wiederholtes Tippen
 * jedes Mal ein neues Rezept bringt (Vereinfachungs-Interview Frage 11). Sind alle durch,
 * beginnt die Runde mit [restart] von vorn.
 */
class SwapHistory {
    private val shown = mutableMapOf<String, MutableSet<String>>()

    /** Das aktuelle Rezept als gezeigt vermerken und alle bisher gezeigten liefern. */
    fun excluded(entryId: String, currentRecipeId: String): Set<String> =
        shown.getOrPut(entryId) { mutableSetOf() }.apply { add(currentRecipeId) }.toSet()

    fun restart(entryId: String, currentRecipeId: String) {
        shown[entryId] = mutableSetOf(currentRecipeId)
    }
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
