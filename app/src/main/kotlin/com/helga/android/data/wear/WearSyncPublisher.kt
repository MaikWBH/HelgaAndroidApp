package com.helga.android.data.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.helga.android.data.repository.ActiveListSnapshotSource
import com.helga.android.wearprotocol.WearCodec
import com.helga.android.wearprotocol.WearPaths
import com.helga.android.wearprotocol.WearSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schiebt die aktive Einkaufsliste ([ActiveListSnapshotSource], dieselbe wie im
 * Einkaufslisten-Tab und im Widget) bei jeder Änderung als DataItem unter [WearPaths.SNAPSHOT]
 * zur Uhr. Gänge sind bereits in Markt-Reihenfolge sortiert ([buildWearSnapshot]).
 * Gegenstück: `WearShoppingRepository` im :wear-Modul. Gestartet aus `HelgaApp.onCreate()` und
 * zusätzlich aus [WearListenerService], wenn die Uhr einen Snapshot anfordert.
 */
@Singleton
class WearSyncPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val snapshotSource: ActiveListSnapshotSource,
) {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        snapshotSource.snapshots()
            .onEach { publish(it) }
            .launchIn(scope)
    }

    /** Leerer String = keine Liste vorhanden. Unveränderter Inhalt löst beim Data Layer keinen Sync aus. */
    private suspend fun publish(snapshot: WearSnapshot?) {
        val request = PutDataMapRequest.create(WearPaths.SNAPSHOT).apply {
            dataMap.putString(WearPaths.SNAPSHOT_KEY, snapshot?.let(WearCodec::encodeSnapshot).orEmpty())
        }.asPutDataRequest().setUrgent()

        runCatching { dataClient.putDataItem(request).await() }
            .onFailure { Timber.w(it, "Wear-Sync: Einkaufsliste konnte nicht gepusht werden") }
    }
}
