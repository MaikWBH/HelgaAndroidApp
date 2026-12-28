package com.helga.android

import com.helga.android.data.local.UnifyMigration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection

/**
 * Zusammenführung der App-Linien auf Schema 40 (echte SQLite auf der JVM). „archiv“ = Bon-Archiv und
 * Gang-Kategorien, „woche“ = Wochenplan-Schlösser und angehängte Tage; beide haben 37 bis 39 verschieden vergeben.
 */
class UnifyMigrationTest {

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.scalar(sql: String): Any? =
        createStatement().use { st -> st.executeQuery(sql).use { rs -> if (rs.next()) rs.getObject(1) else null } }

    private fun Connection.migrate(from: Int) =
        RoomMigrationHarness.run(this, UnifyMigration.all.single { it.startVersion == from })

    /** Zeile mit allen Pflichtspalten: Unbenannte Spalten ohne Vorgabewert bekommen '' bzw. 0. */
    private fun Connection.insert(table: String, vararg values: Pair<String, Any>) {
        val given = values.toMap()
        val columns = mutableMapOf<String, Any>()
        createStatement().use { st ->
            st.executeQuery("PRAGMA table_info(`$table`)").use { rs ->
                while (rs.next()) {
                    val name = rs.getString("name")
                    val default: Any = if (rs.getString("type") == "TEXT") "" else 0
                    columns[name] = given[name] ?: default
                }
            }
        }
        assertTrue("unbekannte Spalten in $table: ${given.keys - columns.keys}", columns.keys.containsAll(given.keys))
        exec(
            "INSERT INTO $table (${columns.keys.joinToString()}) VALUES (" +
                columns.values.joinToString { if (it is String) "'$it'" else it.toString() } + ")"
        )
    }

    private fun withDatabase(create: (Connection) -> Unit, block: (Connection) -> Unit) =
        RoomMigrationHarness.open().use { conn ->
            create(conn)
            block(conn)
        }

    @Test
    fun `every known start ends in schema 40`() {
        val starts: Map<String, Pair<Int, (Connection) -> Unit>> = mapOf(
            "36" to (36 to { c -> RoomMigrationHarness.createFromSchema(c, 36) }),
            "archiv-37" to (37 to { c -> RoomMigrationHarness.createFromResource(c, "archiv-37") }),
            "archiv-38" to (38 to { c -> RoomMigrationHarness.createFromResource(c, "archiv-38") }),
            "woche-37" to (37 to { c -> RoomMigrationHarness.createFromResource(c, "woche-37") }),
            "woche-38" to (38 to { c -> RoomMigrationHarness.createFromResource(c, "woche-38") }),
            "woche-39" to (39 to { c -> RoomMigrationHarness.createFromResource(c, "woche-39") }),
            // Frühere APKs dieses Branches: Schloss schon in 37, angehängte Tage schon in 38
            "zwischenstand-37" to (37 to { c -> RoomMigrationHarness.createFromResource(c, "woche-38") }),
            "zwischenstand-38" to (38 to { c -> RoomMigrationHarness.createFromResource(c, "woche-39") }),
        )
        starts.forEach { (name, start) ->
            withDatabase(start.second) { conn ->
                try {
                    conn.migrate(start.first)
                    RoomMigrationHarness.assertMatchesSchema(conn, UnifyMigration.TARGET)
                } catch (e: Throwable) {
                    throw AssertionError("Start $name: ${e.message}", e)
                }
            }
        }
    }

    @Test
    fun `receipts from 36 get their purchase day and upload flag, deleted ones disappear`() =
        withDatabase({ RoomMigrationHarness.createFromSchema(it, 36) }) { conn ->
            conn.insert("receipts", "id" to "A", "purchaseDate" to 1_794_268_800_000L, "localImageUri" to "file:///a.jpg")
            conn.insert("receipts", "id" to "B", "deleted" to 1, "dirty" to 1)
            conn.insert("receipt_items", "id" to "ib", "receiptId" to "B")
            conn.insert("receipts", "id" to "C", "imagePath" to "server.jpg")
            conn.insert("receipt_items", "id" to "ic", "receiptId" to "C")

            conn.migrate(36)

            assertEquals("2026-11-10", conn.scalar("SELECT purchaseDay FROM receipts WHERE id = 'A'"))
            assertEquals(1, conn.scalar("SELECT pendingUpload FROM receipts WHERE id = 'A'"))
            assertEquals("none", conn.scalar("SELECT parseStatus FROM receipts WHERE id = 'A'"))
            assertEquals(0, conn.scalar("SELECT pendingUpload FROM receipts WHERE id = 'C'"))
            assertEquals("", conn.scalar("SELECT purchaseDay FROM receipts WHERE id = 'C'"))
            assertEquals(0, conn.scalar("SELECT COUNT(*) FROM receipts WHERE id = 'B'"))
            assertEquals(0, conn.scalar("SELECT COUNT(*) FROM receipt_items WHERE id = 'ib'"))
            assertEquals(1.0, conn.scalar("SELECT confidence FROM receipt_items WHERE id = 'ic'"))
        }

