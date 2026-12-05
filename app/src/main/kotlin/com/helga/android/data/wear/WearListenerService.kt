package com.helga.android.data.wear

import android.net.Uri
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.helga.android.data.repository.ShoppingRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.wearprotocol.WearAction
import com.helga.android.wearprotocol.WearCodec
import com.helga.android.wearprotocol.WearPaths
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import javax.inject.Inject

/**
 * Verarbeitet Aktionen von der Uhr (Gegenstück zu `WearShoppingRepository` im :wear-Modul).
 * Vom System per Manifest-Intent-Filter gestartet, auch wenn die Handy-App nicht läuft.
 *
 * - DataItems unter [WearPaths.ACTION_PREFIX]: Haken setzen / Produkte löschen. Nach der
 *   Verarbeitung wird das DataItem gelöscht — das ist die Quittung für die Uhr.
 * - Message [WearPaths.REQUEST_SNAPSHOT]: Uhr hat noch keinen Stand → Publisher starten.
 *
 * Callbacks laufen auf einem Hintergrund-Thread des Service; `runBlocking` stellt sicher, dass
 * die Room-Schreibvorgänge fertig sind, bevor das System den Service beenden kann.
 */
@AndroidEntryPoint
class WearListenerService : WearableListenerService() {

    @Inject lateinit var shoppingRepository: ShoppingRepository
    @Inject lateinit var syncScheduler: SyncScheduler
    @Inject lateinit var wearSyncPublisher: WearSyncPublisher

    private data class ReceivedAction(val uri: Uri, val action: WearAction?)

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // Der Buffer wird nach Rückkehr freigegeben — Inhalte deshalb sofort herauskopieren.
        val received = dataEvents
            .filter { event ->
                event.type == DataEvent.TYPE_CHANGED &&
                    event.dataItem.uri.path.orEmpty().startsWith(WearPaths.ACTION_PREFIX)
            }
            .map { event ->
                val json = DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WearPaths.ACTION_KEY)
                ReceivedAction(event.dataItem.uri, json?.let(WearCodec::decodeAction))
            }
        if (received.isEmpty()) return

        val dataClient = Wearable.getDataClient(this)
        runBlocking {
            var changed = false
            received.sortedBy { it.action?.createdAt ?: 0L }.forEach { (uri, action) ->
                when (action) {
                    is WearAction.SetChecked ->
                        changed = shoppingRepository.applyWearChecked(
                            itemId = action.itemId,
                            checked = action.checked,
                            changedAt = action.createdAt,
                        ) || changed
                    is WearAction.DeleteItems ->
                        changed = shoppingRepository.applyWearDelete(
                            itemIds = action.itemIds,
                            changedAt = action.createdAt,
                        ) > 0 || changed
                    null -> Timber.w("Wear-Sync: unlesbare Aktion unter $uri verworfen")
                }
                runCatching { dataClient.deleteDataItems(uri).await() }
                    .onFailure { Timber.w(it, "Wear-Sync: Aktion $uri konnte nicht quittiert werden") }
            }
            if (changed) syncScheduler.triggerOneShot()
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == WearPaths.REQUEST_SNAPSHOT) wearSyncPublisher.start()
    }
}
