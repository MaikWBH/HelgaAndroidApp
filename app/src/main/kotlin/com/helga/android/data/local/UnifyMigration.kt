package com.helga.android.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Führt die drei App-Linien auf Schema 40 zusammen. Alle teilen Version 36, haben die Nummern
 * 37 bis 39 danach aber verschieden vergeben (Bon-Archiv und Gang-Kategorien, Wochenplan-Schlösser und
 * angehängte Tage, Doppeltage-Bugfix). Die Versionsnummer sagt deshalb nicht, welche Spalten es gibt:
 * Jeder Schritt schaut im Schema nach und ergänzt nur, was fehlt. Nachträge (Backfills) laufen genau
 * dann, wenn ihre Spalte gerade erst angelegt wurde.
 */
internal object UnifyMigration {

    const val TARGET = 40

    val all: Array<Migration> = (36 until TARGET).map { from ->
        object : Migration(from, TARGET) {
            override fun migrate(db: SupportSQLiteDatabase) = unify(db)
        }
    }.toTypedArray()

    private fun unify(db: SupportSQLiteDatabase) {
        mergeDuplicateDays(db)
        addRecipeLock(db)
        db.addColumnIfMissing("weekplan_days", "appendedToWeek", "TEXT NOT NULL DEFAULT ''")
        addReceiptArchive(db)
        addAisleCategory(db)
        addReceiptAggregates(db)
    }

    /**
     * Bugfix wochenplan A16: Zwei `weekplan_days`-Zeilen mit demselben `planDate` werden zusammengeführt.
     * Kind-Zeilen wandern zur zuerst angelegten Zeile, die übrigen werden soft-gelöscht und als dirty
     * markiert, damit die Bereinigung auch zum Server synct. Ohne Duplikate passiert nichts.
     */
    private fun mergeDuplicateDays(db: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()
        db.execSQL(
            "CREATE TEMP TABLE dup_keep AS SELECT planDate, MIN(id) AS keep_id FROM weekplan_days " +
                "WHERE deleted = 0 GROUP BY planDate HAVING COUNT(*) > 1"
        )
        db.execSQL(
            "CREATE TEMP TABLE dup_map AS SELECT wd.id AS old_id, dk.keep_id AS keep_id FROM weekplan_days wd " +
                "JOIN dup_keep dk ON wd.planDate = dk.planDate WHERE wd.deleted = 0 AND wd.id != dk.keep_id"
        )
        listOf("weekplan_recipes", "weekplan_extras", "weekplan_day_marker_assignments").forEach { table ->
            db.execSQL(
                "UPDATE $table SET weekplanDayId = (SELECT keep_id FROM dup_map WHERE old_id = weekplanDayId), " +
                    "dirty = 1 WHERE weekplanDayId IN (SELECT old_id FROM dup_map)"
            )
        }
        db.execSQL(
            "UPDATE weekplan_days SET deleted = 1, dirty = 1, updatedAt = $now WHERE id IN (SELECT old_id FROM dup_map)"
        )
        db.execSQL("DROP TABLE IF EXISTS dup_map")
        db.execSQL("DROP TABLE IF EXISTS dup_keep")
    }

    /** wochenplan A17: Schloss pro Rezept. Bestehende Tagessperren wandern auf die Rezepte des Tages. */
    private fun addRecipeLock(db: SupportSQLiteDatabase) {
        if (!db.addColumnIfMissing("weekplan_recipes", "isLocked", "INTEGER NOT NULL DEFAULT 0")) return
        val now = System.currentTimeMillis()
        db.execSQL(
            "UPDATE weekplan_recipes SET isLocked = 1, updatedAt = $now, dirty = 1 WHERE deleted = 0 AND " +
                "weekplanDayId IN (SELECT id FROM weekplan_days WHERE isLocked = 1 AND deleted = 0)"
        )
        db.execSQL("UPDATE weekplan_days SET isLocked = 0, updatedAt = $now, dirty = 1 WHERE isLocked = 1")
    }