    @Test
    fun `receipts of the installed archive app stay exactly as they are`() =
        withDatabase({ RoomMigrationHarness.createFromResource(it, "archiv-38") }) { conn ->
            conn.insert(
                "receipts", "id" to "A", "purchaseDate" to 1_794_268_800_000L, "purchaseDay" to "2026-11-09",
                "localImageUri" to "file:///a.jpg", "pendingUpload" to 0, "parseStatus" to "queued",
            )
            conn.insert("receipts", "id" to "B", "deleted" to 1, "dirty" to 1)
            conn.insert("store_aisles", "id" to "g", "aisleName" to "Fisch", "categoryKey" to "")

            conn.migrate(38)

            assertEquals("2026-11-09", conn.scalar("SELECT purchaseDay FROM receipts WHERE id = 'A'"))
            assertEquals(0, conn.scalar("SELECT pendingUpload FROM receipts WHERE id = 'A'"))
            assertEquals("queued", conn.scalar("SELECT parseStatus FROM receipts WHERE id = 'A'"))
            assertEquals(1, conn.scalar("SELECT COUNT(*) FROM receipts WHERE id = 'B'"))
            // Bewusst entfernte Kategorie kommt nicht zurück
            assertEquals("", conn.scalar("SELECT categoryKey FROM store_aisles WHERE id = 'g'"))
        }

    @Test
    fun `default aisles get their category without becoming dirty`() =
        withDatabase({ RoomMigrationHarness.createFromResource(it, "woche-39") }) { conn ->
            listOf("a1" to "Obst & Gemüse", "a2" to "Drogerie & Haushalt", "a3" to "Kasse").forEach { (id, name) ->
                conn.insert("store_aisles", "id" to id, "storeId" to "s1", "aisleName" to name)
            }

            conn.migrate(39)

            assertEquals("obst_gemuese", conn.scalar("SELECT categoryKey FROM store_aisles WHERE id = 'a1'"))
            assertEquals("drogerie", conn.scalar("SELECT categoryKey FROM store_aisles WHERE id = 'a2'"))
            assertEquals("", conn.scalar("SELECT categoryKey FROM store_aisles WHERE id = 'a3'"))
            assertEquals(0, conn.scalar("SELECT COUNT(*) FROM store_aisles WHERE dirty = 1"))
        }

    @Test
    fun `locked days pass their lock to the recipes and duplicate days are merged`() =
        withDatabase({ RoomMigrationHarness.createFromResource(it, "archiv-38") }) { conn ->
            conn.insert("weekplan_days", "id" to "d1", "planDate" to "2026-12-07", "isLocked" to 1)
            conn.insert("weekplan_days", "id" to "d2", "planDate" to "2026-12-08")
            conn.insert("weekplan_days", "id" to "d3", "planDate" to "2026-12-08")
            conn.insert("weekplan_recipes", "id" to "r1", "weekplanDayId" to "d1", "recipeId" to "x")
            conn.insert("weekplan_recipes", "id" to "r3", "weekplanDayId" to "d3", "recipeId" to "y")

            conn.migrate(38)

            assertEquals(1, conn.scalar("SELECT isLocked FROM weekplan_recipes WHERE id = 'r1'"))
            assertEquals(0, conn.scalar("SELECT isLocked FROM weekplan_days WHERE id = 'd1'"))
            assertEquals("d2", conn.scalar("SELECT weekplanDayId FROM weekplan_recipes WHERE id = 'r3'"))
            assertEquals(0, conn.scalar("SELECT isLocked FROM weekplan_recipes WHERE id = 'r3'"))
            assertEquals(1, conn.scalar("SELECT deleted FROM weekplan_days WHERE id = 'd3'"))
        }

    @Test
    fun `locks and appended days of the week app survive`() =
        withDatabase({ RoomMigrationHarness.createFromResource(it, "woche-39") }) { conn ->
            conn.insert(
                "weekplan_days", "id" to "d1", "planDate" to "2026-12-14", "appendedToWeek" to "2026-12-07",
                "isLocked" to 1,
            )
            conn.insert("weekplan_recipes", "id" to "r1", "weekplanDayId" to "d1", "recipeId" to "x", "isLocked" to 0)

            conn.migrate(39)

            assertEquals("2026-12-07", conn.scalar("SELECT appendedToWeek FROM weekplan_days WHERE id = 'd1'"))
            assertEquals(0, conn.scalar("SELECT isLocked FROM weekplan_recipes WHERE id = 'r1'"))
        }
}
