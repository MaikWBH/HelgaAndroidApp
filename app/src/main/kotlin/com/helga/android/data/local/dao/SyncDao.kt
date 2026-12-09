package com.helga.android.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/**
 * Liefert die `updatedAt`-Werte aller Einträge einer Tabelle in einem Rutsch.
 * Wird vom SyncEngine zur LWW-Vergleichsbasis genutzt – pro Sync nur eine Query
 * pro Tabelle, kein N+1.
 */
@Dao
interface SyncDao {

    @Query("SELECT id, updatedAt FROM recipes")
    suspend fun recipeTimestamps(): List<TimestampRow>

    // sync A9: gerätelokale Felder der Server-Gewinner, damit der Abgleich sie nicht
    // überschreibt. Aufruf in Blöcken zu 500 IDs – SQLite erlaubt auf API 26 nur 999 Variablen.
    @Query("SELECT id, is_favorite AS isFavorite, personalNotes, localImageUri FROM recipes WHERE id IN (:ids)")
    suspend fun recipeLocalFields(ids: List<String>): List<RecipeLocalFields>

    @Query("SELECT id, localImageUri, source FROM receipts WHERE id IN (:ids)")
    suspend fun receiptLocalFields(ids: List<String>): List<ReceiptLocalFields>

    @Query("SELECT id, updatedAt FROM recipe_ingredients")
    suspend fun ingredientTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM recipe_instructions")
    suspend fun instructionTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM recipe_tags")
    suspend fun tagTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM recipe_categories")
    suspend fun categoryTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM shopping_lists")
    suspend fun shoppingListTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM shopping_items")
    suspend fun shoppingItemTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM stores")
    suspend fun storeTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM store_aisles")
    suspend fun storeAisleTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM aisle_products")
    suspend fun aisleProductTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM shopping_list_staples")
    suspend fun stapleTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM quick_emojis")
    suspend fun quickEmojiTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_days")
    suspend fun weekplanDayTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_recipes")
    suspend fun weekplanRecipeTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_extras")
    suspend fun weekplanExtraTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_settings")
    suspend fun weekplanSettingsTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_constraints")
    suspend fun weekplanConstraintsTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM receipts")
    suspend fun receiptTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM receipt_items")
    suspend fun receiptItemTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM monthly_budgets")
    suspend fun monthlyBudgetTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM off_products")
    suspend fun offProductTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM recipe_history")
    suspend fun historyTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM recipe_feedback")
    suspend fun feedbackTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_day_markers")
    suspend fun weekplanDayMarkerTimestamps(): List<TimestampRow>

    @Query("SELECT id, updatedAt FROM weekplan_day_marker_assignments")
    suspend fun weekplanDayMarkerAssignmentTimestamps(): List<TimestampRow>

    // ── Löschmarker aufräumen (sync A8) ─────────────────────────────────────────
    // Endgültig gelöscht wird nur, was der Server schon hat (dirty = 0) und älter als die
    // Frist ist. Der Server behält seine Löschmarker, damit andere Geräte sie noch bekommen.

