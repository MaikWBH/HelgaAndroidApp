package com.helga.android.wearprotocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearProtocolTest {

    private val milk = WearItem("i1", "Milch", 1.0, "l", checked = false)
    private val cheese = WearItem("i2", "Käse", 200.0, "g", checked = true)
    private val apple = WearItem("i3", "Äpfel", 6.0, "Stk", checked = false)

    private val snapshot = WearSnapshot(
        listId = "L1",
        listName = "Wocheneinkauf",
        aisles = listOf(
            WearAisle("Kühlregal", listOf(milk, cheese)),
            WearAisle("", listOf(apple)),
        ),
    )

    @Test
    fun `snapshot roundtrip keeps order and values`() {
        val decoded = WearCodec.decodeSnapshot(WearCodec.encodeSnapshot(snapshot))
        assertEquals(snapshot, decoded)
    }

    @Test
    fun `broken snapshot json decodes to null`() {
        assertNull(WearCodec.decodeSnapshot("{not json"))
        assertNull(WearCodec.decodeSnapshot("""{"listName":"x"}"""))
    }

    @Test
    fun `set checked action roundtrip`() {
        val action = WearAction.SetChecked("a1", 1_000L, "i1", checked = true)
        assertEquals(action, WearCodec.decodeAction(WearCodec.encodeAction(action)))
    }

    @Test
    fun `delete action roundtrip`() {
        val action = WearAction.DeleteItems("a2", 2_000L, listOf("i1", "i2"))
        assertEquals(action, WearCodec.decodeAction(WearCodec.encodeAction(action)))
    }

    @Test
    fun `unknown action type decodes to null`() {
        assertNull(WearCodec.decodeAction("""{"actionId":"a","createdAt":1,"type":"explode"}"""))
    }

    @Test
    fun `pending actions are applied in createdAt order`() {
        val uncheck = WearAction.SetChecked("a2", 2_000L, "i1", checked = false)
        val check = WearAction.SetChecked("a1", 1_000L, "i1", checked = true)
        val result = snapshot.withPending(listOf(uncheck, check))
        assertEquals(false, result.aisles[0].items[0].checked)
    }

    @Test
    fun `pending delete removes items and empty aisles`() {
        val delete = WearAction.DeleteItems("a1", 1_000L, listOf("i3"))
        val result = snapshot.withPending(listOf(delete))
        assertEquals(listOf("Kühlregal"), result.aisles.map { it.name })
    }

    @Test
    fun `no pending actions returns same snapshot`() {
        assertEquals(snapshot, snapshot.withPending(emptyList()))
    }
}
