package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.dao.StoreDao
import com.helga.android.data.local.entity.AisleProductEntity
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.StoreAisleEntity
import com.helga.android.data.local.entity.StoreEntity
import com.helga.android.data.repository.ShoppingRepository
import com.helga.android.data.repository.StoreRepository
import com.helga.android.data.shopping.AisleAssigner
import com.helga.android.data.util.AisleProductKey
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Eigene Gänge und das Gedächtnis „Produkt → Gang“ (einkaufsliste A10): Einmal zugewiesen, bekommt das
 * Produkt den Gang beim nächsten Mal von selbst. Echte Repositories über einer Datenbank im Speicher.
 */
class AisleMemoryTest {

    private val stores = mutableMapOf<String, StoreEntity>()
    private val aisles = mutableMapOf<String, StoreAisleEntity>()
    private val learned = mutableMapOf<String, AisleProductEntity>()
    private val items = mutableMapOf<String, ShoppingItemEntity>()

    private val storeDao = mockk<StoreDao>(relaxed = true)
    private val shoppingDao = mockk<ShoppingDao>(relaxed = true)
    private val storeRepository = StoreRepository(storeDao)
    private val repository = ShoppingRepository(
        shoppingDao, storeRepository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        AisleAssigner(storeDao, shoppingDao, mockk(relaxed = true)), mockk(relaxed = true),
    )

    @Before
    fun setUp() {
        every { storeDao.observeStores() } returns flow { emit(stores.values.filter { it.deleted == 0 }) }
        coEvery { storeDao.findActiveStore() } answers { stores.values.firstOrNull { it.isActive == 1 && it.deleted == 0 } }
        coEvery { storeDao.upsertStore(any()) } answers { firstArg<StoreEntity>().let { stores[it.id] = it } }
        coEvery { storeDao.deactivateAllStores(any()) } answers { stores.replaceAll { _, s -> s.copy(isActive = 0) } }
        coEvery { storeDao.activateStore(any(), any()) } answers {
            stores[firstArg()] = stores.getValue(firstArg()).copy(isActive = 1)
        }
        coEvery { storeDao.aislesForStore(any()) } answers {
            aisles.values.filter { it.storeId == firstArg() && it.deleted == 0 }.sortedBy { it.sortOrder }
        }
        coEvery { storeDao.upsertAisle(any()) } answers { firstArg<StoreAisleEntity>().let { aisles[it.id] = it } }
        coEvery { storeDao.upsertAisleProduct(any()) } answers {
            firstArg<AisleProductEntity>().let { learned[it.id] = it }
        }
        coEvery { storeDao.findAisleProductEntry(any(), any()) } answers { latest(firstArg(), secondArg()) }
        coEvery { storeDao.findAisleForProduct(any(), any()) } answers { latest(firstArg(), secondArg())?.aisleName }
        coEvery { storeDao.learnedAisles(any()) } answers {
            learned.values.filter { it.productName == firstArg() && it.deleted == 0 }
                .sortedByDescending { it.updatedAt }.map { it.aisleName }
        }
        coEvery { storeDao.allAisleProducts() } answers {
            learned.values.filter { it.deleted == 0 }.sortedByDescending { it.updatedAt }
        }
        coEvery { shoppingDao.upsertItem(any()) } answers { firstArg<ShoppingItemEntity>().let { items[it.id] = it } }
        coEvery { shoppingDao.findItemById(any()) } answers { items[firstArg()] }
    }

    private fun latest(product: String, store: String) = learned.values
        .filter { it.productName == product && it.storeId == store && it.deleted == 0 }.maxByOrNull { it.updatedAt }

    private suspend fun store(id: String, vararg aisleNames: String, active: Boolean = false) {
        stores[id] = StoreEntity(id = id, name = id, isActive = if (active) 1 else 0)
        aisleNames.forEach { storeRepository.addAisle(id, it) }
    }

    /** Schreibt ein Produkt neu auf die Liste und liefert dessen Gang. */
    private suspend fun aisleOf(name: String): String =
        items.getValue(repository.addItem(listId = "L", name = name)).aisle

    @Test
    fun `mappings imported with original spelling are found`() = runTest {
        store("rewe", "Milchprodukte", "Obst & Gemüse", active = true)
        legacy("Buttermilch", "Milchprodukte")
        legacy("Äpfel", "Obst & Gemüse")

        assertEquals("Milchprodukte", aisleOf("Buttermilch"))
        assertEquals("Milchprodukte", aisleOf("2 buttermilch"))
        assertEquals("Obst & Gemüse", aisleOf("äpfel"))
    }

    @Test
    fun `a new assignment wins over the imported one`() = runTest {
        store("rewe", "Milchprodukte", "Kühlregal", active = true)
        legacy("Buttermilch", "Milchprodukte")
        val first = repository.addItem(listId = "L", name = "Buttermilch")
        repository.assignAisle(first, "Kühlregal")

        assertEquals("Kühlregal", aisleOf("Buttermilch"))
    }

    private fun legacy(product: String, aisle: String) {
        learned[product] = AisleProductEntity(id = product, aisleName = aisle, productName = product, storeId = "")
    }

