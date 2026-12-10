package com.helga.android.data.repository

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.wear.buildWearSnapshot
import com.helga.android.wearprotocol.WearSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Die aktive Einkaufsliste (dieselbe wie im Einkaufslisten-Tab, siehe [resolveActiveListId]) als
 * fertig sortierter Snapshot, Gänge in Markt-Reihenfolge ([buildWearSnapshot]). Gemeinsame Quelle
 * für die Uhr (`WearSyncPublisher`) und das Widget „Einkaufsliste“ (plattform A8).
 */
@Singleton
class ActiveListSnapshotSource @Inject constructor(
    private val shoppingDao: ShoppingDao,
    private val preferences: AppPreferences,
    private val storeRepository: StoreRepository,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun snapshots(): Flow<WearSnapshot?> {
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
}
