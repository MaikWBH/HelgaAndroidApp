package com.helga.android.wear

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.helga.android.wearprotocol.WearItem

data class WearUiState(
    val loaded: Boolean = false,
    val phoneConnected: Boolean = true,
    /** `null` = es gibt (noch) keine Liste. */
    val listName: String? = null,
    val aisles: List<AisleUi> = emptyList(),
    val checkedCount: Int = 0,
) {
    val anyExpanded: Boolean get() = aisles.any { it.expanded }
}

class WearShoppingViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as WearApp).shoppingRepository
    private val expandedStore = ExpandedAislesStore(application)
    private val ongoing = ShoppingOngoingNotifier(application)

    /** Wird bei jeder Auf-/Zuklapp-Änderung hochgezählt, damit [uiState] neu berechnet wird. */
    private val expandedVersion = MutableStateFlow(0)

    val uiState: StateFlow<WearUiState> = combine(repository.state, expandedVersion) { state, _ ->
        val snapshot = state.snapshot
        WearUiState(
            loaded = state.loaded,
            phoneConnected = state.phoneConnected,
            listName = snapshot?.listName,
            aisles = snapshot?.let { buildAisleUi(it, expandedStore.load(it.listId)) }.orEmpty(),
            checkedCount = snapshot?.checkedItemIds()?.size ?: 0,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, WearUiState())

    init {
        // Ongoing Activity aktuell halten bzw. beenden, sobald nichts mehr offen ist.
        viewModelScope.launch {
            repository.state.collect { state ->
                if (!ongoing.isActive()) return@collect
                val snapshot = state.snapshot
                val open = snapshot?.openCount() ?: 0
                if (snapshot == null || open == 0) ongoing.stop() else ongoing.show(snapshot.listName, open)
            }
        }
    }

    /** @return true, wenn dadurch ein Gang komplett erledigt wurde (→ zugeklappt). */
    fun toggleItem(item: WearItem): Boolean {
        val snapshot = repository.state.value.snapshot ?: return false
        val nowChecked = !item.checked
        val completedAisle = if (nowChecked) snapshot.aisleCompletedBy(item.id) else null
        if (completedAisle != null) updateExpanded(snapshot.listId) { it - completedAisle }

        if (nowChecked) {
            val openAfter = snapshot.openCount() - 1
            if (openAfter > 0) ongoing.show(snapshot.listName, openAfter) else ongoing.stop()
        }
        viewModelScope.launch { repository.setChecked(item.id, nowChecked) }
        return completedAisle != null
    }

    fun toggleAisle(aisleName: String) {
        val listId = repository.state.value.snapshot?.listId ?: return
        updateExpanded(listId) { if (aisleName in it) it - aisleName else it + aisleName }
    }

    fun toggleAll() {
        val snapshot = repository.state.value.snapshot ?: return
        val names = snapshot.aisles.map { it.name }
        updateExpanded(snapshot.listId) { toggleAllExpanded(names, it) }
    }

    fun deleteChecked() {
        val ids = repository.state.value.snapshot?.checkedItemIds().orEmpty()
        viewModelScope.launch { repository.deleteItems(ids) }
    }

    private fun updateExpanded(listId: String, change: (Set<String>) -> Set<String>) {
        expandedStore.save(listId, change(expandedStore.load(listId)))
        expandedVersion.update { it + 1 }
    }
}
