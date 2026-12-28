package com.helga.android

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * sync A8: Das Handy entfernt Löschmarker (`deleted = 1`) endgültig, sobald der Server sie hat
 * (`dirty = 0`) und sie älter als die Frist sind. Bewacht wie [SyncCompletenessTest], dass dabei
 * keine Tabelle vergessen wird – reiner Quelltext-Abgleich ohne Android-Runtime.
 */
class TombstonePurgeCompletenessTest {

    private fun projectRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts nicht gefunden – Testumgebung unerwartet")
        }
        return dir
    }

    private val sources get() = File(projectRoot(), "app/src/main/kotlin/com/helga/android")

    private fun syncedTables(): List<String> {
        val databaseSource = File(sources, "data/local/AppDatabase.kt").readText()
        val entitiesBlock = Regex("""entities\s*=\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(databaseSource)?.groupValues?.get(1)
            ?: error("Konnte den entities = [...] Block in AppDatabase.kt nicht finden")
        return Regex("""(\w+Entity)::class""").findAll(entitiesBlock).map { match ->
            val entity = match.groupValues[1]
            val entitySource = File(sources, "data/local/entity/$entity.kt").readText()
            Regex("""tableName\s*=\s*"(\w+)"""").find(entitySource)?.groupValues?.get(1)
                ?: error("Kein tableName in $entity.kt")
        }.toList()
    }

    private fun syncDaoSource() = File(sources, "data/local/dao/SyncDao.kt").readText()

    @Test
    fun `every synced table is purged only when synced and older than the cutoff`() {
        // Reine Server-Caches ohne Löschmarker: Jeder Abruf ersetzt sie ganz.
        val tables = syncedTables() - setOf("receipt_lexicon", "receipt_aggregates")
        assertTrue("Nur ${tables.size} Tabellen gefunden – Regex kaputt?", tables.size >= 25)

        val source = syncDaoSource()
        val missing = tables.filterNot {
            source.contains("DELETE FROM $it WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff")
        }

        assertTrue("Ohne Aufräum-Abfrage in SyncDao: $missing", missing.isEmpty())
    }

    @Test
    fun `purgeTombstones calls every purge query`() {
        val source = syncDaoSource()
        val queries = Regex("""suspend fun (purge\w+)\([^)]*\): Int""").findAll(source)
            .map { it.groupValues[1] }
            .filter { it != "purgeTombstones" }
            .toList()
        assertTrue("Nur ${queries.size} purge-Abfragen gefunden", queries.size >= 25)

        val body = source.substringAfter("fun purgeTombstones").substringBefore("\n    }\n")
        val notCalled = queries.filterNot { body.contains("$it(") }

        assertTrue("purgeTombstones ruft nicht auf: $notCalled", notCalled.isEmpty())
    }

    // Abschluss-Review I2: Kinder eines gelöschten Rezepts oder einer gelöschten Liste sind keine
    // Löschmarker. Holt ein anderes Gerät die Eltern-Zeile zurück, schickt der Server die
    // unveränderten Kinder nicht noch einmal – aufgeräumt wären sie auf diesem Handy verloren.
    @Test
    fun `purging removes only tombstones, never live rows`() {
        val deletes = Regex("""DELETE FROM (\w+) WHERE ([^"]*)"""").findAll(syncDaoSource()).toList()
        assertTrue("Nur ${deletes.size} DELETE-Abfragen gefunden", deletes.size >= 25)

        val live = deletes.filterNot { it.groupValues[2].startsWith("deleted = 1 AND dirty = 0") }.map { it.value }

        assertTrue("Löscht lebende Zeilen: $live", live.isEmpty())
    }
}
