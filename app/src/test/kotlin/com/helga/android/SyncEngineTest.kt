package com.helga.android

import androidx.room.withTransaction
import com.helga.android.data.local.AppDatabase
import com.helga.android.data.local.dao.MonthlyBudgetDao
import com.helga.android.data.local.dao.OffProductDao
import com.helga.android.data.local.dao.QuickEmojiDao
import com.helga.android.data.local.dao.ReceiptDao
import com.helga.android.data.local.dao.ReceiptLocalFields
import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.local.dao.RecipeFeedbackDao
import com.helga.android.data.local.dao.RecipeHistoryDao
import com.helga.android.data.local.dao.RecipeLocalFields
import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.dao.StoreDao
import com.helga.android.data.local.dao.SyncDao
import com.helga.android.data.local.dao.TimestampRow
import com.helga.android.data.local.dao.WeekplanConstraintsDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.dao.WeekplanSettingsDao
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.remote.SyncApi
import com.helga.android.data.remote.SyncApiFactory
import com.helga.android.data.remote.dto.ReceiptDto
import com.helga.android.data.remote.dto.ReceiptItemDto
import com.helga.android.data.remote.dto.RecipeDto
import com.helga.android.data.remote.dto.RecipeFeedbackDto
import com.helga.android.data.remote.dto.SyncPullResponse
import com.helga.android.data.remote.dto.SyncPushRequest
import com.helga.android.data.remote.dto.WeekplanDayDto
import com.helga.android.data.remote.dto.WeekplanRecipeDto
import com.helga.android.data.sync.SyncEngine
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * Tests für Konfliktfälle im SyncEngine (sync A2): gleicher Zeitstempel (Ergänzung zu
 * [SyncLwwTest], das die LWW-Formel isoliert testet), Teilfehler beim Push (Server lehnt
 * einzelne Records ab, akzeptiert andere), Abbruch mitten im Sync (Push schlägt fehl, nachdem
 * der Pull schon angewendet wurde).
 *
 * Anders als bei den zuvor nachgezogenen Tests (wochenplan A5, statistik A1, ...) lässt sich
 * hier keine reine Formel extrahieren — die drei Fälle sind Eigenschaften der Ablaufsteuerung
 * in [SyncEngine.runFullSync] selbst (Reihenfolge Pull→Push→Cursor speichern, was bei einem
 * Fehler dazwischen bereits committet ist). Deshalb mit MockK direkt gegen die echte Klasse statt
 * gegen eine weitere Kopie der Formel. `database.withTransaction {}` (Room-KTX-Extension) wird
 * über [mockkStatic] auf die von Kotlin generierte Multifile-Facade-Klasse `RoomDatabaseKt`
 * gemockt, damit der Transaktions-Block ohne echte Room-Instanz einfach direkt ausgeführt wird.
 */
class SyncEngineTest {

    private val database = mockk<AppDatabase>()
    private val recipeDao = mockk<RecipeDao>(relaxed = true)
    private val syncDao = mockk<SyncDao>(relaxed = true)
    private val shoppingDao = mockk<ShoppingDao>(relaxed = true)
    private val storeDao = mockk<StoreDao>(relaxed = true)
    private val quickEmojiDao = mockk<QuickEmojiDao>(relaxed = true)
    private val weekplanDao = mockk<WeekplanDao>(relaxed = true)
    private val weekplanSettingsDao = mockk<WeekplanSettingsDao>(relaxed = true)
    private val weekplanConstraintsDao = mockk<WeekplanConstraintsDao>(relaxed = true)
    private val recipeHistoryDao = mockk<RecipeHistoryDao>(relaxed = true)
    private val recipeFeedbackDao = mockk<RecipeFeedbackDao>(relaxed = true)
    private val receiptDao = mockk<ReceiptDao>(relaxed = true)
    private val monthlyBudgetDao = mockk<MonthlyBudgetDao>(relaxed = true)
    private val offProductDao = mockk<OffProductDao>(relaxed = true)
    private val apiFactory = mockk<SyncApiFactory>()
    private val preferences = mockk<AppPreferences>(relaxed = true)
    private val api = mockk<SyncApi>()

