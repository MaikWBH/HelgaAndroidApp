package com.helga.android.data.repository

/**
 * Welche Einkaufsliste ist aktiv? Gemeinsame Regel für den Einkaufslisten-Tab
 * (`ShoppingListViewModel`) und die Uhr (`WearSyncPublisher`), damit beide dieselbe Liste zeigen.
 *
 * Reihenfolge: gerade gewählt → zuletzt gewählt (persistiert) → Standardliste → erste Liste.
 * Leere oder nicht (mehr) existierende IDs werden übersprungen.
 */
fun resolveActiveListId(
    listIds: List<String>,
    selectedId: String?,
    lastId: String?,
    defaultId: String?,
): String? = sequenceOf(selectedId, lastId, defaultId)
    .firstOrNull { !it.isNullOrBlank() && it in listIds }
    ?: listIds.firstOrNull()

/**
 * Sortiert Gang-Namen in Markt-Reihenfolge ([aisleSortMap]: Gang-Name → sortOrder des aktiven
 * Markts). Gänge ohne Markt-Eintrag folgen danach, „Ohne Gang" (leerer Name) steht ganz am Ende.
 * Stabil: Bei Gleichstand bleibt die Eingabereihenfolge erhalten.
 */
fun sortAisleNames(names: Collection<String>, aisleSortMap: Map<String, Int>): List<String> =
    names.sortedWith(
        compareBy { aisleSortMap[it] ?: if (it.isBlank()) Int.MAX_VALUE else Int.MAX_VALUE - 1 }
    )