    @Test
    fun `a self-made aisle is remembered for the product`() = runTest {
        store("rewe", active = true)
        val milk = repository.addItem(listId = "L", name = "Milch")
        assertEquals("", items.getValue(milk).aisle)

        assertEquals("Milch-Gang", repository.assignAisle(milk, "Milch-Gang"))

        assertEquals("Milch-Gang", items.getValue(milk).aisle)
        assertEquals(1, items.getValue(milk).dirty)
        assertEquals(listOf("Milch-Gang"), aisles.values.map { it.aisleName })
        // Zwei Wochen später: alter Artikel gelöscht, Milch wieder aufgeschrieben
        items.clear()
        assertEquals("Milch-Gang", aisleOf("Milch"))
        assertTrue(learned.values.all { it.dirty == 1 }) // geht mit dem Sync auf die anderen Handys
    }

    @Test
    fun `other spellings of the product find the same aisle`() = runTest {
        store("rewe", active = true)
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Kühltheke")

        listOf("milch", " Milch ", "2 Milch", "2x Milch", "1 l Milch", "1,5 Liter Milch", "Milch 3,5%", "Milch 1l", "Milch (bio)")
            .forEach { assertEquals(it, "Kühltheke", aisleOf(it)) }
        assertEquals("", aisleOf("Milchreis"))
    }

    @Test
    fun `assigning without any store creates one`() = runTest {
        val milk = repository.addItem(listId = "L", name = "Milch")

        repository.assignAisle(milk, "Milch")

        assertEquals(listOf(StoreRepository.DEFAULT_STORE_NAME), stores.values.map { it.name })
        assertEquals("Milch", aisleOf("Milch"))
    }

    @Test
    fun `an aisle that exists is reused regardless of case`() = runTest {
        store("rewe", "Milch", active = true)
        assertEquals("Milch", repository.assignAisle(repository.addItem(listId = "L", name = "Quark"), " milch "))
        assertEquals(1, aisles.size)
    }

    @Test
    fun `blank aisle names and missing items change nothing`() = runTest {
        store("rewe", active = true)
        val milk = repository.addItem(listId = "L", name = "Milch")
        assertEquals(null, repository.assignAisle(milk, "  "))
        assertEquals(null, repository.assignAisle("weg", "Milch"))
        assertTrue(aisles.isEmpty())
        assertTrue(learned.isEmpty())
    }

    @Test
    fun `the own choice beats the built-in category and the last choice wins`() = runTest {
        store("rewe", "Milchprodukte & Eier", active = true)
        assertEquals("Milchprodukte & Eier", aisleOf("Milch"))
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Hinten links")
        assertEquals("Hinten links", aisleOf("Milch"))
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Milchprodukte & Eier")
        assertEquals("Milchprodukte & Eier", aisleOf("Milch"))
    }

    @Test
    fun `two phones that learned the product use the newer choice`() = runTest {
        store("rewe", "Alt", "Neu", active = true)
        val key = AisleProductKey.normalize("Milch")
        learned["b"] = AisleProductEntity(id = "b", aisleName = "Neu", productName = key, storeId = "rewe", updatedAt = 2)
        learned["a"] = AisleProductEntity(id = "a", aisleName = "Alt", productName = key, storeId = "rewe", updatedAt = 1)
        assertEquals("Neu", aisleOf("Milch"))
    }

    @Test
    fun `another store with the same aisle uses what was learned`() = runTest {
        store("rewe", "Getränkeecke", active = true)
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Getränkeecke")
        store("aldi", "Getränkeecke")
        storeRepository.setActiveStore("aldi")
        assertEquals("Getränkeecke", aisleOf("Milch"))
    }

    @Test
    fun `a deleted aisle is not assigned any more`() = runTest {
        store("rewe", "Milchprodukte & Eier", active = true)
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Hinten")
        storeRepository.deleteAisle(aisles.values.single { it.aisleName == "Hinten" })
        assertEquals("Milchprodukte & Eier", aisleOf("Milch"))
    }

    @Test
    fun `renaming and assigning in one step keeps both and remembers the new name`() = runTest {
        store("rewe", active = true)
        val id = repository.addItem(listId = "L", name = "Mlich")

        repository.updateItem(id, quantity = 2.0, unit = "l", name = "Milch", aisle = "Milch")

        val saved = items.getValue(id)
        assertEquals(listOf("Milch", 2.0, "l", "Milch"), listOf(saved.name, saved.quantity, saved.unit, saved.aisle))
        assertEquals("Milch", aisleOf("Milch"))
        assertEquals("", aisleOf("Mlich"))
    }

    @Test
    fun `correcting a typo finds the remembered aisle`() = runTest {
        store("rewe", active = true)
        repository.assignAisle(repository.addItem(listId = "L", name = "Milch"), "Milch")
        val typo = repository.addItem(listId = "L", name = "Mlich")

        repository.updateItem(typo, quantity = 1.0, unit = "", name = "Milch", aisle = "")

        assertEquals("Milch", items.getValue(typo).aisle)
    }

    @Test
    fun `product key ignores quantities but keeps names with digits apart`() {
        val milk = AisleProductKey.normalize("Milch")
        listOf("2 Milch", "500g Milch", "Milch 500 ml", "3 Packungen Milch").forEach {
            assertEquals(it, milk, AisleProductKey.normalize(it))
        }
        assertEquals("7", AisleProductKey.normalize("7"))
        assertEquals("grünkohl", AisleProductKey.normalize("Grünkohl"))
        assertEquals("gin", AisleProductKey.normalize("Gin"))
    }
}
