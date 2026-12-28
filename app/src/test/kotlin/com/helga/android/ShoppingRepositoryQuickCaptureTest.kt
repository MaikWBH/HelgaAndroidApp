package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.repository.ShoppingRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** „Rückgängig“ nach der Spracheingabe (einkaufsliste A8) löscht nur, was noch da ist. */
class ShoppingRepositoryQuickCaptureTest {

    private val dao = mockk<ShoppingDao>(relaxed = true)
    private val repository = ShoppingRepository(
        dao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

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

    // Abhaken im Widget (plattform A8)

    @Test
    fun `setChecked ignores deleted items`() = runTest {
        coEvery { dao.findItemById("c") } returns item("c", deleted = 1)
        coEvery { dao.findItemById("b") } returns null

        assertFalse(repository.setChecked("c", true))
        assertFalse(repository.setChecked("b", true))

        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }

    @Test
    fun `setChecked writes the new state with dirty flag`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a")

        assertTrue(repository.setChecked("a", true))

        coVerify { dao.upsertItem(match { it.id == "a" && it.isChecked == 1 && it.dirty == 1 && it.updatedAt > 100L }) }
    }

    @Test
    fun `setChecked twice does nothing the second time`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a").copy(isChecked = 1)

        assertFalse(repository.setChecked("a", true))

        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }
}