    @Query("DELETE FROM recipe_ingredients WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeIngredients(cutoff: Long): Int

    @Query("DELETE FROM recipe_instructions WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeInstructions(cutoff: Long): Int

    @Query("DELETE FROM recipe_tags WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeTags(cutoff: Long): Int

    @Query("DELETE FROM recipe_categories WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeCategories(cutoff: Long): Int

    @Query("DELETE FROM recipes WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeRecipes(cutoff: Long): Int

    @Query("DELETE FROM shopping_items WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeShoppingItems(cutoff: Long): Int

    @Query("DELETE FROM shopping_list_staples WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeStaples(cutoff: Long): Int

    @Query("DELETE FROM shopping_lists WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeShoppingLists(cutoff: Long): Int

    @Query("DELETE FROM aisle_products WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeAisleProducts(cutoff: Long): Int

    @Query("DELETE FROM store_aisles WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeStoreAisles(cutoff: Long): Int

    @Query("DELETE FROM stores WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeStores(cutoff: Long): Int

    @Query("DELETE FROM quick_emojis WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeQuickEmojis(cutoff: Long): Int

    @Query("DELETE FROM weekplan_recipes WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanRecipes(cutoff: Long): Int

    @Query("DELETE FROM weekplan_extras WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanExtras(cutoff: Long): Int

    @Query("DELETE FROM weekplan_day_marker_assignments WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanDayMarkerAssignments(cutoff: Long): Int

    @Query("DELETE FROM weekplan_days WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanDays(cutoff: Long): Int

    @Query("DELETE FROM weekplan_day_markers WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanDayMarkers(cutoff: Long): Int

    @Query("DELETE FROM weekplan_settings WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanSettings(cutoff: Long): Int

    @Query("DELETE FROM weekplan_constraints WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeWeekplanConstraints(cutoff: Long): Int

    @Query("DELETE FROM recipe_history WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeRecipeHistory(cutoff: Long): Int

    @Query("DELETE FROM recipe_feedback WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeRecipeFeedback(cutoff: Long): Int

    @Query("DELETE FROM receipt_items WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeReceiptItems(cutoff: Long): Int

    @Query("DELETE FROM receipts WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeReceipts(cutoff: Long): Int

    @Query("DELETE FROM monthly_budgets WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeMonthlyBudgets(cutoff: Long): Int

    @Query("DELETE FROM off_products WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
    suspend fun purgeOffProducts(cutoff: Long): Int

    // Kinder, deren Eltern-Zeile fehlt: RecipeRepository.softDelete und ShoppingRepository.deleteList
    // markieren nur die Eltern, die Kinder blieben sonst nach dem Aufräumen ewig liegen.
    @Query("DELETE FROM recipe_ingredients WHERE dirty = 0 AND recipeId NOT IN (SELECT id FROM recipes)")
    suspend fun purgeOrphanIngredients(): Int

    @Query("DELETE FROM recipe_instructions WHERE dirty = 0 AND recipeId NOT IN (SELECT id FROM recipes)")
    suspend fun purgeOrphanInstructions(): Int

    @Query("DELETE FROM shopping_items WHERE dirty = 0 AND listId NOT IN (SELECT id FROM shopping_lists)")
    suspend fun purgeOrphanShoppingItems(): Int

    // Bilddateien der Zeilen, die gleich endgültig gelöscht werden (vor purgeTombstones lesen).
    @Query("SELECT localImageUri FROM recipes WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff AND localImageUri != ''")
    suspend fun purgeableRecipeImages(cutoff: Long): List<String>

    @Query("SELECT localImageUri FROM receipts WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff AND localImageUri != ''")
    suspend fun purgeableReceiptImages(cutoff: Long): List<String>

    /** Alle Aufräum-Abfragen in einer Transaktion: Kinder vor Eltern, Waisen zuletzt. Summe der Löschungen. */
    @Transaction
    suspend fun purgeTombstones(cutoff: Long): Int {
        val deleted = listOf(
            purgeIngredients(cutoff),
            purgeInstructions(cutoff),
            purgeTags(cutoff),
            purgeCategories(cutoff),
            purgeRecipes(cutoff),
            purgeShoppingItems(cutoff),
            purgeStaples(cutoff),
            purgeShoppingLists(cutoff),
            purgeAisleProducts(cutoff),
            purgeStoreAisles(cutoff),
            purgeStores(cutoff),
            purgeQuickEmojis(cutoff),
            purgeWeekplanRecipes(cutoff),
            purgeWeekplanExtras(cutoff),
            purgeWeekplanDayMarkerAssignments(cutoff),
            purgeWeekplanDays(cutoff),
            purgeWeekplanDayMarkers(cutoff),
            purgeWeekplanSettings(cutoff),
            purgeWeekplanConstraints(cutoff),
            purgeRecipeHistory(cutoff),
            purgeRecipeFeedback(cutoff),
            purgeReceiptItems(cutoff),
            purgeReceipts(cutoff),
            purgeMonthlyBudgets(cutoff),
            purgeOffProducts(cutoff),
            purgeOrphanIngredients(),
            purgeOrphanInstructions(),
            purgeOrphanShoppingItems(),
        )
        return deleted.sum()
    }
}

data class TimestampRow(val id: String, val updatedAt: Long)

data class RecipeLocalFields(val id: String, val isFavorite: Int, val personalNotes: String, val localImageUri: String)

data class ReceiptLocalFields(val id: String, val localImageUri: String, val source: String)
