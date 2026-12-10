package com.helga.android.ui.widget

import android.content.Context
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.repository.ActiveListSnapshotSource
import com.helga.android.data.repository.ShoppingRepository
import com.helga.android.data.sync.SyncScheduler
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Zugang der Widgets zu den Hilt-Singletons — Widgets werden vom System erzeugt und können
 * nichts injiziert bekommen. Damit teilen sie sich die eine Datenbank der App, statt eine
 * zweite zu öffnen.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun activeListSnapshots(): ActiveListSnapshotSource
    fun shoppingRepository(): ShoppingRepository
    fun weekplanDao(): WeekplanDao
    fun syncScheduler(): SyncScheduler
}

fun Context.widgetEntryPoint(): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)