    private lateinit var engine: SyncEngine

    @Before
    fun setUp() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction<Any?>(any()) } coAnswers {
            val block = secondArg<suspend () -> Any?>()
            block()
        }
        coEvery { apiFactory.api() } returns api
        coEvery { preferences.ensureSyncProtocol() } just Runs
        coEvery { preferences.currentLastSyncTs() } returns 0L

        engine = SyncEngine(
            database, recipeDao, syncDao, shoppingDao, storeDao, quickEmojiDao,
            weekplanDao, weekplanSettingsDao, weekplanConstraintsDao,
            recipeHistoryDao, recipeFeedbackDao, receiptDao, monthlyBudgetDao,
            offProductDao, apiFactory, preferences,
        )
    }

    @After
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Test
    fun `equal timestamp keeps the local record, server version is not applied`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 100L))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipes = listOf(RecipeDto(id = "r1", updatedAt = 100L, name = "Server-Version")),
        )
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify(exactly = 0) { recipeDao.upsertRecipes(any()) }
    }

    @Test
    fun `server record strictly newer than local is applied`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 100L))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipes = listOf(RecipeDto(id = "r1", updatedAt = 200L, name = "Server-Version")),
        )
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify {
            recipeDao.upsertRecipes(match { it.size == 1 && it[0].id == "r1" && it[0].name == "Server-Version" })
        }
    }

    @Test
    fun `partial push failure - accepted record's dirty flag is cleared, rejected record is overwritten instead`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns emptyList()
        coEvery { recipeDao.dirtyRecipes() } returns listOf(
            RecipeEntity(id = "accepted", name = "Mine", updatedAt = 100L, dirty = 1),
            RecipeEntity(id = "rejected", name = "Meine veraltete Version", updatedAt = 100L, dirty = 1),
        )
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 0L)
        // Der Server akzeptiert "accepted" (kommt nicht in der Antwort zurück) und lehnt
        // "rejected" ab, weil er zwischenzeitlich eine neuere Version hat.
        coEvery { api.push(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipes = listOf(RecipeDto(id = "rejected", updatedAt = 999L, name = "Server-Version")),
        )

        engine.runFullSync()

        coVerify { recipeDao.clearRecipeDirty(listOf("accepted")) }
        coVerify(exactly = 0) { recipeDao.clearRecipeDirty(match { "rejected" in it }) }
        coVerify {
            recipeDao.upsertRecipes(match { it.any { r -> r.id == "rejected" && r.name == "Server-Version" } })
        }
    }

    @Test
    fun `nothing dirty - no push and the cursor is the pull number`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify(exactly = 0) { api.push(any()) }
        coVerify { preferences.saveLastSyncTs(500L) }
    }

    @Test
    fun `foreign commit between pull and push - cursor stays at the pull number`() = runTest {
        coEvery { recipeDao.dirtyRecipes() } returns listOf(RecipeEntity(id = "local", updatedAt = 50L, dirty = 1))
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L)
        // 501 hat ein anderes Gerät bekommen, dieser Push bekommt 502.
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 502L)

        engine.runFullSync()

        coVerify { preferences.saveLastSyncTs(500L) }
        coVerify(exactly = 0) { preferences.saveLastSyncTs(502L) }
    }

    @Test
    fun `push right after the pull - cursor moves to the push number`() = runTest {
        coEvery { recipeDao.dirtyRecipes() } returns listOf(RecipeEntity(id = "local", updatedAt = 50L, dirty = 1))
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L)
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 501L)

        engine.runFullSync()

        coVerify { preferences.saveLastSyncTs(501L) }
    }

    @Test
    fun `aborted sync - the already-pulled data is kept but the cursor does not advance`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns emptyList()
        // Ohne lokale Änderung gäbe es keinen Push (sync A6), also auch keinen Abbruch.
        coEvery { recipeDao.dirtyRecipes() } returns listOf(RecipeEntity(id = "local", updatedAt = 50L, dirty = 1))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipes = listOf(RecipeDto(id = "r1", updatedAt = 100L, name = "Vom Server")),
        )
        coEvery { api.push(any()) } throws IOException("Verbindung verloren")

        var thrown: Throwable? = null
        try {
            engine.runFullSync()
        } catch (e: IOException) {
            thrown = e
        }
        assertNotNull("runFullSync() sollte den Push-Fehler nicht verschlucken", thrown)

        // Der Pull wurde trotzdem schon übernommen ...
        coVerify { recipeDao.upsertRecipes(match { it.any { r -> r.id == "r1" } }) }
        // ... aber der Sync-Cursor rückt nicht vor, sonst würde der nächste Versuch denselben
        // Pull-Stand nie wieder anfragen und der fehlgeschlagene Push wäre verloren.
        coVerify(exactly = 0) { preferences.saveLastSyncTs(any()) }
    }

    @Test
    fun `recipeFeedback respects LWW like every other entity - a stale server record does not clobber a newer local one`() = runTest {
        // rezepte A4: recipeHistory/recipeFeedback filterten früher nur "dto.updatedAt > 0" statt
        // wie jede andere Entity über syncDao.feedbackTimestamps() gegen den lokalen Stand zu
        // vergleichen — ein älterer Server-Datensatz hätte eine bereits neuere, noch nicht
        // gepushte lokale Änderung stillschweigend überschrieben (inkl. Verlust des
        // dirty-Flags). Jetzt vereinheitlicht auf dasselbe filterServerWins()-Muster wie alle
        // anderen Tabellen.
        coEvery { syncDao.feedbackTimestamps() } returns listOf(TimestampRow("f1", 200L))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipeFeedback = listOf(RecipeFeedbackDto(id = "f1", recipeId = "r1", liked = -1, updatedAt = 100L)),
        )
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify(exactly = 0) { recipeFeedbackDao.upsertAll(any()) }
    }

    @Test
    fun `recipeFeedback still applies a genuinely newer server record`() = runTest {
        coEvery { syncDao.feedbackTimestamps() } returns listOf(TimestampRow("f1", 100L))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            recipeFeedback = listOf(RecipeFeedbackDto(id = "f1", recipeId = "r1", liked = 1, updatedAt = 200L)),
        )
        coEvery { api.push(any()) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify {
            recipeFeedbackDao.upsertAll(match { it.size == 1 && it[0].id == "f1" && it[0].liked == 1 })
        }
    }

    @Test
    fun `recipe lock travels both ways through sync`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            weekplanRecipes = listOf(
                WeekplanRecipeDto(id = "w1", weekplanDayId = "d1", recipeId = "r1", isLocked = 1, updatedAt = 200L),
            ),
        )
        coEvery { weekplanDao.dirtyWeekplanRecipes() } returns listOf(
            WeekplanRecipeEntity(id = "w2", weekplanDayId = "d1", recipeId = "r2", isLocked = 1, updatedAt = 300L, dirty = 1),
        )
        val pushed = slot<SyncPushRequest>()
        coEvery { api.push(capture(pushed)) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify { weekplanDao.upsertWeekplanRecipes(match { it.single().isLocked == 1 }) }
        assertEquals(1, pushed.captured.weekplanRecipes.single().isLocked)
    }

    @Test
    fun `appended week travels both ways through sync`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            weekplanDays = listOf(
                WeekplanDayDto(id = "d1", planDate = "2026-12-14", appendedToWeek = "2026-12-07", updatedAt = 200L),
            ),
        )
        coEvery { weekplanDao.dirtyDays() } returns listOf(
            WeekplanDayEntity(id = "d2", planDate = "2026-12-15", appendedToWeek = "2026-12-07", updatedAt = 300L, dirty = 1),
        )
        val pushed = slot<SyncPushRequest>()
        coEvery { api.push(capture(pushed)) } returns SyncPullResponse(serverTs = 500L)

        engine.runFullSync()

        coVerify { weekplanDao.upsertDays(match { it.single().appendedToWeek == "2026-12-07" }) }
        assertEquals("2026-12-07", pushed.captured.weekplanDays.single().appendedToWeek)
    }

    // --- sync A9: Favorit und Notizen ---

    private fun pullWithRecipe(recipe: RecipeDto, features: List<String>) = SyncPullResponse(
        serverTs = 500L,
        features = features,
        recipes = listOf(recipe),
    )

    @Test
    fun `first sync with a capable server unites favorites and marks them for upload`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 100L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 1, "", ""))
        coEvery { api.pull(any()) } returns pullWithRecipe(
            RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0, personalNotes = ""),
            features = listOf("recipe_extras"),
        )

        engine.runFullSync()

        coVerify { recipeDao.upsertRecipes(match { it.single().isFavorite == 1 }) }
        coVerify { recipeDao.markFavoritesAndNotesDirty(any()) }
        coVerifyOrder {
            preferences.saveLastSyncTs(any())
            preferences.markRecipeExtrasMerged()
        }
    }

    @Test
    fun `server without recipe extras neither unites nor marks the merge as done`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 100L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 1, "", ""))
        coEvery { api.pull(any()) } returns pullWithRecipe(RecipeDto(id = "r1", updatedAt = 200L), features = emptyList())

        engine.runFullSync()

        coVerify { recipeDao.upsertRecipes(match { it.single().isFavorite == 1 }) }
        coVerify(exactly = 0) { recipeDao.markFavoritesAndNotesDirty(any()) }
        coVerify(exactly = 0) { preferences.markRecipeExtrasMerged() }
    }

    @Test
    fun `after the merge server favorites win normally`() = runTest {
        coEvery { preferences.recipeExtrasMerged() } returns true
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 100L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 1, "", ""))
        coEvery { api.pull(any()) } returns pullWithRecipe(
            RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0, personalNotes = ""),
            features = listOf("recipe_extras"),
        )

        engine.runFullSync()

        coVerify { recipeDao.upsertRecipes(match { it.single().isFavorite == 0 }) }
        coVerify(exactly = 0) { recipeDao.markFavoritesAndNotesDirty(any()) }
    }

    // Abschluss-Review C1: Server zuerst aktualisiert, Handy B noch mit der alten App. Die alte App
    // hat Favorit und Notizen beim Abholen geleert, der Zeitstempel ist aber gleich dem des Servers.
    @Test
    fun `first merge also unites a recipe whose local timestamp equals the server's`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 200L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 0, "", ""))
        coEvery { api.pull(any()) } returns pullWithRecipe(
            RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 1, personalNotes = "A"),
            features = listOf("recipe_extras"),
        )

        engine.runFullSync()

        coVerify {
            recipeDao.upsertRecipes(match {
                val r = it.single()
                r.isFavorite == 1 && r.personalNotes == "A" && r.dirty == 0
            })
        }
    }

    // Abschluss-Review C1: lokal neuer (offline bearbeitet) – die Fassung des Servers gilt nicht,
    // aber Favorit und Notizen des Servers dürfen beim Hochladen nicht verloren gehen.
    @Test
    fun `first merge adds server favorite and notes to a locally newer recipe`() = runTest {
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 300L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 0, "B", ""))
        coEvery { api.pull(any()) } returns pullWithRecipe(
            RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 1, personalNotes = "A"),
            features = listOf("recipe_extras"),
        )

        engine.runFullSync()

        coVerify(exactly = 0) { recipeDao.upsertRecipes(any()) }
        coVerify { recipeDao.uniteFavoriteAndNotes("r1", 1, "A\n\nB") }
    }

    // Abschluss-Review C1: Ein anderes Gerät war schneller (oder seine Uhr geht vor). Die Vereinigung
    // muss beim nächsten Abgleich hoch – mit einem Zeitstempel, der den des Servers schlägt.
    @Test
    fun `united values that lost a push conflict stay marked for the next upload`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L, features = listOf("recipe_extras"))
        coEvery { recipeDao.dirtyRecipes() } returns listOf(
            RecipeEntity(id = "r1", updatedAt = 1_000L, isFavorite = 1, personalNotes = "B", dirty = 1),
        )
        coEvery { syncDao.recipeTimestamps() } returns listOf(TimestampRow("r1", 1_000L))
        coEvery { syncDao.recipeLocalFields(any()) } returns listOf(RecipeLocalFields("r1", 1, "B", ""))
        coEvery { api.push(any()) } returns SyncPullResponse(
            serverTs = 501L,
            recipes = listOf(RecipeDto(id = "r1", updatedAt = 2_000L, isFavorite = 0, personalNotes = "A")),
        )

        engine.runFullSync()

        coVerify {
            recipeDao.upsertRecipes(match {
                val r = it.single()
                r.isFavorite == 1 && r.personalNotes == "A\n\nB" && r.dirty == 1 && r.updatedAt > 2_000L
            })
        }
    }

    // Abschluss-Review I3: Der Bon ist auf diesem Handy schon endgültig aufgeräumt (sync A8), eine
    // seiner Positionen kommt später noch einmal vom Server. Sie verletzte den Fremdschlüssel, die
    // Transaktion schlüge fehl – bei jedem weiteren Abgleich wieder.
    @Test
    fun `a receipt item whose receipt is gone is skipped instead of breaking the sync`() = runTest {
        coEvery { syncDao.receiptTimestamps() } returns listOf(TimestampRow("b1", 100L))
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            receiptItems = listOf(
                ReceiptItemDto(id = "i1", receiptId = "b1", updatedAt = 200L),
                ReceiptItemDto(id = "i9", receiptId = "b9", updatedAt = 200L),
            ),
        )

        engine.runFullSync()

        coVerify { receiptDao.upsertItems(match { items -> items.map { it.id } == listOf("i1") }) }
    }

    @Test
    fun `a receipt item arriving together with its receipt is kept`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(
            serverTs = 500L,
            receipts = listOf(ReceiptDto(id = "b2", updatedAt = 200L)),
            receiptItems = listOf(ReceiptItemDto(id = "i2", receiptId = "b2", updatedAt = 200L)),
        )

        engine.runFullSync()

        coVerify { receiptDao.upsertItems(match { items -> items.map { it.id } == listOf("i2") }) }
    }

    @Test
    fun `a server receipt keeps the local image and source`() = runTest {
        coEvery { syncDao.receiptTimestamps() } returns listOf(TimestampRow("b1", 100L))
        coEvery { syncDao.receiptLocalFields(any()) } returns listOf(ReceiptLocalFields("b1", "/files/receipts/b1.jpg", "ai"))
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L, receipts = listOf(ReceiptDto(id = "b1", updatedAt = 200L)))

        engine.runFullSync()

        coVerify {
            receiptDao.upsertReceipts(match { it.single().localImageUri == "/files/receipts/b1.jpg" && it.single().source == "ai" })
        }
    }

    @Test
    fun `local fields are read in blocks of at most 500 ids`() = runTest {
        // SQLite erlaubt auf API 26 höchstens 999 Variablen pro Abfrage.
        val recipes = (1..501).map { RecipeDto(id = "r$it", updatedAt = 200L) }
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L, recipes = recipes)

        engine.runFullSync()

        coVerify(exactly = 1) { syncDao.recipeLocalFields(match { it.size == 500 }) }
        coVerify(exactly = 1) { syncDao.recipeLocalFields(match { it.size == 1 }) }
    }

    // --- sync A6: Zeitstempel nur für Tabellen, die der Server geschickt hat ---

    @Test
    fun `timestamps are only read for tables the server sent`() = runTest {
        coEvery { api.pull(any()) } returns SyncPullResponse(serverTs = 500L, recipes = listOf(RecipeDto(id = "r1", updatedAt = 200L)))

        engine.runFullSync()

        coVerify(exactly = 1) { syncDao.recipeTimestamps() }
        coVerify(exactly = 0) { syncDao.shoppingItemTimestamps() }
        coVerify(exactly = 0) { syncDao.weekplanDayTimestamps() }
    }
}
