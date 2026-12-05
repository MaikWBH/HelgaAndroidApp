package com.helga.android.wear

import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot

/** Ein Gang, wie ihn die Uhr anzeigt. [name] leer = „Ohne Gang". */
data class AisleUi(
    val name: String,
    val items: List<WearItem>,
    val openCount: Int,
    val expanded: Boolean,
) {
    val done: Boolean get() = openCount == 0
}

fun buildAisleUi(snapshot: WearSnapshot, expanded: Set<String>): List<AisleUi> =
    snapshot.aisles.map { aisle ->
        AisleUi(
            name = aisle.name,
            items = aisle.items,
            openCount = aisle.items.count { !it.checked },
            expanded = aisle.name in expanded,
        )
    }

fun WearSnapshot.openCount(): Int = aisles.sumOf { aisle -> aisle.items.count { !it.checked } }

fun WearSnapshot.checkedItemIds(): List<String> =
    aisles.flatMap { aisle -> aisle.items.filter { it.checked }.map { it.id } }

/**
 * Gang, der durch das Abhaken von [itemId] komplett erledigt wird — sonst `null`
 * (auch wenn das Produkt schon abgehakt ist oder nicht existiert).
 */
fun WearSnapshot.aisleCompletedBy(itemId: String): String? {
    val aisle = aisles.firstOrNull { a -> a.items.any { it.id == itemId } } ?: return null
    val item = aisle.items.first { it.id == itemId }
    if (item.checked) return null
    return if (aisle.items.all { it.id == itemId || it.checked }) aisle.name else null
}

/** „Alle auf/zu": Ist irgendein Gang offen → alle zu, sonst alle auf. */
fun toggleAllExpanded(aisleNames: List<String>, expanded: Set<String>): Set<String> =
    if (aisleNames.any { it in expanded }) emptySet() else aisleNames.toSet()

/** „500 g", „2 Stk", „0,5 l". `null` für Menge 1 ohne Einheit oder Menge ≤ 0. */
fun formatQuantity(quantity: Double, unit: String): String? {
    if (quantity <= 0.0 || (quantity == 1.0 && unit.isBlank())) return null
    val number = if (quantity % 1.0 == 0.0) quantity.toLong().toString()
    else quantity.toString().replace('.', ',')
    return listOf(number, unit.trim()).filter { it.isNotEmpty() }.joinToString(" ")
}
