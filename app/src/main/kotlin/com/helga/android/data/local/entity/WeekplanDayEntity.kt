package com.helga.android.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "weekplan_days",
    indices = [
        Index(value = ["planDate"]),
        Index(value = ["updatedAt"]),
        Index(value = ["deleted"]),
    ],
)
data class WeekplanDayEntity(
    @PrimaryKey val id: String,
    val planDate: String = "",
    val note: String = "",
    val isQuickDay: Int = 0,
    val isGuestDay: Int = 0,
    val isSkipped: Int = 0,
    // LEGACY: Tages-Schloss (wochenplan A10) durch WeekplanRecipeEntity.isLocked ersetzt
    // (wochenplan A17, MIGRATION_36_37). Spalte bleibt für Sync-Kompatibilität erhalten.
    val isLocked: Int = 0,
    /**
     * ISO-Montag der Woche, an die dieser Tag mit „+ Tag" angehängt wurde; leer = nicht angehängt.
     * Der Tag gehört trotzdem auch zu seiner eigenen Woche (wochenplan A18).
     */
    val appendedToWeek: String = "",
    val updatedAt: Long = 0L,
    val deleted: Int = 0,
    val dirty: Int = 0,
)
