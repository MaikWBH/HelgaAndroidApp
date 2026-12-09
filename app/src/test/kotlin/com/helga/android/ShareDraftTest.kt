package com.helga.android

import com.helga.android.ui.shopping.shareDraftOf
import com.helga.android.ui.shopping.toggle
import org.junit.Assert.assertEquals
import org.junit.Test

/** Vorschau für geteilten Text (plattform A10): Was nach Artikel aussieht, ist vorausgewählt. */
class ShareDraftTest {

    private val text = "Hallo Schatz, kannst du noch was mitbringen?\nMilch\n2 Zwiebeln"
    private val draft = shareDraftOf(text, null, "l1")

    @Test
    fun `likely items start selected`() = assertEquals(setOf(2, 3), draft.selected)

    @Test
    fun `toggling twice restores the selection`() = assertEquals(draft, draft.toggle(2).toggle(2))

    @Test
    fun `only selected entries are added`() = assertEquals(listOf("Milch"), draft.toggle(3).selectedEntries.map { it.name })
}
