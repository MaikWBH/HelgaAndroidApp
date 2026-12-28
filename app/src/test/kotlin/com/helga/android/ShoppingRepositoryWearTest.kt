package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.repository.ShoppingRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingRepositoryWearTest {

    private val dao = mockk<ShoppingDao>(relaxed = true)
    private val repository = ShoppingRepository(
        dao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

    private fun item(id: String, updatedAt: Long, checked: Int = 0, deleted: Int = 0) =
        ShoppingItemEntity(id = id, listId = "L1", name = id, isChecked = checked, updatedAt = updatedAt, deleted = deleted)

    @Test
    fun `newer watch check is applied with watch timestamp`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 100L)
        val saved = slot<ShoppingItemEntity>()
        coEvery { dao.upsertItem(capture(saved)) } returns Unit

        assertTrue(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        assertEquals(1, saved.captured.isChecked)
        assertEquals(200L, saved.captured.updatedAt)
        assertEquals(1, saved.captured.dirty)
    }

    @Test
    fun `older watch check is ignored`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 300L)
        assertFalse(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }

    @Test
    fun `unchanged state is not written`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 100L, checked = 1)
        assertFalse(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }

    @Test
    fun `watch delete skips items changed later on phone`() = runTest {
        coEvery { dao.findItemById("old") } returns item("old", updatedAt = 100L, checked = 1)
        coEvery { dao.findItemById("new") } returns item("new", updatedAt = 900L, checked = 1)
        coEvery { dao.findItemById("gone") } returns null
        val saved = slot<List<ShoppingItemEntity>>()
        coEvery { dao.upsertItems(capture(saved)) } returns Unit

        assertEquals(1, repository.applyWearDelete(listOf("old", "new", "gone"), changedAt = 500L))
        assertEquals(listOf("old"), saved.captured.map { it.id })
        assertEquals(1, saved.captured.single().deleted)
        assertEquals(500L, saved.captured.single().updatedAt)
    }
}
