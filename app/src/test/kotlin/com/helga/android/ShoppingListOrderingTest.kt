package com.helga.android

import com.helga.android.data.repository.resolveActiveListId
import com.helga.android.data.repository.sortAisleNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingListOrderingTest {

    private val ids = listOf("A", "B", "C")

    @Test
    fun `selected list wins`() {
        assertEquals("C", resolveActiveListId(ids, selectedId = "C", lastId = "B", defaultId = "A"))
    }

    @Test
    fun `last list wins over default`() {
        assertEquals("B", resolveActiveListId(ids, selectedId = null, lastId = "B", defaultId = "A"))
    }

    @Test
    fun `deleted last list falls back to default`() {
        assertEquals("A", resolveActiveListId(ids, selectedId = null, lastId = "X", defaultId = "A"))
    }

    @Test
    fun `blank ids fall back to first list`() {
        assertEquals("A", resolveActiveListId(listOf("A", "B"), selectedId = null, lastId = "", defaultId = ""))
    }

    @Test
    fun `no lists gives null`() {
        assertNull(resolveActiveListId(emptyList(), selectedId = "A", lastId = "A", defaultId = "A"))
    }

    @Test
    fun `aisles follow store order, unknown next, no aisle last`() {
        val sorted = sortAisleNames(
            names = listOf("", "Getränke", "Kühlregal", "Obst"),
            aisleSortMap = mapOf("Obst" to 0, "Kühlregal" to 1),
        )
        assertEquals(listOf("Obst", "Kühlregal", "Getränke", ""), sorted)
    }
}
