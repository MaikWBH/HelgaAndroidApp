package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.repository.ShoppingRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.shopping.ShoppingListViewModel
import com.helga.android.ui.shopping.ShoppingMessage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingUndoDeleteViewModelTest {

    private val repository = mockk<ShoppingRepository>(relaxed = true) {
        every { observeLists() } returns flowOf(listOf(ShoppingListEntity(id = "l1")))
    }
    private val syncScheduler = mockk<SyncScheduler>(relaxed = true)
    private lateinit var viewModel: ShoppingListViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val preferences = mockk<com.helga.android.data.preferences.AppPreferences>(relaxed = true) {
            every { lastShoppingListId } returns flowOf("")
            every { defaultShoppingListId } returns flowOf("")
        }
        viewModel = ShoppingListViewModel(
            repository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), syncScheduler, mockk(relaxed = true), preferences,
            SavedStateHandle(),
        )
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `deleting one item offers undo with its name`() = runTest {
        viewModel.deleteItem(ShoppingItemEntity(id = "a", listId = "l1", name = "Milch"))
        assertEquals(ShoppingMessage.ItemsDeleted(1, "Milch", listOf("a")), viewModel.messages.first())
    }

    @Test fun `deleting checked items offers undo for exactly those`() = runTest {
        viewModel.activeListId.first { it == "l1" }
        coEvery { repository.deleteCheckedItems("l1") } returns listOf("a", "b")
        viewModel.deleteCheckedItems()
        assertEquals(ShoppingMessage.ItemsDeleted(2, null, listOf("a", "b")), viewModel.messages.first())
    }

    @Test fun `undo restores and syncs`() = runTest {
        viewModel.undoDelete(listOf("a", "b"))
        coVerify { repository.restoreItems(listOf("a", "b")) }
        verify { syncScheduler.triggerOneShot() }
    }
}
