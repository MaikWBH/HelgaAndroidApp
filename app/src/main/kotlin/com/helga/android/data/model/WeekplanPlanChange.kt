package com.helga.android.data.model

import com.helga.android.data.local.entity.WeekplanRecipeEntity

/** Ein neu einzuplanendes Rezept (wochenplan A17). */
data class NewWeekplanEntry(
    val dayId: String,
    val recipeId: String,
    val mealSlot: String = "",
)

/**
 * Eine Änderung am Wochenplan in einem Rutsch (wochenplan A17 — „Plan erstellen" und „Letzte
 * Woche übernehmen"): [removals] werden soft-gelöscht, [additions] neu angelegt.
 */
data class PlanChange(
    val removals: List<WeekplanRecipeEntity> = emptyList(),
    val additions: List<NewWeekplanEntry> = emptyList(),
)

/**
 * Alles, was „Rückgängig" braucht: [restore] sind Einträge im Zustand vor der Änderung (werden
 * mit `deleted = 0` zurückgeschrieben), [removeIds] die Ids der dabei neu angelegten Einträge,
 * [reskipDayIds] die Tage, die „Rückgängig" wieder auf „Kein Kochen" setzt (Verschieben hob die
 * Markierung auf, wochenplan A19).
 */
data class WeekplanUndo(
    val restore: List<WeekplanRecipeEntity> = emptyList(),
    val removeIds: List<String> = emptyList(),
    val reskipDayIds: List<String> = emptyList(),
)
