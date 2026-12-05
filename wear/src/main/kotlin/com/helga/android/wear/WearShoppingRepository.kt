package com.helga.android.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.helga.android.wearprotocol.WearAction
import com.helga.android.wearprotocol.WearCodec
import com.helga.android.wearprotocol.WearPaths
import com.helga.android.wearprotocol.WearSnapshot
import com.helga.android.wearprotocol.withPending
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Stand der Uhr. [snapshot] enthält bereits alle noch nicht vom Handy quittierten Aktionen.
 * [loaded] = erster Ladevorgang aus dem Data Layer ist abgeschlossen.
 */
data class WearShoppingState(
    val snapshot: WearSnapshot? = null,
    val pendingCount: Int = 0,
    val loaded: Boolean = false,
    val phoneConnected: Boolean = false,
)

/**
 * Data-Layer-Brücke zur Handy-App. Der Data Layer ist hier gleichzeitig der lokale Speicher der
 * Uhr: Der letzte Snapshot vom Handy ([WearPaths.SNAPSHOT]) und alle noch nicht quittierten
 * eigenen Aktionen ([WearPaths.ACTION_PREFIX]) liegen als DataItems lokal auf der Uhr, überleben
 * App-Neustarts und werden ohne Verbindung gepuffert. Das Handy löscht eine Aktion nach der
 * Verarbeitung (= Quittung). Gegenstück: `WearSyncPublisher` / `WearListenerService` in :app.
 */
class WearShoppingRepository(context: Context) : DataClient.OnDataChangedListener {

    private val dataClient = Wearable.getDataClient(context.applicationContext)
    private val messageClient = Wearable.getMessageClient(context.applicationContext)
    private val nodeClient = Wearable.getNodeClient(context.applicationContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshMutex = Mutex()

    private val _state = MutableStateFlow(WearShoppingState())
    val state: StateFlow<WearShoppingState> = _state.asStateFlow()

    /** Aus `MainActivity.onStart()`: Listener anmelden und Stand neu einlesen. */
    fun start() {
        dataClient.addListener(this)
        scope.launch { refresh() }
    }

    /** Aus `MainActivity.onStop()`. */
    fun stop() {
        dataClient.removeListener(this)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // Buffer nur innerhalb des Callbacks gültig → nur prüfen, dann komplett neu einlesen.
        val relevant = dataEvents.any { event ->
            val path = event.dataItem.uri.path.orEmpty()
            path == WearPaths.SNAPSHOT || path.startsWith(WearPaths.ACTION_PREFIX)
        }
        if (relevant) scope.launch { refresh() }
    }

    suspend fun setChecked(itemId: String, checked: Boolean) = putAction(
        WearAction.SetChecked(
            actionId = UUID.randomUUID().toString(),
            createdAt = System.currentTimeMillis(),
            itemId = itemId,
            checked = checked,
        )
    )

    suspend fun deleteItems(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        putAction(
            WearAction.DeleteItems(
                actionId = UUID.randomUUID().toString(),
                createdAt = System.currentTimeMillis(),
                itemIds = itemIds,
            )
        )
    }

    private suspend fun putAction(action: WearAction) {
        // Optimistisch sofort anzeigen; refresh() liest danach den echten Puffer ein.
        _state.update { it.copy(snapshot = it.snapshot?.withPending(listOf(action))) }
        val request = PutDataMapRequest.create(WearPaths.actionPath(action.actionId)).apply {
            dataMap.putString(WearPaths.ACTION_KEY, WearCodec.encodeAction(action))
        }.asPutDataRequest().setUrgent()
        runCatching { dataClient.putDataItem(request).await() }
            .onFailure { Log.w(TAG, "Aktion konnte nicht gespeichert werden", it) }
        refresh()
    }

    /** Liest Snapshot + offene Aktionen aus dem lokalen Data Layer (funktioniert auch offline). */
    private suspend fun refresh() = refreshMutex.withLock {
        val nodes = runCatching { nodeClient.connectedNodes.await() }.getOrDefault(emptyList())
        var snapshotJson: String? = null
        val pending = mutableListOf<WearAction>()

        val items = runCatching { dataClient.dataItems.await() }.getOrNull()
        if (items != null) {
            try {
                items.forEach { item ->
                    val path = item.uri.path.orEmpty()
                    val map = DataMapItem.fromDataItem(item).dataMap
                    when {
                        path == WearPaths.SNAPSHOT -> snapshotJson = map.getString(WearPaths.SNAPSHOT_KEY).orEmpty()
                        path.startsWith(WearPaths.ACTION_PREFIX) ->
                            map.getString(WearPaths.ACTION_KEY)?.let(WearCodec::decodeAction)?.let(pending::add)
                    }
                }
            } finally {
                items.release()
            }
        }

        val snapshot = snapshotJson?.let(WearCodec::decodeSnapshot)
        _state.value = WearShoppingState(
            snapshot = snapshot?.withPending(pending),
            pendingCount = pending.size,
            loaded = true,
            phoneConnected = nodes.isNotEmpty(),
        )
        // Noch nie ein Snapshot angekommen → Handy-App wecken (startet dort den Publisher).
        if (snapshotJson == null) requestSnapshot(nodes)
    }

    private suspend fun requestSnapshot(nodes: List<Node>) {
        nodes.forEach { node ->
            runCatching { messageClient.sendMessage(node.id, WearPaths.REQUEST_SNAPSHOT, ByteArray(0)).await() }
        }
    }

    private companion object {
        const val TAG = "WearShoppingRepo"
    }
}