    /**
     * Phase 3a: Bons liegen vollständig auf dem Server, das Handy hält nur einen Cache.
     * Beim ersten Anlegen: `purchaseDay` aus dem Kaufzeitpunkt (+2 h: deutsche Ortszeit), `pendingUpload`
     * für noch nicht hochgeladene Fotos, und lokal gelöschte Bons verschwinden (der Server ist das Archiv).
     */
    private fun addReceiptArchive(db: SupportSQLiteDatabase) {
        val isNew = db.addColumnIfMissing("receipts", "purchaseDay", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipts", "storeAddress", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipts", "purchaseTime", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipts", "discountTotal", "REAL NOT NULL DEFAULT 0.0")
        db.addColumnIfMissing("receipts", "depositTotal", "REAL NOT NULL DEFAULT 0.0")
        db.addColumnIfMissing("receipts", "confidence", "REAL NOT NULL DEFAULT 1.0")
        db.addColumnIfMissing("receipts", "parseStatus", "TEXT NOT NULL DEFAULT 'none'")
        db.addColumnIfMissing("receipts", "pendingUpload", "INTEGER NOT NULL DEFAULT 0")
        db.addColumnIfMissing("receipts", "cachedUntil", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_receipts_pendingUpload ON receipts(pendingUpload)")

        db.addColumnIfMissing("receipt_items", "unit", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipt_items", "discount", "REAL NOT NULL DEFAULT 0.0")
        db.addColumnIfMissing("receipt_items", "isDeposit", "INTEGER NOT NULL DEFAULT 0")
        db.addColumnIfMissing("receipt_items", "category", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipt_items", "offBarcode", "TEXT NOT NULL DEFAULT ''")
        db.addColumnIfMissing("receipt_items", "confidence", "REAL NOT NULL DEFAULT 1.0")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `receipt_lexicon` (`id` TEXT NOT NULL, `storeKey` TEXT NOT NULL, " +
                "`storeName` TEXT NOT NULL, `rawText` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`category` TEXT NOT NULL, `offBarcode` TEXT NOT NULL, `hits` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_receipt_lexicon_storeKey ON receipt_lexicon(storeKey)")

        if (!isNew) return
        db.execSQL(
            "UPDATE receipts SET purchaseDay = strftime('%Y-%m-%d', purchaseDate / 1000, 'unixepoch', '+2 hours') " +
                "WHERE purchaseDate > 0"
        )
        db.execSQL("UPDATE receipts SET pendingUpload = 1 WHERE localImageUri != '' AND imagePath = ''")
        db.execSQL("DELETE FROM receipt_items WHERE receiptId IN (SELECT id FROM receipts WHERE deleted = 1)")
        db.execSQL("DELETE FROM receipts WHERE deleted = 1")
    }

    /**
     * Phase 3b: Kategorie-Schlüssel je Gang. Die zehn Standardgänge bekommen ihn automatisch, ohne `dirty`:
     * Der Server füllt dieselben Werte selbst nach.
     */
    private fun addAisleCategory(db: SupportSQLiteDatabase) {
        if (!db.addColumnIfMissing("store_aisles", "categoryKey", "TEXT NOT NULL DEFAULT ''")) return
        DEFAULT_AISLE_CATEGORIES.forEach { (name, key) ->
            db.execSQL("UPDATE store_aisles SET categoryKey = '$key' WHERE aisleName = '$name' AND categoryKey = ''")
        }
    }

    private fun addReceiptAggregates(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `receipt_aggregates` (`id` TEXT NOT NULL, `period` TEXT NOT NULL, " +
                "`dimension` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT NOT NULL, `amount` REAL NOT NULL, " +
                "`quantity` REAL NOT NULL, `avgUnitPrice` REAL NOT NULL, `discount` REAL NOT NULL, " +
                "`count` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_receipt_aggregates_dimension ON receipt_aggregates(dimension)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_receipt_aggregates_period ON receipt_aggregates(period)")
    }

    private val DEFAULT_AISLE_CATEGORIES = mapOf(
        "Obst & Gemüse" to "obst_gemuese",
        "Brot & Backwaren" to "brot_backwaren",
        "Milchprodukte & Eier" to "milch_eier",
        "Fleisch & Wurst" to "fleisch_wurst",
        "Fisch" to "fisch",
        "Tiefkühl" to "tiefkuehl",
        "Konserven & Trockenware" to "trockenware",
        "Getränke" to "getraenke",
        "Süßes & Snacks" to "suesses_snacks",
        "Drogerie & Haushalt" to "drogerie",
    )

    /** @return true, wenn die Spalte fehlte und jetzt angelegt ist. */
    private fun SupportSQLiteDatabase.addColumnIfMissing(table: String, column: String, definition: String): Boolean {
        val exists = query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            generateSequence { if (cursor.moveToNext()) cursor.getString(nameIndex) else null }.any { it == column }
        }
        if (!exists) execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        return !exists
    }
}
