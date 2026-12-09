package com.helga.android.data.util

/**
 * Artikel mit Menge als eine Zeile, Zahlen wie `formatQuantity` der Uhr
 * (`wear/.../WearListLogic.kt`), damit Widget und Uhr gleich aussehen: Menge 1 ohne Einheit →
 * nur der Name; ganze Zahlen ohne Nachkommastellen, sonst mit Dezimalkomma.
 * „2 Zwiebeln“, „1,5 kg Mehl“, „500 g Hack“.
 */
fun quantityLabel(name: String, quantity: Double, unit: String): String {
    if (quantity <= 0.0 || (quantity == 1.0 && unit.isBlank())) return name
    val number = if (quantity % 1.0 == 0.0) quantity.toLong().toString() else quantity.toString().replace('.', ',')
    return listOf(number, unit.trim(), name).filter { it.isNotEmpty() }.joinToString(" ")
}
