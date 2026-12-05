package com.helga.android.wearprotocol

import org.json.JSONArray
import org.json.JSONObject

/**
 * Data-Layer-Pfade zwischen Handy (:app) und Uhr (:wear).
 *
 * - [SNAPSHOT]: DataItem Handy → Uhr, enthält die komplette aktive Liste als JSON unter [SNAPSHOT_KEY].
 * - [ACTION_PREFIX]: DataItems Uhr → Handy, je Aktion ein eigenes Item `/wear_action/<actionId>`
 *   mit JSON unter [ACTION_KEY]. DataItems werden vom Data Layer gepuffert und nachgeliefert,
 *   sobald die Geräte wieder verbunden sind. Das Handy löscht das Item nach der Verarbeitung,
 *   die Löschung dient der Uhr als Quittung.
 * - [REQUEST_SNAPSHOT]: Message Uhr → Handy, weckt die Handy-App, falls die Uhr noch keinen
 *   Snapshot hat.
 */
object WearPaths {
    const val SNAPSHOT = "/shopping_list"
    const val SNAPSHOT_KEY = "snapshot"
    const val ACTION_PREFIX = "/wear_action/"
    const val ACTION_KEY = "action"
    const val REQUEST_SNAPSHOT = "/request_snapshot"

    fun actionPath(actionId: String): String = ACTION_PREFIX + actionId
}

data class WearItem(
    val id: String,
    val name: String,
    val quantity: Double,
    val unit: String,
    val checked: Boolean,
)

/** [name] leer = „Ohne Gang". */
data class WearAisle(
    val name: String,
    val items: List<WearItem>,
)

/** Aktive Einkaufsliste, vom Handy fertig sortiert (Gänge in Markt-Reihenfolge). */
data class WearSnapshot(
    val listId: String,
    val listName: String,
    val aisles: List<WearAisle>,
)

/** Änderung, die auf der Uhr ausgelöst wurde. [createdAt] = Zeitpunkt des Antippens (ms). */
sealed interface WearAction {
    val actionId: String
    val createdAt: Long

    data class SetChecked(
        override val actionId: String,
        override val createdAt: Long,
        val itemId: String,
        val checked: Boolean,
    ) : WearAction

    data class DeleteItems(
        override val actionId: String,
        override val createdAt: Long,
        val itemIds: List<String>,
    ) : WearAction
}

/**
 * Wendet noch nicht vom Handy quittierte Aktionen auf einen Snapshot an (in [WearAction.createdAt]-
 * Reihenfolge). Gänge, die dadurch leer werden, entfallen. Idempotent: Eine Aktion, die das Handy
 * schon übernommen hat, ändert nichts mehr.
 */
fun WearSnapshot.withPending(actions: List<WearAction>): WearSnapshot {
    if (actions.isEmpty()) return this
    var result = aisles
    actions.sortedBy { it.createdAt }.forEach { action ->
        result = when (action) {
            is WearAction.SetChecked -> result.map { aisle ->
                aisle.copy(items = aisle.items.map { item ->
                    if (item.id == action.itemId) item.copy(checked = action.checked) else item
                })
            }
            is WearAction.DeleteItems -> {
                val ids = action.itemIds.toSet()
                result
                    .map { aisle -> aisle.copy(items = aisle.items.filterNot { it.id in ids }) }
                    .filter { it.items.isNotEmpty() }
            }
        }
    }
    return copy(aisles = result)
}

object WearCodec {

    fun encodeSnapshot(snapshot: WearSnapshot): String = JSONObject().apply {
        put("listId", snapshot.listId)
        put("listName", snapshot.listName)
        put("aisles", JSONArray().apply {
            snapshot.aisles.forEach { aisle ->
                put(JSONObject().apply {
                    put("name", aisle.name)
                    put("items", JSONArray().apply {
                        aisle.items.forEach { item ->
                            put(JSONObject().apply {
                                put("id", item.id)
                                put("name", item.name)
                                put("quantity", item.quantity)
                                put("unit", item.unit)
                                put("checked", item.checked)
                            })
                        }
                    })
                })
            }
        })
    }.toString()

    /** `null` bei kaputtem JSON — die Uhr behält dann ihren bisherigen Stand. */
    fun decodeSnapshot(json: String): WearSnapshot? = runCatching {
        val obj = JSONObject(json)
        val aisles = obj.getJSONArray("aisles")
        WearSnapshot(
            listId = obj.getString("listId"),
            listName = obj.optString("listName"),
            aisles = (0 until aisles.length()).map { i ->
                val aisle = aisles.getJSONObject(i)
                val items = aisle.getJSONArray("items")
                WearAisle(
                    name = aisle.optString("name"),
                    items = (0 until items.length()).map { j ->
                        val item = items.getJSONObject(j)
                        WearItem(
                            id = item.getString("id"),
                            name = item.optString("name"),
                            quantity = item.optDouble("quantity", 0.0),
                            unit = item.optString("unit"),
                            checked = item.optBoolean("checked", false),
                        )
                    },
                )
            },
        )
    }.getOrNull()

    fun encodeAction(action: WearAction): String = JSONObject().apply {
        put("actionId", action.actionId)
        put("createdAt", action.createdAt)
        when (action) {
            is WearAction.SetChecked -> {
                put("type", TYPE_SET_CHECKED)
                put("itemId", action.itemId)
                put("checked", action.checked)
            }
            is WearAction.DeleteItems -> {
                put("type", TYPE_DELETE_ITEMS)
                put("itemIds", JSONArray(action.itemIds))
            }
        }
    }.toString()

    /** `null` bei kaputtem JSON oder unbekanntem Typ. */
    fun decodeAction(json: String): WearAction? = runCatching {
        val obj = JSONObject(json)
        val actionId = obj.getString("actionId")
        val createdAt = obj.getLong("createdAt")
        when (obj.getString("type")) {
            TYPE_SET_CHECKED -> WearAction.SetChecked(
                actionId = actionId,
                createdAt = createdAt,
                itemId = obj.getString("itemId"),
                checked = obj.getBoolean("checked"),
            )
            TYPE_DELETE_ITEMS -> {
                val ids = obj.getJSONArray("itemIds")
                WearAction.DeleteItems(
                    actionId = actionId,
                    createdAt = createdAt,
                    itemIds = (0 until ids.length()).map { ids.getString(it) },
                )
            }
            else -> null
        }
    }.getOrNull()

    private const val TYPE_SET_CHECKED = "set_checked"
    private const val TYPE_DELETE_ITEMS = "delete_items"
}
