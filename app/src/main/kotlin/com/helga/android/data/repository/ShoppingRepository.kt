package com.helga.android.data.repository

import com.helga.android.data.local.dao.QuickEmojiDao
import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.QuickEmojiEntity
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.model.ItemCostEstimate
import com.helga.android.data.remote.ApiProvider
import com.helga.android.data.remote.dto.OffLookupBarcodeRequest
import com.helga.android.data.remote.dto.OffLookupBarcodeResponse
import com.helga.android.data.model.ItemOrigin
import com.helga.android.data.model.ItemOrigins
import com.helga.android.data.model.ListCostEstimate
import com.helga.android.data.model.StoreCost
import com.helga.android.data.shopping.AisleAssigner
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.data.util.ReceiptItemNormalizer
import com.helga.android.data.util.ShoppingUnitConverter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShoppingRepository @Inject constructor(
    private val shoppingDao: ShoppingDao,
    private val storeRepository: StoreRepository,
    private val receiptRepository: ReceiptRepository,
    private val apiProvider: ApiProvider,
    private val quickEmojiDao: QuickEmojiDao,
    private val aisleAssigner: AisleAssigner,
    private val syncScheduler: SyncScheduler,
) {

    fun observeQuickEmojis(): Flow<List<QuickEmojiEntity>> = quickEmojiDao.observeEmojis()

    suspend fun upsertQuickEmoji(emoji: QuickEmojiEntity) = quickEmojiDao.upsertEmoji(emoji)

    fun observeLists(): Flow<List<ShoppingListEntity>> = shoppingDao.observeLists()

    fun observeItemsByList(listId: String): Flow<List<ShoppingItemEntity>> =
        shoppingDao.observeItemsByList(listId)

    suspend fun searchItemNames(query: String): List<String> = shoppingDao.searchItemNames(query)

    suspend fun createList(name: String): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        shoppingDao.upsertList(
            ShoppingListEntity(id = id, name = name, updatedAt = now, dirty = 1)
        )
        return id
    }

    suspend fun setDefaultList(listId: String) {
        val now = System.currentTimeMillis()
        val lists = shoppingDao.lists()
        val updated = lists.map { list ->
            val isTarget = if (list.id == listId) 1 else 0
            if (list.isDefaultRecipe == isTarget && list.isActive == isTarget) list
            else list.copy(
                isDefaultRecipe = isTarget,
                isActive = isTarget,
                updatedAt = now,
                dirty = 1,
            )
        }
        if (updated.isNotEmpty()) shoppingDao.upsertLists(updated)
    }

    suspend fun deleteList(list: ShoppingListEntity) {
        val now = System.currentTimeMillis()
        shoppingDao.upsertList(list.copy(deleted = 1, updatedAt = now, dirty = 1, isActive = 0))
    }

    suspend fun addItem(
        listId: String,
        name: String,
        quantity: Double = 1.0,
        unit: String = "",
        aisle: String = "",
        source: String = "manual",
        recipeName: String = "",
    ): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val origins = listOf(ItemOrigin(recipe = recipeName, quantity = quantity, unit = unit))
        // Ohne ausdrücklich übergebenen Gang: gelernt → Stichwort (nur mit aktivem Markt)
        val resolvedAisle = aisle.ifEmpty { resolveAisle(name) }
        shoppingDao.upsertItem(
            ShoppingItemEntity(
                id = id,
                listId = listId,
                name = name,
                quantity = quantity,
                unit = unit,
                aisle = resolvedAisle,
                source = source,
                origins = ItemOrigins.encode(origins),
                updatedAt = now,
                dirty = 1,
            )
        )
        return id
    }

    /**
     * Gang für einen neuen Artikel: lokal (gelernt, Stichwort). Bleibt er bei aktivem Markt ohne Gang, wird die
     * Server-Kategorisierung im Hintergrund eingereiht (sofort kein Warten, ohne Netz bleibt er ohne Gang).
     */
    private suspend fun resolveAisle(name: String): String {
        val storeId = storeRepository.findActiveStoreId()
        val aisle = aisleAssigner.resolveLocal(name, storeId)
        if (aisle.isEmpty() && storeId != null) syncScheduler.enqueueAisleCategorize()
        return aisle
    }

    suspend fun toggleChecked(item: ShoppingItemEntity) {
        val now = System.currentTimeMillis()
        val newCheckedState = if (item.isChecked == 0) 1 else 0
        shoppingDao.upsertItem(
            item.copy(
                isChecked = newCheckedState,
                updatedAt = now,
                dirty = 1,
            )
        )
    }

    /**
     * Übernimmt einen Haken von der Uhr. Last-Write-Wins: nur wenn [changedAt] (Zeitpunkt des
     * Antippens auf der Uhr) neuer ist als der lokale Stand — so überschreibt ein verspätet
     * nachgelieferter Uhr-Haken keine neuere Änderung vom Handy. [changedAt] wird zum neuen
     * `updatedAt`, damit mehrere gepufferte Uhr-Aktionen untereinander richtig geordnet bleiben.
     * @return true, wenn sich etwas geändert hat.
     */
    suspend fun applyWearChecked(itemId: String, checked: Boolean, changedAt: Long): Boolean {
        val item = shoppingDao.findItemById(itemId) ?: return false
        val newValue = if (checked) 1 else 0
        if (item.deleted == 1 || changedAt <= item.updatedAt || item.isChecked == newValue) return false
        shoppingDao.upsertItem(item.copy(isChecked = newValue, updatedAt = changedAt, dirty = 1))
        return true
    }

    /**
     * Löscht (soft) die von der Uhr gemeldeten Produkte — nur die, die seit [changedAt] am Handy
     * nicht mehr geändert wurden (gleiche LWW-Regel wie [applyWearChecked]).
     * @return Anzahl gelöschter Produkte.
     */
    suspend fun applyWearDelete(itemIds: List<String>, changedAt: Long): Int {
        val toDelete = itemIds
            .mapNotNull { shoppingDao.findItemById(it) }
            .filter { it.deleted == 0 && changedAt > it.updatedAt }
        if (toDelete.isNotEmpty()) {
            shoppingDao.upsertItems(toDelete.map { it.copy(deleted = 1, updatedAt = changedAt, dirty = 1) })
        }
        return toDelete.size
    }

    suspend fun softDeleteItem(item: ShoppingItemEntity) {
        val now = System.currentTimeMillis()
        shoppingDao.upsertItem(item.copy(deleted = 1, updatedAt = now, dirty = 1))
    }

    /**
     * Setzt den Haken eines Artikels (Widget „Einkaufsliste“, plattform A8).
     * @return false, wenn der Artikel fehlt, gelöscht ist oder schon so steht — dann ändert sich nichts.
     */
    suspend fun setChecked(itemId: String, checked: Boolean): Boolean {
        val item = shoppingDao.findItemById(itemId) ?: return false
        val newValue = if (checked) 1 else 0
        if (item.deleted == 1 || item.isChecked == newValue) return false
        shoppingDao.upsertItem(item.copy(isChecked = newValue, updatedAt = System.currentTimeMillis(), dirty = 1))
        return true
    }

    /**
     * „Rückgängig“ nach einer Schnellerfassung: löscht (soft) die angegebenen Artikel. Fehlende
     * oder schon gelöschte werden übersprungen — etwa wenn der Sync sie inzwischen entfernt hat.
     */
    suspend fun softDeleteItemsById(ids: List<String>) {
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            val item = shoppingDao.findItemById(id) ?: return@forEach
            if (item.deleted == 1) return@forEach
            shoppingDao.upsertItem(item.copy(deleted = 1, updatedAt = now, dirty = 1))
        }
    }

    /**
     * Legt den Artikel in einen Gang und merkt sich das für das Produkt: Beim nächsten Mal kommt es von selbst
     * dorthin (einkaufsliste A10). Ein neuer Gangname legt den Gang an.
     * @return Name des Gangs; `null` bei leerem Namen oder wenn der Artikel fehlt
     */
    suspend fun assignAisle(itemId: String, aisleName: String): String? {
        if (aisleName.isBlank()) return null
        val name = shoppingDao.findItemById(itemId)?.name ?: return null
        val aisle = storeRepository.rememberAisle(name, aisleName)
        val current = shoppingDao.findItemById(itemId) ?: return null
        shoppingDao.upsertItem(current.copy(aisle = aisle, updatedAt = System.currentTimeMillis(), dirty = 1))
        return aisle
    }

    /**
     * Speichert den Bearbeiten-Dialog. Ein geänderter [aisle] wird für den neuen Namen gemerkt; ein umbenannter
     * Artikel ohne Gang bekommt den, den das Produkt schon hat.
     */
    suspend fun updateItem(id: String, quantity: Double, unit: String, name: String, aisle: String) {
        val existing = shoppingDao.findItemById(id) ?: return
        val newAisle = when {
            aisle.isNotBlank() && aisle != existing.aisle -> storeRepository.rememberAisle(name, aisle)
            existing.aisle.isBlank() && name.trim() != existing.name -> resolveAisle(name)
            else -> existing.aisle
        }
        shoppingDao.upsertItem(
            existing.copy(
                quantity = quantity,
                unit = unit.trim(),
                name = name.trim(),
                aisle = newAisle,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
        )
    }

    /** Löscht (soft) alle erledigten Artikel der Liste und liefert deren IDs (für „Rückgängig“). */
    suspend fun deleteCheckedItems(listId: String): List<String> {
        val now = System.currentTimeMillis()
        val checked = shoppingDao.checkedItems(listId)
        if (checked.isNotEmpty()) {
            shoppingDao.upsertItems(checked.map { it.copy(deleted = 1, updatedAt = now, dirty = 1) })
        }
        return checked.map { it.id }
    }

    /**
     * „Rückgängig“ nach dem Löschen (einkaufsliste A9): holt gelöschte Artikel zurück. Haken, Menge
     * und Gang bleiben; die Änderung geht beim nächsten Sync als neuere raus. Fehlende oder nicht
     * gelöschte Artikel werden übersprungen. Liefert die Anzahl wiederhergestellter Artikel.
     */
    suspend fun restoreItems(ids: List<String>): Int {
        val now = System.currentTimeMillis()
        var restored = 0
        ids.forEach { id ->
            val item = shoppingDao.findItemById(id) ?: return@forEach
            if (item.deleted == 0) return@forEach
            shoppingDao.upsertItem(item.copy(deleted = 0, updatedAt = now, dirty = 1))
            restored++
        }
        return restored
    }

    /**
     * Schätzt die Kosten einer Einkaufsliste anhand des Kassenbon-Preisverlaufs
     * ([ReceiptRepository.productPriceHistory]). Pro Position wird der Name über
     * [ReceiptItemNormalizer] auf denselben Schlüssel wie die Bon-Erfassung
     * abgebildet; ohne bisherigen Kauf bleibt die Position preislos (price = null).
     */
    suspend fun estimateListCosts(listId: String): ListCostEstimate {
        val items = shoppingDao.itemsByList(listId).filter { it.deleted == 0 }
        val histories = items.associateWith { item ->
            receiptRepository.productPriceHistory(ReceiptItemNormalizer.normalize(item.name))
        }
        val itemEstimates = items.map { item ->
            val price = histories[item]?.avgPrice
            ItemCostEstimate(
                itemId = item.id,
                name = item.name,
                quantity = item.quantity,
                unit = item.unit,
                price = price,
                totalPrice = price,
            )
        }
        val pricedCount = itemEstimates.count { it.totalPrice != null }
        val totalCost = itemEstimates.sumOf { it.totalPrice ?: 0.0 }
        val accuracy = if (itemEstimates.isEmpty()) 0.0 else pricedCount.toDouble() / itemEstimates.size

        val storeNames = mutableMapOf<String, String>()
        val storeSums = mutableMapOf<String, Double>()
        histories.values.filterNotNull().forEach { history ->
            history.storeComparison.forEach { store ->
                val key = store.storeId.ifBlank { store.storeName }
                storeNames[key] = store.storeName
                storeSums[key] = (storeSums[key] ?: 0.0) + store.bestPrice
            }
        }
        val storeComparison = storeSums.map { (key, sum) ->
            StoreCost(storeName = storeNames[key] ?: key, totalCost = sum)
        }.sortedBy { it.totalCost }

        return ListCostEstimate(
            listId = listId,
            items = itemEstimates,
            totalCost = totalCost,
            estimatedAccuracy = accuracy,
            storeComparison = storeComparison,
        )
    }

    /**
     * Fügt eine Zutat zur Liste hinzu oder mergt sie in ein bestehendes, noch
     * unabgehaktes Item mit gleichem Namen. Einheiten aus derselben Umrechnungs-
     * familie (g/kg, ml/l/cl, siehe [ShoppingUnitConverter]) werden dabei
     * zusammengeführt statt als getrennte Positionen stehen zu bleiben; bei
     * inkompatiblen Einheiten (z. B. "Stück" vs. "g") bleiben sie wie bisher
     * getrennt. Gang-Zuordnung wird bei Neuanlage automatisch über die aktive
     * Filiale nachgeschlagen. Gemeinsamer Pfad für Rezept- und Wochenplan-
     * Export, damit beide identische Ergebnisse liefern.
     */
    suspend fun addOrMergeItem(
        listId: String,
        name: String,
        quantity: Double,
        unit: String,
        source: String = "recipe",
        recipeName: String = "",
    ) {
        val norm = name.trim()
        if (norm.isBlank()) return
        val cleanUnit = unit.trim()
        val existing = shoppingDao.findUncheckedItemsByName(listId, norm)
            .firstOrNull { ShoppingUnitConverter.isCompatible(it.unit, cleanUnit) }
        val now = System.currentTimeMillis()
        val newOrigin = ItemOrigin(recipe = recipeName, quantity = quantity, unit = cleanUnit)
        if (existing != null) {
            val convertedQuantity = ShoppingUnitConverter.convert(quantity, cleanUnit, existing.unit)
            val mergedOrigins = ItemOrigins.decode(existing.origins) + newOrigin
            shoppingDao.upsertItem(
                existing.copy(
                    quantity = existing.quantity + convertedQuantity,
                    origins = ItemOrigins.encode(mergedOrigins),
                    updatedAt = now,
                    dirty = 1,
                )
            )
        } else {
            val aisle = resolveAisle(norm)
            shoppingDao.upsertItem(
                ShoppingItemEntity(
                    id = UUID.randomUUID().toString(),
                    listId = listId,
                    name = norm,
                    quantity = quantity,
                    unit = cleanUnit,
                    aisle = aisle,
                    source = source,
                    origins = ItemOrigins.encode(listOf(newOrigin)),
                    updatedAt = now,
                    dirty = 1,
                )
            )
        }
    }

    /** Serverseitige Artikelvorschläge; bei Timeout (1,5 s) oder Fehler eine leere Liste. */
    suspend fun suggestItems(query: String): List<String> {
        if (query.length < 2) return emptyList()
        return try {
            withTimeoutOrNull(1_500) { apiProvider.api().suggestItems(query).suggestions }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.d(e, "Failed to get server suggestions")
            emptyList()
        }
    }

    /** Barcode-Suche bei Open Food Facts über den Sync-Server. Fehler werden an den Aufrufer weitergereicht. */
    suspend fun lookupBarcode(req: OffLookupBarcodeRequest): OffLookupBarcodeResponse =
        apiProvider.api().lookupBarcode(req)
}
