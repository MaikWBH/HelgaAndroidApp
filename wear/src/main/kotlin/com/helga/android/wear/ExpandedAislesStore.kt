package com.helga.android.wear

import android.content.Context

/** Merkt sich pro Liste, welche Gänge aufgeklappt sind (überlebt App-Neustarts). */
class ExpandedAislesStore(context: Context) {

    private val prefs = context.getSharedPreferences("wear_expanded_aisles", Context.MODE_PRIVATE)

    fun load(listId: String): Set<String> = prefs.getStringSet(listId, null)?.toSet().orEmpty()

    fun save(listId: String, expanded: Set<String>) {
        prefs.edit().putStringSet(listId, expanded).apply()
    }
}
