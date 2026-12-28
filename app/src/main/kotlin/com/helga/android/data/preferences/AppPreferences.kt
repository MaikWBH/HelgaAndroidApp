package com.helga.android.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.time.LocalDate

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "helga_prefs")

data class HelgaConnection(
    val serverUrl: String,
    val apiKey: String,
) {
    val isConfigured: Boolean get() = serverUrl.isNotBlank() && apiKey.isNotBlank()
}

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val credentialCipher: CredentialCipher,
) {
    private val ds get() = context.dataStore

    val connection: Flow<HelgaConnection> = ds.data.map {
        HelgaConnection(
            serverUrl = readCredential(it[KEY_SERVER_URL]),
            apiKey = readCredential(it[KEY_API_KEY]),
        )
    }

    /**
     * Liest einen Zugangsdaten-Wert. Altbestände liegen im Klartext vor (die Verschlüsselung kam
     * später dazu) und werden unverändert zurückgegeben, damit ein App-Update niemanden
     * abmeldet; [migrateCredentials] schreibt sie später verschlüsselt zurück. Lässt sich ein
     * verschlüsselter Wert nicht entschlüsseln, gilt er als nicht gesetzt — die App zeigt dann
     * die Ersteinrichtung statt zu abstürzen.
     */
    private fun readCredential(stored: String?): String {
        val value = stored.orEmpty()
        if (value.isEmpty()) return ""
        return if (CredentialCipher.isEncrypted(value)) credentialCipher.decrypt(value).orEmpty()
        else value
    }

    /**
     * Schreibt noch unverschlüsselt gespeicherte Zugangsdaten einmalig verschlüsselt zurück.
     * Idempotent — bereits verschlüsselte Werte bleiben unangetastet.
     */
    suspend fun migrateCredentials() {
        ds.edit { prefs ->
            listOf(KEY_SERVER_URL, KEY_API_KEY).forEach { key ->
                val value = prefs[key].orEmpty()
                if (value.isNotEmpty() && !CredentialCipher.isEncrypted(value)) {
                    prefs[key] = credentialCipher.encrypt(value)
                }
            }
        }
    }

    val lastSyncTs: Flow<Long> = ds.data.map { it[KEY_LAST_SYNC_TS] ?: 0L }
    /** Uhrzeit (ms) des letzten erfolgreichen Voll-Syncs für die Anzeige; `lastSyncTs` ist der Server-Zähler (Cursor). */
    val lastSyncAt: Flow<Long> = ds.data.map { it[KEY_LAST_SYNC_AT] ?: 0L }
    val weekplanDays: Flow<Int> = ds.data.map { prefs ->
        val raw = prefs[KEY_WEEKPLAN_DAYS] ?: 7
        if (raw in setOf(7, 10, 14)) raw else 7
    }
    val shoppingDay: Flow<Int> = ds.data.map { prefs ->
        val raw = prefs[KEY_SHOPPING_DAY] ?: 0
        raw.coerceIn(0, 6)
    }
    val defaultShoppingListId: Flow<String> = ds.data.map { it[KEY_DEFAULT_SHOPPING_LIST_ID].orEmpty() }

    /** Zuletzt im Einkaufslisten-Tab gewählte Liste — Handy und Uhr zeigen diese Liste. */
    val lastShoppingListId: Flow<String> = ds.data.map { it[KEY_LAST_SHOPPING_LIST_ID].orEmpty() }
    /** Angeheftete Tags der Rezeptsuche als Tag-Schlüssel — gelten nur auf diesem Handy (rezepte A16). */
    val pinnedRecipeTags: Flow<Set<String>> = ds.data.map { it[KEY_PINNED_RECIPE_TAGS].orEmpty() }
    val themeMode: Flow<String> = ds.data.map { it[KEY_THEME_MODE] ?: "system" }
    val accentColor: Flow<Int> = ds.data.map { it[KEY_ACCENT_COLOR] ?: -1 } // -1 = ACCENT_SYSTEM (ui/theme/Color.kt)
    val checkMode: Flow<String> = ds.data.map { it[KEY_CHECK_MODE] ?: "keep" }
    val notifyShoppingDay: Flow<Boolean> = ds.data.map { it[KEY_NOTIFY_SHOPPING] ?: false }
    val notifyCookReminder: Flow<Boolean> = ds.data.map { it[KEY_NOTIFY_COOK] ?: false }

    /** Anteil abgehakter Items (0.0–1.0), ab dem der Kassenzettel-Scan-Hinweis erscheint. */
    val scanReminderThreshold: Flow<Float> = ds.data.map { prefs ->
        (prefs[KEY_SCAN_REMINDER_THRESHOLD] ?: 0.6f).coerceIn(0f, 1f)
    }

    /** KI-Abgleich Bon ↔ Einkaufsliste (nutzt Server-KI). Default an, nie automatisch. */
    val receiptReconciliationEnabled: Flow<Boolean> = ds.data.map {
        it[KEY_RECEIPT_RECONCILE] ?: true
    }

    /** Automatische Bon-Löschung nach X Monaten (bons-kosten A4). 0 = nie löschen, Default 3. */
    val receiptRetentionMonths: Flow<Int> = ds.data.map { prefs ->
        val raw = prefs[KEY_RECEIPT_RETENTION_MONTHS] ?: 3
        if (raw in setOf(0, 1, 3, 6, 12)) raw else 3
    }

    /** Cursor (`server_seq`) des bon-weisen Abgleichs mit dem Server-Archiv (Phase 3a, ReceiptSyncer). */
    val receiptSyncSeq: Flow<Long> = ds.data.map { it[KEY_RECEIPT_SYNC_SEQ] ?: 0L }

    /** Untergrenze des zuletzt geladenen Zeitfensters (`YYYY-MM-DD`); leer = alles (bzw. noch nie synchronisiert). */
    val receiptSyncFromDay: Flow<String> = ds.data.map { it[KEY_RECEIPT_SYNC_FROM_DAY].orEmpty() }

    val allergies: Flow<List<String>> = ds.data.map { prefs ->
        val json = prefs[KEY_ALLERGIES].orEmpty()
        if (json.isBlank()) emptyList()
        else {
            val moshi = Moshi.Builder().build()
            val type = Types.newParameterizedType(List::class.java, String::class.java)
            try {
                moshi.adapter<List<String>>(type).fromJson(json) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun currentConnection(): HelgaConnection = connection.first()
    suspend fun currentLastSyncTs(): Long = lastSyncTs.first()

    suspend fun saveConnection(serverUrl: String, apiKey: String) {
        ds.edit {
            it[KEY_SERVER_URL] = credentialCipher.encrypt(serverUrl)
            it[KEY_API_KEY] = credentialCipher.encrypt(apiKey)
        }
    }

    suspend fun saveLastSyncTs(ts: Long) {
        ds.edit { it[KEY_LAST_SYNC_TS] = ts }
    }

    suspend fun saveLastSyncAt(ms: Long) {
        ds.edit { it[KEY_LAST_SYNC_AT] = ms }
    }

    /**
     * sync A9: Ob Favorit und Notizen schon einmal mit dem Server zusammengeführt wurden.
     * Bis dahin vereint der Sync beide Seiten, statt dass der neuere Stand gewinnt.
     */
    suspend fun recipeExtrasMerged(): Boolean = ds.data.first()[KEY_RECIPE_EXTRAS_MERGED] ?: false

    suspend fun markRecipeExtrasMerged() {
        ds.edit { it[KEY_RECIPE_EXTRAS_MERGED] = true }
    }

    /** sync A8: Zeitpunkt des letzten Aufräumens der Löschmarker (0 = noch nie). */
    suspend fun lastTombstonePurgeAt(): Long = ds.data.first()[KEY_LAST_TOMBSTONE_PURGE_AT] ?: 0L

    suspend fun saveTombstonePurgeAt(ts: Long) {
        ds.edit { it[KEY_LAST_TOMBSTONE_PURGE_AT] = ts }
    }

    /**
     * Einmalige Migration auf das server_seq-basierte Sync-Protokoll.
     * Setzt den Cursor einmalig auf 0, damit ein voller Re-Pull alle Einträge
     * nachzieht, die zuvor durch den wanduhr-basierten Cursor unsichtbar waren.
     * Idempotent – läuft nur, solange die gespeicherte Protokollversion < 1 ist.
     */
    suspend fun ensureSyncProtocol() {
        ds.edit { prefs ->
            val version = prefs[KEY_SYNC_PROTOCOL] ?: 0
            if (version < SYNC_PROTOCOL_VERSION) {
                prefs[KEY_LAST_SYNC_TS] = 0L
                prefs[KEY_SYNC_PROTOCOL] = SYNC_PROTOCOL_VERSION
            }
        }
    }

    suspend fun saveWeekplanDays(days: Int) {
        val valid = if (days in setOf(7, 10, 14)) days else 7
        ds.edit { it[KEY_WEEKPLAN_DAYS] = valid }
    }

    suspend fun saveShoppingDay(day: Int) {
        ds.edit { it[KEY_SHOPPING_DAY] = day.coerceIn(0, 6) }
    }

    suspend fun saveDefaultShoppingListId(listId: String) {
        ds.edit {
            if (listId.isBlank()) it.remove(KEY_DEFAULT_SHOPPING_LIST_ID)
            else it[KEY_DEFAULT_SHOPPING_LIST_ID] = listId
        }
    }

    suspend fun setRecipeTagPinned(key: String, pinned: Boolean) {
        ds.edit {
            val updated = it[KEY_PINNED_RECIPE_TAGS].orEmpty().let { current -> if (pinned) current + key else current - key }
            if (updated.isEmpty()) it.remove(KEY_PINNED_RECIPE_TAGS) else it[KEY_PINNED_RECIPE_TAGS] = updated
        }
    }

    suspend fun saveLastShoppingListId(listId: String) {
        ds.edit {
            if (listId.isBlank()) it.remove(KEY_LAST_SHOPPING_LIST_ID)
            else it[KEY_LAST_SHOPPING_LIST_ID] = listId
        }
    }

    suspend fun saveThemeMode(mode: String) {
        ds.edit { it[KEY_THEME_MODE] = mode }
    }

    suspend fun saveAccentColor(index: Int) {
        ds.edit { it[KEY_ACCENT_COLOR] = index.coerceIn(-1, 5) }
    }

    suspend fun saveCheckMode(mode: String) {
        ds.edit { it[KEY_CHECK_MODE] = mode }
    }

    suspend fun saveNotifyShoppingDay(enabled: Boolean) {
        ds.edit { it[KEY_NOTIFY_SHOPPING] = enabled }
    }

    suspend fun saveNotifyCookReminder(enabled: Boolean) {
        ds.edit { it[KEY_NOTIFY_COOK] = enabled }
    }

    suspend fun saveScanReminderThreshold(threshold: Float) {
        ds.edit { it[KEY_SCAN_REMINDER_THRESHOLD] = threshold.coerceIn(0f, 1f) }
    }

    suspend fun saveReceiptReconciliationEnabled(enabled: Boolean) {
        ds.edit { it[KEY_RECEIPT_RECONCILE] = enabled }
    }

    suspend fun saveReceiptSyncState(seq: Long, fromDay: String) {
        ds.edit {
            it[KEY_RECEIPT_SYNC_SEQ] = seq
            it[KEY_RECEIPT_SYNC_FROM_DAY] = fromDay
        }
    }

    suspend fun saveReceiptRetentionMonths(months: Int) {
        val valid = if (months in setOf(0, 1, 3, 6, 12)) months else 3
        ds.edit { it[KEY_RECEIPT_RETENTION_MONTHS] = valid }
    }

    suspend fun saveAllergies(allergies: List<String>) {
        ds.edit {
            if (allergies.isEmpty()) it.remove(KEY_ALLERGIES)
            else {
                val moshi = Moshi.Builder().build()
                val type = Types.newParameterizedType(List::class.java, String::class.java)
                val json = moshi.adapter<List<String>>(type).toJson(allergies)
                it[KEY_ALLERGIES] = json
            }
        }
    }

    suspend fun clearConnection() {
        ds.edit {
            it.remove(KEY_SERVER_URL)
            it.remove(KEY_API_KEY)
            it.remove(KEY_LAST_SYNC_TS)
            // Ein anderer Server wird beim ersten Abgleich wieder zusammengeführt (sync A9).
            it.remove(KEY_RECIPE_EXTRAS_MERGED)
            it.remove(KEY_LAST_SYNC_AT)
            it.remove(KEY_RECEIPT_SYNC_SEQ)
            it.remove(KEY_RECEIPT_SYNC_FROM_DAY)
            it.remove(KEY_DEFAULT_SHOPPING_LIST_ID)
            it.remove(KEY_LAST_SHOPPING_LIST_ID)
        }
    }

    private companion object {
        // Aktuelle Sync-Protokollversion. Erhöhen erzwingt einen einmaligen Voll-Resync.
        // 2: Cursor-Fix (sync A7) — ein einmaliger Voll-Abgleich holt Datensätze nach, die der
        // alte Cursor übersprungen hat.
        const val SYNC_PROTOCOL_VERSION = 2

        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_API_KEY = stringPreferencesKey("api_key")
        val KEY_LAST_SYNC_TS = longPreferencesKey("last_sync_ts")
        val KEY_LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val KEY_SYNC_PROTOCOL = intPreferencesKey("sync_protocol_version")
        val KEY_RECIPE_EXTRAS_MERGED = booleanPreferencesKey("recipe_extras_merged")
        val KEY_LAST_TOMBSTONE_PURGE_AT = longPreferencesKey("last_tombstone_purge_at")
        val KEY_WEEKPLAN_DAYS = intPreferencesKey("weekplan_days")
        val KEY_SHOPPING_DAY = intPreferencesKey("shopping_day")
        val KEY_DEFAULT_SHOPPING_LIST_ID = stringPreferencesKey("default_shopping_list_id")
        val KEY_LAST_SHOPPING_LIST_ID = stringPreferencesKey("last_shopping_list_id")
        val KEY_PINNED_RECIPE_TAGS = stringSetPreferencesKey("pinned_recipe_tags")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_ACCENT_COLOR = intPreferencesKey("accent_color")
        val KEY_CHECK_MODE = stringPreferencesKey("check_mode")
        val KEY_NOTIFY_SHOPPING = booleanPreferencesKey("notify_shopping_day")
        val KEY_NOTIFY_COOK = booleanPreferencesKey("notify_cook_reminder")
        val KEY_ALLERGIES = stringPreferencesKey("allergies")
        val KEY_SCAN_REMINDER_THRESHOLD = floatPreferencesKey("scan_reminder_threshold")
        val KEY_RECEIPT_RECONCILE = booleanPreferencesKey("receipt_reconciliation_enabled")
        val KEY_RECEIPT_RETENTION_MONTHS = intPreferencesKey("receipt_retention_months")
        val KEY_RECEIPT_SYNC_SEQ = longPreferencesKey("receipt_sync_seq")
        val KEY_RECEIPT_SYNC_FROM_DAY = stringPreferencesKey("receipt_sync_from_day")
    }
}
