package com.helga.android.ui.shopping

import com.helga.android.data.util.ShoppingEntry
import com.helga.android.data.util.ShoppingTextParser

/**
 * Vorschau für geteilten Text (plattform A10): die erkannten Einträge, die angehakten
 * ([selected], Indizes in [entries]) und die Ziel-Liste.
 */
data class ShareDraft(val entries: List<ShoppingEntry>, val selected: Set<Int>, val targetListId: String?) {
    val selectedEntries: List<ShoppingEntry> get() = entries.filterIndexed { index, _ -> index in selected }
}

/** [selected] `null` = noch nichts gewählt: angehakt ist, was nach Artikel aussieht. */
fun shareDraftOf(text: String, selected: Set<Int>?, targetListId: String?): ShareDraft {
    val entries = ShoppingTextParser.parse(text)
    val initial = selected ?: entries.indices.filter { entries[it].likelyItem }.toSet()
    return ShareDraft(entries, initial, targetListId)
}

fun ShareDraft.toggle(index: Int): ShareDraft =
    copy(selected = if (index in selected) selected - index else selected + index)
