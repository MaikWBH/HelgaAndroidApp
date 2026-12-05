package com.helga.android.data.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.StoreRepository
import com.helga.android.data.repository.resolveActiveListId
import com.helga.android.wearprotocol.WearCodec
import com.helga.android.wearprotocol.WearPaths
import com.helga.android.wearprotocol.WearSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schiebt die aktive Einkaufsliste (dieselbe wie im Einkaufslisten-Tab, siehe
 * [resolveActiveListId]) bei jeder Änderung als DataItem unter [WearPaths.SNAPSHOT] zur Uhr.
 * Gänge sind bereits in Markt-Reihenfolge sortiert ([buildWearSnapshot]).
 * Gegenstück: `WearShoppingRepository` im :wear-Modul. Gestartet aus `HelgaApp.onCreate()` und
 * zusätzlich aus [WearListenerService], wenn die Uhr einen Snapshot anfordert.
 */
@Singleton
class WearSyncPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val shoppingDao: ShoppingDao,
    private val storeRepository: StoreRepository,
    private val preferences: AppPreferences,
) {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        snapshots()
            .onEach { publish(it) }
            .launchIn(scope)
    }

    private fun snapshots(): Flow<WearSnapshot?> {
        val activeList = combine(
            shoppingDao.observeLists(),
            preferences.lastShoppingListId,
            preferences.defaultShoppingListId,
        ) { lists, lastId, defaultId ->
            val id = resolveActiveListId(
                listIds = lists.map { it.id },
                selectedId = null,
                lastId = lastId,
                defaultId = defaultId,
            )
            lists.firstOrNull { it.id == id }
        }.distinctUntilChanged()

        val aisleSortMap = storeRepository.observeActiveStore()
            .flatMapLatest { store ->
                if (store == null) flowOf(emptyList()) else storeRepository.observeAisles(store.id)
            }
            .map { aisles -> aisles.associate { it.aisleName to it.sortOrder } }
            .distinctUntilChanged()

        return activeList
            .flatMapLatest { list ->
                if (list == null) flowOf(null)
                else combine(shoppingDao.observeItemsByList(list.id), aisleSortMap) { items, sortMap ->
                    buildWearSnapshot(list, items, sortMap)
                }
            }
            .distinctUntilChanged()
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
