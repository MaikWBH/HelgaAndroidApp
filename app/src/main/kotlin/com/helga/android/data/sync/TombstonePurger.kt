package com.helga.android.data.sync

import android.content.Context
import com.helga.android.data.local.dao.SyncDao
import com.helga.android.data.preferences.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject

/**
 * Entfernt Löschmarker endgültig vom Handy (sync A8): Zeilen mit `deleted = 1`, die der Server
 * schon hat (`dirty = 0`) und die älter als [TOMBSTONE_RETENTION_MS] sind, in allen gesyncten
 * Tabellen, dazu die lokale Bilddatei eines so gelöschten Rezepts oder Bons. Läuft höchstens
 * alle [PURGE_INTERVAL_MS]. Der Server bleibt unverändert.
 */
class TombstonePurger @Inject constructor(
    private val syncDao: SyncDao,
    private val preferences: AppPreferences,
    @ApplicationContext private val context: Context,
) {

    /** @return Anzahl endgültig gelöschter Zeilen; 0, wenn der letzte Lauf noch keine 24 h her ist. */
    suspend fun purgeIfDue(now: Long = System.currentTimeMillis()): Int {
        val sinceLastRun = now - preferences.lastTombstonePurgeAt()
        // Ein Zeitpunkt in der Zukunft (Uhr verstellt) blockiert das Aufräumen nicht.
        if (sinceLastRun in 0 until PURGE_INTERVAL_MS) return 0

        val cutoff = now - TOMBSTONE_RETENTION_MS
        val images = syncDao.purgeableRecipeImages(cutoff) + syncDao.purgeableReceiptImages(cutoff)
        val purged = syncDao.purgeTombstones(cutoff)
        withContext(Dispatchers.IO) { deleteInsideAppFolder(images) }
        preferences.saveTombstonePurgeAt(now)
        if (purged > 0) Timber.i("Löschmarker aufgeräumt: $purged Zeile(n), ${images.size} Bild(er)")
        return purged
    }

    /** Löscht nur Dateien, deren kanonischer Pfad im App-Ordner liegt – andere Pfade nie. */
    private fun deleteInsideAppFolder(paths: List<String>) {
        val appFolder = context.filesDir.canonicalFile.toPath()
        paths.forEach { path ->
            val file = File(path).canonicalFile
            if (file.toPath().startsWith(appFolder) && file.isFile && !file.delete()) {
                Timber.w("Bilddatei ließ sich nicht löschen: $path")
            }
        }
    }

    companion object {
        /** Löschmarker bleiben 30 Tage, damit ein Gerät, das so lange offline war, sie noch bekommt. */
        const val TOMBSTONE_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

        /** Höchstens einmal am Tag aufräumen. */
        const val PURGE_INTERVAL_MS = 24L * 60 * 60 * 1000
    }
}
