package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.repository.ShoppingRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** „Rückgängig“ nach dem Löschen (einkaufsliste A9). */
class ShoppingRepositoryUndoDeleteTest {

    private val dao = mockk<ShoppingDao>(relaxed = true)
    private val repository = ShoppingRepository(
        dao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

    private fun item(id: String, deleted: Int = 0, checked: Int = 0, updatedAt: Long = 1L, dirty: Int = 0) =
        ShoppingItemEntity(id = id, listId = "l1", name = id, isChecked = checked, updatedAt = updatedAt, deleted = deleted, dirty = dirty)

    @Test fun `deleting checked items returns their ids`() = runTest {
        coEvery { dao.checkedItems("l1") } returns listOf(item("a", checked = 1), item("b", checked = 1))
        assertEquals(listOf("a", "b"), repository.deleteCheckedItems("l1"))
        coVerify { dao.upsertItems(match { list -> list.all { it.deleted == 1 && it.dirty == 1 } }) }
    }

    @Test fun `restore revives exactly the given ids`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", deleted = 1)
        coEvery { dao.findItemById("b") } returns item("b", deleted = 0)
        coEvery { dao.findItemById("x") } returns null
        assertEquals(1, repository.restoreItems(listOf("a", "b", "x")))
        coVerify(exactly = 1) { dao.upsertItem(any()) }
    }

    @Test fun `restored items keep their check mark and sync again`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", deleted = 1, checked = 1, updatedAt = 10L, dirty = 0)
        repository.restoreItems(listOf("a"))
        coVerify { dao.upsertItem(match { it.deleted == 0 && it.isChecked == 1 && it.dirty == 1 && it.updatedAt > 10L }) }
    }
}
