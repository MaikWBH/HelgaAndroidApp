package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.repository.ShoppingRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** „Rückgängig“ nach der Spracheingabe (einkaufsliste A8) löscht nur, was noch da ist. */
class ShoppingRepositoryQuickCaptureTest {

    private val dao = mockk<ShoppingDao>(relaxed = true)
    private val repository = ShoppingRepository(dao, mockk(relaxed = true), mockk(relaxed = true))

    private fun item(id: String, deleted: Int = 0) =
        ShoppingItemEntity(id = id, listId = "L1", name = id, updatedAt = 100L, deleted = deleted)

    @Test
    fun `soft delete by id marks only existing items`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a")
        coEvery { dao.findItemById("b") } returns null
        coEvery { dao.findItemById("c") } returns item("c", deleted = 1)

        repository.softDeleteItemsById(listOf("a", "b", "c"))

        coVerify(exactly = 1) { dao.upsertItem(any()) }
        coVerify { dao.upsertItem(match { it.id == "a" && it.deleted == 1 && it.dirty == 1 && it.updatedAt > 100L }) }
    }
}
