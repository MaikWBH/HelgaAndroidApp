package com.helga.android.ui.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.repository.ActiveListSnapshotSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hält beide Widgets aktuell, solange der App-Prozess läuft (plattform A8): die Einkaufsliste bei
 * jeder Änderung der aktiven Liste, das Heute-Widget bei Änderungen am heutigen Rezept und kurz
 * nach Mitternacht. Gestartet aus `HelgaApp.onCreate()` neben dem `WearSyncPublisher`.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val snapshots: ActiveListSnapshotSource,
    private val weekplanDao: WeekplanDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return
        snapshots.snapshots()
            .debounce(500)
            .onEach { refresh("Einkaufsliste") { ShoppingListWidget().updateAll(context) } }
            .launchIn(scope)
        // Mit dem Datum vergleichen: Steht an zwei Tagen dasselbe Rezept im Plan, muss trotzdem
        // der Wochentag in der Überschrift wechseln.
        dayTicks()
            .flatMapLatest { day -> weekplanDao.observeTodayRecipe(day.toString()).map { day to it } }
            .distinctUntilChanged()
            .onEach { refresh("Heute") { TodayRecipeWidget().updateAll(context) } }
            .launchIn(scope)
    }

    /** Ein Fehler beim Zeichnen darf das Beobachten nicht beenden. */
    private suspend fun refresh(widget: String, update: suspend () -> Unit) {
        try {
            update()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Widget $widget ließ sich nicht aktualisieren")
        }
    }
}
