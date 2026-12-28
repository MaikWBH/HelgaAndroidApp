package com.helga.android.data.repository

import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanDayMarkerAssignmentEntity
import com.helga.android.data.local.entity.WeekplanDayMarkerEntity
import com.helga.android.data.local.entity.WeekplanExtraEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.local.entity.WeekplanSettingsEntity
import com.helga.android.data.local.dao.WeekplanSettingsDao
import com.helga.android.data.local.dao.WeekplanConstraintsDao
import com.helga.android.data.local.entity.WeekplanConstraintsEntity
import com.helga.android.data.model.DayNutrition
import com.helga.android.data.model.PlanChange
import com.helga.android.data.model.WeekplanExportItem
import com.helga.android.data.model.WeekplanNutrition
import com.helga.android.data.model.WeekplanUndo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WeekplanRepository @Inject constructor(
    private val weekplanDao: WeekplanDao,
    private val weekplanSettingsDao: WeekplanSettingsDao,
    private val weekplanConstraintsDao: WeekplanConstraintsDao,
    private val recipeDao: RecipeDao,
    private val recipeRepository: RecipeRepository,
    private val shoppingRepository: ShoppingRepository,
) {

    /** Speichert die Wochenplan-Einstellungen lokal (dirty = 1). */
    suspend fun saveSettings(planDays: Int, shoppingDay: Int) {
        weekplanSettingsDao.upsert(
            WeekplanSettingsEntity(
                id = "global",
                planDays = planDays,
                shoppingDay = shoppingDay,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
        )
    }

    fun observeDays(): Flow<List<WeekplanDayEntity>> = weekplanDao.observeDays()
    fun observeRecipeCount(dayId: String): Flow<Int> = weekplanDao.observeRecipeCount(dayId)
    fun observeExtraCount(dayId: String): Flow<Int> = weekplanDao.observeExtraCount(dayId)
    fun observeRecipesForDays(dayIds: List<String>): Flow<List<WeekplanRecipeEntity>> = weekplanDao.observeRecipesForDays(dayIds)
    fun observeExtrasForDays(dayIds: List<String>): Flow<List<WeekplanExtraEntity>> = weekplanDao.observeExtrasForDays(dayIds)
    suspend fun upsertDay(day: WeekplanDayEntity) = weekplanDao.upsertDay(day)
    fun observeConstraints(): Flow<WeekplanConstraintsEntity?> = weekplanConstraintsDao.observe()
    suspend fun upsertConstraints(constraints: WeekplanConstraintsEntity) = weekplanConstraintsDao.upsert(constraints)
    fun observeTodayRecipeId(date: String): Flow<String?> = weekplanDao.observeTodayRecipeId(date)
    suspend fun recipesForDay(dayId: String): List<WeekplanRecipeEntity> = weekplanDao.recipesForDay(dayId)

    @OptIn(ExperimentalCoroutinesApi::class)
    /** True, wenn mindestens ein Tag im Zeitraum mindestens ein Rezept hat. */
    fun observeHasRecipesBetween(startDate: String, endDate: String): Flow<Boolean> =
        weekplanDao.observeDaysBetween(startDate, endDate).flatMapLatest { days ->
            if (days.isEmpty()) flowOf(false)
            else combine(days.map { weekplanDao.observeRecipeCount(it.id) }) { counts -> counts.any { it > 0 } }
        }

    suspend fun daysBetween(startDate: String, endDate: String): List<WeekplanDayEntity> =
        weekplanDao.getDaysBetween(startDate, endDate)

    fun observeDaysBetween(startDate: String, endDate: String): Flow<List<WeekplanDayEntity>> =
        weekplanDao.observeDaysBetween(startDate, endDate)

    // Serialisiert getOrCreateDay(): Parallele Aufrufe für dasselbe Datum (z. B. ensureWeek bei jeder
    // Änderung) sahen sonst beide „existiert nicht“ und legten zwei Tageskarten an.
    private val dayCreationMutex = Mutex()

    suspend fun getOrCreateDay(planDate: String): WeekplanDayEntity = dayCreationMutex.withLock {
        val existing = weekplanDao.findDayByDate(planDate)
        if (existing != null) return@withLock existing
        val day = WeekplanDayEntity(
            id = UUID.randomUUID().toString(),
            planDate = planDate,
            updatedAt = System.currentTimeMillis(),
            dirty = 1,
        )
        weekplanDao.upsertDay(day)
        day
    }

    suspend fun updateNote(dayId: String, note: String) {
        weekplanDao.updateNote(dayId, note, System.currentTimeMillis())
    }

    suspend fun addRecipe(dayId: String, recipeId: String) {
        val maxPos = weekplanDao.maxRecipePosition(dayId) ?: -1
        val entry = WeekplanRecipeEntity(
            id = UUID.randomUUID().toString(),
            weekplanDayId = dayId,
            recipeId = recipeId,
            position = maxPos + 1,
            updatedAt = System.currentTimeMillis(),
            dirty = 1,
        )
        weekplanDao.upsertWeekplanRecipe(entry)
    }

    suspend fun removeRecipe(entry: WeekplanRecipeEntity) {
        weekplanDao.softDeleteWeekplanRecipe(entry.id, System.currentTimeMillis())
    }

    suspend fun recipesForDays(dayIds: List<String>): List<WeekplanRecipeEntity> =
        if (dayIds.isEmpty()) emptyList() else weekplanDao.recipesForDays(dayIds)

    /** Rezept festsetzen oder lösen (wochenplan A17). */
    suspend fun setRecipeLocked(entry: WeekplanRecipeEntity, locked: Boolean) {
        weekplanDao.setRecipeLocked(entry.id, if (locked) 1 else 0, System.currentTimeMillis())
    }

    /**
     * Wendet [change] in einem Rutsch an (wochenplan A17): Entfernungen soft-löschen, Neues je Tag
     * hinter die verbleibenden Einträge hängen. Liefert, was „Rückgängig" braucht.
     */
    suspend fun applyPlanChange(change: PlanChange): WeekplanUndo {
        val ts = System.currentTimeMillis()
        change.removals.forEach { weekplanDao.softDeleteWeekplanRecipe(it.id, ts) }
        val nextPosition = mutableMapOf<String, Int>()
        val added = change.additions.map { addition ->
            val position = nextPosition[addition.dayId]
                ?: ((weekplanDao.maxRecipePosition(addition.dayId) ?: -1) + 1)
            nextPosition[addition.dayId] = position + 1
            WeekplanRecipeEntity(
                id = UUID.randomUUID().toString(),
                weekplanDayId = addition.dayId,
                recipeId = addition.recipeId,
                position = position,
                mealSlot = addition.mealSlot,
                updatedAt = ts,
                dirty = 1,
            )
        }
        if (added.isNotEmpty()) weekplanDao.upsertWeekplanRecipes(added)
        return WeekplanUndo(restore = change.removals, removeIds = added.map { it.id })
    }

    /** Tauscht nur das Rezept eines Eintrags; Position, Mahlzeiten-Tag und Schloss bleiben. */
    suspend fun replaceRecipe(entry: WeekplanRecipeEntity, newRecipeId: String): WeekplanUndo {
        weekplanDao.upsertWeekplanRecipe(
            entry.copy(recipeId = newRecipeId, updatedAt = System.currentTimeMillis(), dirty = 1)
        )
        return WeekplanUndo(restore = listOf(entry))
    }

    /**
     * Nimmt [applyPlanChange]/[replaceRecipe] zurück — mit frischem Zeitstempel, damit der alte
     * Stand per LWW auch auf dem Server gewinnt.
     */
    suspend fun undo(undo: WeekplanUndo) {
        val ts = System.currentTimeMillis()
        undo.removeIds.forEach { weekplanDao.softDeleteWeekplanRecipe(it, ts) }
        if (undo.restore.isNotEmpty()) {
            weekplanDao.upsertWeekplanRecipes(undo.restore.map { it.copy(deleted = 0, updatedAt = ts, dirty = 1) })
        }
        // Nur die Markierung zurücksetzen — [setSkipped] würde den Tag leeren
        undo.reskipDayIds.forEach { weekplanDao.setSkipped(it, 1, ts) }
    }

    /**
     * Verschiebt einen Eintrag an [targetDate] (wochenplan A19): gleiche Id und Mahlzeit,
     * festgesetzt, hinter die Rezepte des Zieltags; hebt dort „Kein Kochen" auf. Legt den
     * Zieltag an, falls ihn noch niemand geöffnet hat.
     */
    suspend fun moveRecipe(entry: WeekplanRecipeEntity, targetDate: String): WeekplanUndo {
        val target = getOrCreateDay(targetDate)
        val ts = System.currentTimeMillis()
        val wasSkipped = target.isSkipped == 1
        if (wasSkipped) weekplanDao.setSkipped(target.id, 0, ts)
        val position = (weekplanDao.maxRecipePosition(target.id) ?: -1) + 1
        weekplanDao.upsertWeekplanRecipe(
            entry.copy(weekplanDayId = target.id, position = position, isLocked = 1, updatedAt = ts, dirty = 1)
        )
        return WeekplanUndo(
            restore = listOf(entry),
            reskipDayIds = if (wasSkipped) listOf(target.id) else emptyList(),
        )
    }

    /** Hängt einen Tag an die Woche mit diesem ISO-Montag an; leer = abhängen (löscht nichts). */
    suspend fun setAppendedToWeek(dayId: String, weekMonday: String) {
        weekplanDao.setAppendedToWeek(dayId, weekMonday, System.currentTimeMillis())
    }

    /** Mahlzeiten-Tag je Eintrag setzen/löschen (wochenplan A14) — leerer String = kein Slot. */
    suspend fun setMealSlot(entry: WeekplanRecipeEntity, mealSlot: String) {
        weekplanDao.upsertWeekplanRecipe(
            entry.copy(mealSlot = mealSlot, updatedAt = System.currentTimeMillis(), dirty = 1)
        )
    }

    suspend fun addExtra(dayId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val maxPos = weekplanDao.maxExtraPosition(dayId) ?: -1
        val extra = WeekplanExtraEntity(
            id = UUID.randomUUID().toString(),
            weekplanDayId = dayId,
            itemText = trimmed,
            position = maxPos + 1,
            updatedAt = System.currentTimeMillis(),
            dirty = 1,
        )
        weekplanDao.upsertExtra(extra)
    }

    suspend fun removeExtra(extra: WeekplanExtraEntity) {
        weekplanDao.softDeleteExtra(extra.id, System.currentTimeMillis())
    }

    /** Entfernt alle Rezepte und Extras eines Tages, lässt den Tag selbst aber bestehen. */
    suspend fun clearDay(dayId: String) {
        val ts = System.currentTimeMillis()
        weekplanDao.recipesForDay(dayId).forEach { weekplanDao.softDeleteWeekplanRecipe(it.id, ts) }
        weekplanDao.extrasForDay(dayId).forEach { weekplanDao.softDeleteExtra(it.id, ts) }
    }

    suspend fun deleteDay(dayId: String) {
        clearDay(dayId)
        weekplanDao.softDeleteDay(dayId, System.currentTimeMillis())
    }

    /**
     * Markiert einen Tag als übersprungen (kein Kochen nötig) oder hebt das wieder auf.
     * Beim Aktivieren werden vorhandene Rezepte/Extras entfernt — der Aufrufer muss vorher
     * warnen, falls der Tag bereits belegt war.
     */
    suspend fun setSkipped(dayId: String, skipped: Boolean) {
        if (skipped) clearDay(dayId)
        weekplanDao.setSkipped(dayId, if (skipped) 1 else 0, System.currentTimeMillis())
    }

    /**
     * Sammelt alle Export-Kandidaten (Rezeptzutaten + Extras) für die angegebenen Tage, ohne
     * etwas zu schreiben — Grundlage für die Export-Vorschau, in der einzelne Produkte vor der
     * Übernahme abgewählt werden können.
     */
    suspend fun collectExportItems(dayIds: List<String>, desiredServings: Int = 0): List<WeekplanExportItem> {
        val items = mutableListOf<WeekplanExportItem>()
        dayIds.forEach { dayId ->
            weekplanDao.recipesForDay(dayId).forEach { entry ->
                val recipe = recipeDao.findById(entry.recipeId)
                val baseServings = recipe?.recipeYield?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() } ?: 0
                val scale = if (desiredServings > 0 && baseServings > 0) desiredServings.toDouble() / baseServings else 1.0
                val ingredients = recipeDao.ingredientsByRecipeId(entry.recipeId)
                ingredients.filter { it.deleted == 0 }.forEach { ingredient ->
                    items.add(
                        WeekplanExportItem(
                            key = ingredient.id,
                            name = ingredient.food,
                            quantity = ingredient.quantity * scale,
                            unit = ingredient.unit,
                            recipeName = recipe?.name ?: "",
                        )
                    )
                }
            }
            weekplanDao.extrasForDay(dayId).forEach { extra ->
                items.add(
                    WeekplanExportItem(
                        key = extra.id,
                        name = extra.itemText,
                        quantity = 0.0,
                        unit = "",
                        recipeName = "",
                    )
                )
            }
        }
        return items
    }

    /** Schreibt die (in der Vorschau bestätigten) Export-Positionen in die Einkaufsliste. */
    suspend fun applyExportItems(items: List<WeekplanExportItem>, shoppingListId: String) {
        items.forEach { item ->
            shoppingRepository.addOrMergeItem(
                listId = shoppingListId,
                name = item.name,
                quantity = item.quantity,
                unit = item.unit,
                source = "weekplan",
                recipeName = item.recipeName,
            )
        }
    }

    // ── Tagesmarker (wochenplan A11) ────────────────────────────────────────────

    fun observeMarkers(): Flow<List<WeekplanDayMarkerEntity>> = weekplanDao.observeMarkers()

    fun observeMarkerAssignmentsForDays(dayIds: List<String>): Flow<List<WeekplanDayMarkerAssignmentEntity>> =
        weekplanDao.observeMarkerAssignmentsForDays(dayIds)

    suspend fun createMarker(name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        weekplanDao.upsertMarker(
            WeekplanDayMarkerEntity(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                color = color,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
        )
    }

    suspend fun updateMarker(marker: WeekplanDayMarkerEntity, name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        weekplanDao.upsertMarker(
            marker.copy(name = trimmed, color = color, updatedAt = System.currentTimeMillis(), dirty = 1)
        )
    }

    suspend fun deleteMarker(marker: WeekplanDayMarkerEntity) {
        weekplanDao.upsertMarker(marker.copy(deleted = 1, updatedAt = System.currentTimeMillis(), dirty = 1))
    }

    /** Ordnet einen Marker einem Tag zu oder entfernt ihn wieder, falls bereits zugeordnet. */
    suspend fun toggleMarkerOnDay(dayId: String, markerId: String) {
        val existing = weekplanDao.findMarkerAssignment(dayId, markerId)
        val ts = System.currentTimeMillis()
        if (existing != null) {
            weekplanDao.upsertMarkerAssignment(existing.copy(deleted = 1, updatedAt = ts, dirty = 1))
        } else {
            weekplanDao.upsertMarkerAssignment(
                WeekplanDayMarkerAssignmentEntity(
                    id = UUID.randomUUID().toString(),
                    weekplanDayId = dayId,
                    markerId = markerId,
                    updatedAt = ts,
                    dirty = 1,
                )
            )
        }
    }

    suspend fun getWeekplanNutrition(startDate: String, endDate: String): WeekplanNutrition {
        val days = weekplanDao.getDaysBetween(startDate, endDate)
        val dayNutritions = mutableListOf<DayNutrition>()
        var totalKcal = 0.0
        var totalRecipes = 0

        days.forEach { day ->
            val recipes = weekplanDao.recipesForDay(day.id)
            val dayRecipes = mutableListOf<String>()
            var dayTotalKcal = 0.0

            recipes.forEach { entry ->
                val recipe = recipeDao.findById(entry.recipeId)
                if (recipe != null && recipe.deleted == 0) {
                    dayRecipes.add(recipe.name)
                    val nutrition = recipeRepository.getRecipeNutrition(recipe.id)
                    dayTotalKcal += nutrition.kcalPerPortion
                    totalRecipes++
                }
            }

            val avgDayKcal = if (recipes.isNotEmpty()) dayTotalKcal / recipes.size else 0.0
            dayNutritions.add(
                DayNutrition(
                    date = day.planDate,
                    recipeNames = dayRecipes,
                    avgKcal = avgDayKcal,
                    totalRecipes = recipes.size,
                )
            )
            totalKcal += avgDayKcal
        }

        val weekAvgKcal = if (days.isNotEmpty()) totalKcal / days.size else 0.0

        return WeekplanNutrition(
            days = dayNutritions,
            weekAvgKcal = weekAvgKcal,
            totalRecipes = totalRecipes,
        )
    }
}
