package com.helga.android.wear

import com.helga.android.wearprotocol.WearAisle
import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearListLogicTest {

    private fun item(id: String, checked: Boolean = false) = WearItem(id, id, 1.0, "", checked)

    private val snapshot = WearSnapshot(
        listId = "L1",
        listName = "Wocheneinkauf",
        aisles = listOf(
            WearAisle("Obst", listOf(item("o1"), item("o2", checked = true))),
            WearAisle("Kühlregal", listOf(item("k1"), item("k2"))),
        ),
    )

    @Test
    fun `aisle ui counts open items and expanded state`() {
        val ui = buildAisleUi(snapshot, expanded = setOf("Kühlregal"))
        assertEquals(listOf(1, 2), ui.map { it.openCount })
        assertEquals(listOf(false, true), ui.map { it.expanded })
    }

    @Test
    fun `open count and checked ids`() {
        assertEquals(3, snapshot.openCount())
        assertEquals(listOf("o2"), snapshot.checkedItemIds())
    }

    @Test
    fun `checking last open item completes aisle`() {
        assertEquals("Obst", snapshot.aisleCompletedBy("o1"))
    }

    @Test
    fun `checking one of several open items does not complete aisle`() {
        assertNull(snapshot.aisleCompletedBy("k1"))
    }

    @Test
    fun `already checked or unknown item completes nothing`() {
        assertNull(snapshot.aisleCompletedBy("o2"))
        assertNull(snapshot.aisleCompletedBy("nope"))
    }

    @Test
    fun `toggle all collapses when any is open, else expands all`() {
        val names = listOf("Obst", "Kühlregal")
        assertEquals(emptySet<String>(), toggleAllExpanded(names, setOf("Obst")))
        assertEquals(names.toSet(), toggleAllExpanded(names, emptySet()))
    }

    @Test
    fun `quantity formatting`() {
        assertNull(formatQuantity(1.0, ""))
        assertNull(formatQuantity(0.0, "g"))
        assertEquals("500 g", formatQuantity(500.0, "g"))
        assertEquals("2", formatQuantity(2.0, ""))
        assertEquals("0,5 l", formatQuantity(0.5, "l"))
    }
}
