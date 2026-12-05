package com.helga.android.data.wear

import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.repository.sortAisleNames
import com.helga.android.wearprotocol.WearAisle
import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot

/**
 * Baut den Snapshot für die Uhr: Gänge in derselben Reihenfolge wie im Einkaufslisten-Tab
 * ([sortAisleNames]), Produkte innerhalb eines Gangs in DAO-Reihenfolge (sortOrder, Name).
 * Gelöschte Items fallen weg. `null`, wenn es keine Liste gibt.
 */
fun buildWearSnapshot(
    list: ShoppingListEntity?,
    items: List<ShoppingItemEntity>,
    aisleSortMap: Map<String, Int>,
): WearSnapshot? {
    if (list == null) return null
    val byAisle = items.filter { it.deleted == 0 }.groupBy { it.aisle }
    return WearSnapshot(
        listId = list.id,
        listName = list.name,
        aisles = sortAisleNames(byAisle.keys, aisleSortMap).map { aisle ->
            WearAisle(
                name = aisle,
                items = byAisle.getValue(aisle).map { item ->
                    WearItem(
                        id = item.id,
                        name = item.name,
                        quantity = item.quantity,
                        unit = item.unit,
                        checked = item.isChecked == 1,
                    )
                },
            )
        },
    )
}
