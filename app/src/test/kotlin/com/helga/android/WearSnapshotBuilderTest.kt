package com.helga.android

import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.wear.buildWearSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearSnapshotBuilderTest {

    private val list = ShoppingListEntity(id = "L1", name = "Wocheneinkauf")

    private fun item(id: String, aisle: String, checked: Int = 0, deleted: Int = 0) =
        ShoppingItemEntity(id = id, listId = "L1", name = id, aisle = aisle, isChecked = checked, deleted = deleted)

    @Test
    fun `no list gives null`() {
        assertNull(buildWearSnapshot(null, emptyList(), emptyMap()))
    }

    @Test
    fun `aisles sorted by store order and items keep dao order`() {
        val snapshot = requireNotNull(buildWearSnapshot(
            list = list,
            items = listOf(item("k1", "Kühlregal"), item("o1", "Obst"), item("k2", "Kühlregal", checked = 1), item("x", "")),
            aisleSortMap = mapOf("Obst" to 0, "Kühlregal" to 1),
        ))
        assertEquals(listOf("Obst", "Kühlregal", ""), snapshot.aisles.map { it.name })
        assertEquals(listOf("k1", "k2"), snapshot.aisles[1].items.map { it.id })
        assertEquals(true, snapshot.aisles[1].items[1].checked)
    }

    @Test
    fun `deleted items are left out`() {
        val snapshot = requireNotNull(buildWearSnapshot(list, listOf(item("a", "Obst", deleted = 1)), emptyMap()))
        assertEquals(emptyList<Any>(), snapshot.aisles)
    }
}
