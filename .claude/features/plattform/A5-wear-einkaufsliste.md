# Wear-Einkaufsliste (Galaxy Watch 4) — Implementierungsplan

> **Für den ausführenden Agenten:** Arbeite die Tasks **strikt der Reihe nach** ab. Jeder Task
> endet mit einem Prüfbefehl und einem Commit. Code-Blöcke sind **wörtlich** zu übernehmen — sie
> wurden am 2026-12-05 in einem Probe-Build vollständig kompiliert und getestet. Wenn ein
> Prüfbefehl nicht das erwartete Ergebnis liefert: **STOPP**, Fehlermeldung lesen, nur den
> betroffenen Schritt korrigieren. Keine eigenen Verbesserungen, keine Umbenennungen, keine
> zusätzlichen Features. Entscheidungen unten sind mit dem Nutzer geklärt und **nicht neu zu
> verhandeln**.

**Aufgabe im Feature-Plan:** [plattform/plan.md](plan.md) → **A5**

**Ziel:** Beim Einkaufen die aktive Einkaufsliste auf der Galaxy Watch 4 sehen — Gänge
auf-/zuklappen, Produkte abhaken (durchgestrichen), erledigte Produkte löschen, alle Gänge auf/zu,
Scrollen mit der Lünette — auch ohne Verbindung zum Handy (Änderungen werden nachgereicht).

**Architektur:** Handy und Uhr tauschen Daten über die Wear **Data Layer API** (Bluetooth, kein
Internet nötig). Ein neues, gemeinsames Modul `:wear-protocol` enthält Pfade, Datenmodell und
JSON-Codec. Das Handy veröffentlicht die aktive Liste als fertig sortierten **Snapshot**
(DataItem `/shopping_list`). Die Uhr schreibt jede Nutzeraktion als eigenes **Aktions-DataItem**
(`/wear_action/<uuid>`); der Data Layer puffert diese offline und liefert sie nach. Das Handy
verarbeitet die Aktion (Last-Write-Wins gegen `updatedAt`) und **löscht** das DataItem — die
Löschung ist die Quittung. Bis dahin legt die Uhr offene Aktionen als Overlay über den Snapshot.

**Tech-Stack:** Kotlin 2.1, AGP 8.7.3, Compose BOM 2024.10.01, **wear-compose 1.4.1** (neu, vorher
1.2.0), `androidx.wear:wear-ongoing` 1.1.1 (neu), play-services-wearable 18.2.0, org.json, JUnit4,
mockk.

---

## Befunde — warum umgebaut wird

| # | Befund | Folge |
|---|--------|-------|
| 1 | `:wear` hatte `applicationId = "com.helga.android.wear"`, `:app` hat `com.helga.android` | Data Layer verbindet nur Apps mit **gleichem Paketnamen und gleicher Signatur** → die Uhr hat nie Daten bekommen („Warte auf Handy…") |
| 2 | CI baute/lud nur `app-debug.apk` | Nutzer kam über seinen Installationsweg (CI-Artefakt) gar nicht an die Uhr-APK |
| 3 | wear-compose 1.2.0 ohne Rotary-Code | Lünette scrollte nicht. Ab 1.4.0 hat `ScalingLazyColumn` Rotary standardmäßig eingebaut |
| 4 | Abhaken per `MessageClient` „toggle" | Ohne Verbindung verloren; nicht idempotent (doppelte Zustellung schaltet zurück) |
| 5 | Uhr sortierte Gänge alphabetisch | Andere Reihenfolge als am Handy (Markt-Reihenfolge) |
| 6 | Auf-/Zuklappen, Durchstreichen, Löschen, Alle auf/zu fehlten | Ziel nicht erfüllt |
| 7 | Kein Neuladen bei Rückkehr in die App; kein Server-Sync-Anstoß nach Uhr-Haken | Veraltete Anzeige, verzögerter Sync |

## Entscheidungen (Interview 2026-12-05)

| Thema | Entscheidung |
|-------|-------------|
| Offline | Uhr speichert Liste lokal (Data Layer) und puffert Abhaken/Löschen bis zur Wiederverbindung |
| Installation | CI liefert zusätzlich `wear-debug.apk`; Anleitung für PC (adb) **und** Handy (Installer-App) |
| Welche Liste | Die zuletzt am Handy geöffnete Liste; das Handy merkt sie sich ebenfalls über Neustarts (Fallback: Standardliste → erste Liste) |
| Gang-Reihenfolge | Wie am Handy: Reihenfolge des aktiven Markts, unbekannte Gänge danach, „Ohne Gang" zuletzt |
| Start-Zustand | Alle Gänge zugeklappt; Kopf zeigt „N offen" |
| Gang fertig | Klappt automatisch zu (mit Vibration), Häkchen-Symbol + „Erledigt" |
| Abgehakte Produkte | Bleiben an ihrer Stelle, durchgestrichen |
| Löschen | Button oben, Bestätigungsdialog, deaktiviert wenn nichts abgehakt |
| Extras | Ongoing Activity „Einkauf läuft" (Start beim ersten Haken, Ende wenn nichts offen / nach 3 h); Vibration beim Abhaken; Menge + Einheit anzeigen |
| Auf/Zu merken | Ja, pro Liste, über App-Neustarts |
| Umfang | Nur die Liste — keine Kachel, kein Hinzufügen per Sprache |

## Dateiübersicht

**Neu**
- `wear-protocol/build.gradle.kts`
- `wear-protocol/src/main/kotlin/com/helga/android/wearprotocol/WearProtocol.kt`
- `wear-protocol/src/test/kotlin/com/helga/android/wearprotocol/WearProtocolTest.kt`
- `app/src/main/kotlin/com/helga/android/data/repository/ShoppingListOrdering.kt`
- `app/src/main/kotlin/com/helga/android/data/wear/WearSnapshotBuilder.kt`
- `app/src/main/kotlin/com/helga/android/data/wear/WearListenerService.kt` (ersetzt `WearMessageListenerService.kt`)
- `app/src/test/kotlin/com/helga/android/ShoppingListOrderingTest.kt`
- `app/src/test/kotlin/com/helga/android/WearSnapshotBuilderTest.kt`
- `app/src/test/kotlin/com/helga/android/ShoppingRepositoryWearTest.kt`
- `wear/src/main/kotlin/com/helga/android/wear/WearListLogic.kt`
- `wear/src/main/kotlin/com/helga/android/wear/ExpandedAislesStore.kt`
- `wear/src/main/kotlin/com/helga/android/wear/ShoppingOngoingNotifier.kt`
- `wear/src/main/kotlin/com/helga/android/wear/WearShoppingViewModel.kt`
- `wear/src/main/res/drawable/ic_cart.xml`
- `wear/src/test/kotlin/com/helga/android/wear/WearListLogicTest.kt`
- `doku/wear-installation.md`

**Geändert**
- `gradle/libs.versions.toml`, `build.gradle.kts`, `settings.gradle.kts`
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt`
- `app/src/main/kotlin/com/helga/android/data/repository/ShoppingRepository.kt`
- `app/src/main/kotlin/com/helga/android/data/wear/WearSyncPublisher.kt` (komplett ersetzt)
- `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListViewModel.kt`
- `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListScreen.kt`
- `wear/build.gradle.kts`, `wear/src/main/AndroidManifest.xml`, `wear/src/main/res/values/strings.xml`
- `wear/src/main/kotlin/com/helga/android/wear/WearShoppingRepository.kt` (komplett ersetzt)
- `wear/src/main/kotlin/com/helga/android/wear/WearShoppingScreen.kt` (komplett ersetzt)
- `wear/src/main/kotlin/com/helga/android/wear/MainActivity.kt` (komplett ersetzt)
- `.github/workflows/android-ci.yml`
- `.claude/features/plattform/plan.md`, `.claude/features/README.md`

**Gelöscht**
- `app/src/main/kotlin/com/helga/android/data/wear/WearMessageListenerService.kt`

**Nicht anfassen:** `wear/src/main/kotlin/com/helga/android/wear/WearApp.kt` bleibt unverändert.
Keine Room-Entity und keine Sync-DTO ändert sich → **keine Room-Migration**.

---

## Umgebung (vor Task 1)

Gradle braucht ein Android SDK (Plattform 35). Prüfen:

```bash
echo "$ANDROID_HOME"; ls "$ANDROID_HOME/platforms" 2>/dev/null
```

Ist nichts vorhanden, SDK einmalig in ein Arbeitsverzeichnis außerhalb des Repos installieren
(`$SDK` frei wählbar, z. B. ein Scratch-Ordner):

```bash
SDK=/pfad/zum/scratch/android-sdk
mkdir -p $SDK/cmdline-tools && cd $SDK
curl -sSL -o cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip -q -o cmdtools.zip -d cmdline-tools && mv cmdline-tools/cmdline-tools cmdline-tools/latest && rm cmdtools.zip
yes | cmdline-tools/latest/bin/sdkmanager --sdk_root=$SDK --licenses > /dev/null
cmdline-tools/latest/bin/sdkmanager --sdk_root=$SDK "platforms;android-35" "build-tools;35.0.0" "platform-tools"
export ANDROID_HOME=$SDK
```

`ANDROID_HOME` muss in **jeder** Shell gesetzt sein, in der `./gradlew` läuft. Alle Befehle unten
laufen im Repo-Wurzelverzeichnis. Ein Gradle-Lauf dauert beim ersten Mal mehrere Minuten.

Ausgangslage prüfen (muss grün sein, bevor du etwas änderst):

```bash
./gradlew :app:testDebugUnitTest :wear:assembleDebug --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`.

---

## Task 1: Version Catalog und Root-Build

**Dateien:** `gradle/libs.versions.toml`, `build.gradle.kts`

**Schritt 1** — `gradle/libs.versions.toml`, Abschnitt `[versions]`. Ersetze

```toml
wearCompose = "1.2.0"
```

durch

```toml
wearCompose = "1.4.1"
wearOngoing = "1.1.1"
```

**Schritt 2** — gleiche Datei, Abschnitt `[libraries]`. Füge **direkt vor** der Zeile
`google-play-services-wearable = { ... }` ein:

```toml
androidx-wear-ongoing = { group = "androidx.wear", name = "wear-ongoing", version.ref = "wearOngoing" }
androidx-compose-material-icons-core = { group = "androidx.compose.material", name = "material-icons-core" }
```

(`material-icons-core` hat absichtlich keine Version — sie kommt aus dem Compose-BOM.)

**Schritt 3** — gleiche Datei, Abschnitt `[plugins]`. Füge **direkt nach** der Zeile
`android-test = { id = "com.android.test", version.ref = "agp" }` ein:

```toml
android-library = { id = "com.android.library", version.ref = "agp" }
```

**Schritt 4** — `build.gradle.kts` (Wurzel). Füge nach
`alias(libs.plugins.android.application) apply false` ein:

```kotlin
    alias(libs.plugins.android.library) apply false
```

**Prüfen:**

```bash
./gradlew :app:assembleDebug :wear:assembleDebug --no-daemon
```

Erwartet: `BUILD SUCCESSFUL` (der alte Uhr-Code kompiliert auch mit wear-compose 1.4.1 — geprüft).

**Commit:** `Wear: wear-compose 1.4.1, wear-ongoing und Library-Plugin im Version Catalog`

---

## Task 2: Modul `:wear-protocol` (gemeinsamer Vertrag Handy ↔ Uhr)

**Dateien:** `settings.gradle.kts`, `wear-protocol/build.gradle.kts`,
`wear-protocol/src/main/kotlin/com/helga/android/wearprotocol/WearProtocol.kt`,
`wear-protocol/src/test/kotlin/com/helga/android/wearprotocol/WearProtocolTest.kt`

**Schritt 1** — `settings.gradle.kts`: nach `include(":wear")` einfügen:

```kotlin
include(":wear-protocol")
```

**Schritt 2** — `wear-protocol/build.gradle.kts` anlegen:

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// Gemeinsamer Vertrag zwischen Handy-App (:app) und Uhr-App (:wear): Data-Layer-Pfade,
// Datenmodell und JSON-Codec. Reines Kotlin + org.json, keine Compose-/Hilt-/Room-Abhängigkeit.
android {
    namespace = "com.helga.android.wearprotocol"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        getByName("main") { kotlin.srcDirs("src/main/kotlin") }
        getByName("test") { kotlin.srcDirs("src/test/kotlin") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation(libs.junit4)
    // org.json steckt im Android-Framework, in JVM-Unit-Tests aber nur als Stub — echte Implementierung.
    testImplementation(libs.org.json)
}
```

**Schritt 3** — Test zuerst: `wear-protocol/src/test/kotlin/com/helga/android/wearprotocol/WearProtocolTest.kt`

```kotlin
package com.helga.android.wearprotocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearProtocolTest {

    private val milk = WearItem("i1", "Milch", 1.0, "l", checked = false)
    private val cheese = WearItem("i2", "Käse", 200.0, "g", checked = true)
    private val apple = WearItem("i3", "Äpfel", 6.0, "Stk", checked = false)

    private val snapshot = WearSnapshot(
        listId = "L1",
        listName = "Wocheneinkauf",
        aisles = listOf(
            WearAisle("Kühlregal", listOf(milk, cheese)),
            WearAisle("", listOf(apple)),
        ),
    )

    @Test
    fun `snapshot roundtrip keeps order and values`() {
        val decoded = WearCodec.decodeSnapshot(WearCodec.encodeSnapshot(snapshot))
        assertEquals(snapshot, decoded)
    }

    @Test
    fun `broken snapshot json decodes to null`() {
        assertNull(WearCodec.decodeSnapshot("{not json"))
        assertNull(WearCodec.decodeSnapshot("""{"listName":"x"}"""))
    }

    @Test
    fun `set checked action roundtrip`() {
        val action = WearAction.SetChecked("a1", 1_000L, "i1", checked = true)
        assertEquals(action, WearCodec.decodeAction(WearCodec.encodeAction(action)))
    }

    @Test
    fun `delete action roundtrip`() {
        val action = WearAction.DeleteItems("a2", 2_000L, listOf("i1", "i2"))
        assertEquals(action, WearCodec.decodeAction(WearCodec.encodeAction(action)))
    }

    @Test
    fun `unknown action type decodes to null`() {
        assertNull(WearCodec.decodeAction("""{"actionId":"a","createdAt":1,"type":"explode"}"""))
    }

    @Test
    fun `pending actions are applied in createdAt order`() {
        val uncheck = WearAction.SetChecked("a2", 2_000L, "i1", checked = false)
        val check = WearAction.SetChecked("a1", 1_000L, "i1", checked = true)
        val result = snapshot.withPending(listOf(uncheck, check))
        assertEquals(false, result.aisles[0].items[0].checked)
    }

    @Test
    fun `pending delete removes items and empty aisles`() {
        val delete = WearAction.DeleteItems("a1", 1_000L, listOf("i3"))
        val result = snapshot.withPending(listOf(delete))
        assertEquals(listOf("Kühlregal"), result.aisles.map { it.name })
    }

    @Test
    fun `no pending actions returns same snapshot`() {
        assertEquals(snapshot, snapshot.withPending(emptyList()))
    }
}
```

**Schritt 4** — Test laufen lassen, er muss **fehlschlagen** (Klassen fehlen noch):

```bash
./gradlew :wear-protocol:testDebugUnitTest --no-daemon
```

Erwartet: `BUILD FAILED` mit `Unresolved reference` (z. B. `WearItem`).

**Schritt 5** — Implementierung: `wear-protocol/src/main/kotlin/com/helga/android/wearprotocol/WearProtocol.kt`

```kotlin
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
```

**Prüfen:**

```bash
./gradlew :wear-protocol:testDebugUnitTest --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, 8 Tests grün
(`wear-protocol/build/test-results/testDebugUnitTest/*.xml` → `tests="8" failures="0" errors="0"`).

**Commit:** `Wear: gemeinsames Modul :wear-protocol mit Pfaden, Modell und JSON-Codec`

---

## Task 3: Handy — gemeinsame Regeln für aktive Liste und Gang-Reihenfolge

Handy-Tab und Uhr müssen **dieselbe** Liste in **derselben** Gang-Reihenfolge zeigen. Beide
Regeln werden deshalb als reine Funktionen herausgezogen.

**Dateien:** `app/src/main/kotlin/com/helga/android/data/repository/ShoppingListOrdering.kt`,
`app/src/test/kotlin/com/helga/android/ShoppingListOrderingTest.kt`

**Schritt 1** — Test zuerst: `app/src/test/kotlin/com/helga/android/ShoppingListOrderingTest.kt`

```kotlin
package com.helga.android

import com.helga.android.data.repository.resolveActiveListId
import com.helga.android.data.repository.sortAisleNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingListOrderingTest {

    private val ids = listOf("A", "B", "C")

    @Test
    fun `selected list wins`() {
        assertEquals("C", resolveActiveListId(ids, selectedId = "C", lastId = "B", defaultId = "A"))
    }

    @Test
    fun `last list wins over default`() {
        assertEquals("B", resolveActiveListId(ids, selectedId = null, lastId = "B", defaultId = "A"))
    }

    @Test
    fun `deleted last list falls back to default`() {
        assertEquals("A", resolveActiveListId(ids, selectedId = null, lastId = "X", defaultId = "A"))
    }

    @Test
    fun `blank ids fall back to first list`() {
        assertEquals("A", resolveActiveListId(listOf("A", "B"), selectedId = null, lastId = "", defaultId = ""))
    }

    @Test
    fun `no lists gives null`() {
        assertNull(resolveActiveListId(emptyList(), selectedId = "A", lastId = "A", defaultId = "A"))
    }

    @Test
    fun `aisles follow store order, unknown next, no aisle last`() {
        val sorted = sortAisleNames(
            names = listOf("", "Getränke", "Kühlregal", "Obst"),
            aisleSortMap = mapOf("Obst" to 0, "Kühlregal" to 1),
        )
        assertEquals(listOf("Obst", "Kühlregal", "Getränke", ""), sorted)
    }
}
```

**Schritt 2** — Implementierung: `app/src/main/kotlin/com/helga/android/data/repository/ShoppingListOrdering.kt`

```kotlin
package com.helga.android.data.repository

/**
 * Welche Einkaufsliste ist aktiv? Gemeinsame Regel für den Einkaufslisten-Tab
 * (`ShoppingListViewModel`) und die Uhr (`WearSyncPublisher`), damit beide dieselbe Liste zeigen.
 *
 * Reihenfolge: gerade gewählt → zuletzt gewählt (persistiert) → Standardliste → erste Liste.
 * Leere oder nicht (mehr) existierende IDs werden übersprungen.
 */
fun resolveActiveListId(
    listIds: List<String>,
    selectedId: String?,
    lastId: String?,
    defaultId: String?,
): String? = sequenceOf(selectedId, lastId, defaultId)
    .firstOrNull { !it.isNullOrBlank() && it in listIds }
    ?: listIds.firstOrNull()

/**
 * Sortiert Gang-Namen in Markt-Reihenfolge ([aisleSortMap]: Gang-Name → sortOrder des aktiven
 * Markts). Gänge ohne Markt-Eintrag folgen danach, „Ohne Gang" (leerer Name) steht ganz am Ende.
 * Stabil: Bei Gleichstand bleibt die Eingabereihenfolge erhalten.
 */
fun sortAisleNames(names: Collection<String>, aisleSortMap: Map<String, Int>): List<String> =
    names.sortedWith(
        compareBy { aisleSortMap[it] ?: if (it.isBlank()) Int.MAX_VALUE else Int.MAX_VALUE - 1 }
    )
```

Hinweis: `sortAisleNames` ist **exakt** die Sortierung, die bisher inline in
`ShoppingListScreen.kt` stand (Task 4 stellt den Screen darauf um).

**Prüfen:**

```bash
./gradlew :app:testDebugUnitTest --tests "com.helga.android.ShoppingListOrderingTest" --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, 6 Tests grün.

**Commit:** `Einkaufsliste: Regeln für aktive Liste und Gang-Reihenfolge herausziehen`

---

## Task 4: Handy — zuletzt geöffnete Liste merken

**Dateien:** `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt`,
`app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListViewModel.kt`,
`app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListScreen.kt`

**Schritt 1** — `AppPreferences.kt`: direkt **nach** der Zeile

```kotlin
    val defaultShoppingListId: Flow<String> = ds.data.map { it[KEY_DEFAULT_SHOPPING_LIST_ID].orEmpty() }
```

einfügen:

```kotlin

    /** Zuletzt im Einkaufslisten-Tab gewählte Liste — Handy und Uhr zeigen diese Liste. */
    val lastShoppingListId: Flow<String> = ds.data.map { it[KEY_LAST_SHOPPING_LIST_ID].orEmpty() }
```

**Schritt 2** — `AppPreferences.kt`: direkt **vor** `suspend fun saveThemeMode(mode: String) {` einfügen:

```kotlin
    suspend fun saveLastShoppingListId(listId: String) {
        ds.edit {
            if (listId.isBlank()) it.remove(KEY_LAST_SHOPPING_LIST_ID)
            else it[KEY_LAST_SHOPPING_LIST_ID] = listId
        }
    }

```

**Schritt 3** — `AppPreferences.kt`, Funktion `clearConnection()`: nach
`it.remove(KEY_DEFAULT_SHOPPING_LIST_ID)` einfügen:

```kotlin
            it.remove(KEY_LAST_SHOPPING_LIST_ID)
```

**Schritt 4** — `AppPreferences.kt`, `companion object`: nach
`val KEY_DEFAULT_SHOPPING_LIST_ID = stringPreferencesKey("default_shopping_list_id")` einfügen:

```kotlin
        val KEY_LAST_SHOPPING_LIST_ID = stringPreferencesKey("last_shopping_list_id")
```

**Schritt 5** — `ShoppingListViewModel.kt`: Import ergänzen (nach
`import com.helga.android.data.repository.ShoppingRepository`):

```kotlin
import com.helga.android.data.repository.resolveActiveListId
```

**Schritt 6** — `ShoppingListViewModel.kt`: ersetze

```kotlin
    val activeListId: StateFlow<String?> = combine(
        lists,
        _activeListId,
        preferences.defaultShoppingListId,
    ) { lists, selected, defaultId ->
        selected ?: lists.firstOrNull { it.id == defaultId }?.id ?: lists.firstOrNull()?.id
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
```

durch

```kotlin
    val activeListId: StateFlow<String?> = combine(
        lists,
        _activeListId,
        preferences.lastShoppingListId,
        preferences.defaultShoppingListId,
    ) { lists, selected, lastId, defaultId ->
        resolveActiveListId(
            listIds = lists.map { it.id },
            selectedId = selected,
            lastId = lastId,
            defaultId = defaultId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
```

**Schritt 7** — `ShoppingListViewModel.kt`: ersetze

```kotlin
    fun selectList(id: String) {
        _activeListId.value = id
    }
```

durch

```kotlin
    fun selectList(id: String) {
        _activeListId.value = id
        viewModelScope.launch { preferences.saveLastShoppingListId(id) }
    }
```

**Schritt 8** — `ShoppingListViewModel.kt`, Funktion `createList`: nach der Zeile
`_activeListId.value = id` (innerhalb von `createList`!) einfügen:

```kotlin
            preferences.saveLastShoppingListId(id)
```

**Schritt 9** — `ShoppingListScreen.kt`: Import ergänzen (alphabetisch bei den
`com.helga.android…`-Importen):

```kotlin
import com.helga.android.data.repository.sortAisleNames
```

und ersetze

```kotlin
                        val sortedAisles = remember(itemsByAisle, aisleSortMap) {
                            itemsByAisle.keys.sortedWith(
                                compareBy {
                                    aisleSortMap[it] ?: if (it.isBlank()) Int.MAX_VALUE else Int.MAX_VALUE - 1
                                }
                            )
                        }
```

durch

```kotlin
                        val sortedAisles = remember(itemsByAisle, aisleSortMap) {
                            sortAisleNames(itemsByAisle.keys, aisleSortMap)
                        }
```

**Prüfen:**

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, alle bestehenden Tests weiterhin grün.

**Commit:** `Einkaufsliste: zuletzt geöffnete Liste über App-Neustarts merken`

---

## Task 5: Handy — Snapshot für die Uhr bauen

**Dateien:** `app/build.gradle.kts`, `app/src/main/kotlin/com/helga/android/data/wear/WearSnapshotBuilder.kt`,
`app/src/test/kotlin/com/helga/android/WearSnapshotBuilderTest.kt`

**Schritt 1** — `app/build.gradle.kts`, ganz unten im `dependencies`-Block nach
`implementation(libs.google.play.services.wearable)` einfügen:

```kotlin
    implementation(project(":wear-protocol"))
```

**Schritt 2** — Test zuerst: `app/src/test/kotlin/com/helga/android/WearSnapshotBuilderTest.kt`

```kotlin
package com.helga.android

import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.wear.buildWearSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearSnapshotBuilderTest {

    private val list = ShoppingListEntity(id = "L1", name = "Wocheneinkauf")

    private fun item(id: String, aisle: String, checked: Int = 0, deleted: Int = 0) =
        ShoppingItemEntity(id = id, listId = "L1", name = id, aisle = aisle, isChecked = checked, deleted = deleted)

    @Test
    fun `no list gives null`() {
        assertNull(buildWearSnapshot(null, emptyList(), emptyMap()))
    }

    @Test
    fun `aisles sorted by store order and items keep dao order`() {
        val snapshot = requireNotNull(buildWearSnapshot(
            list = list,
            items = listOf(item("k1", "Kühlregal"), item("o1", "Obst"), item("k2", "Kühlregal", checked = 1), item("x", "")),
            aisleSortMap = mapOf("Obst" to 0, "Kühlregal" to 1),
        ))
        assertEquals(listOf("Obst", "Kühlregal", ""), snapshot.aisles.map { it.name })
        assertEquals(listOf("k1", "k2"), snapshot.aisles[1].items.map { it.id })
        assertEquals(true, snapshot.aisles[1].items[1].checked)
    }

    @Test
    fun `deleted items are left out`() {
        val snapshot = requireNotNull(buildWearSnapshot(list, listOf(item("a", "Obst", deleted = 1)), emptyMap()))
        assertEquals(emptyList<Any>(), snapshot.aisles)
    }
}
```

**Schritt 3** — Implementierung: `app/src/main/kotlin/com/helga/android/data/wear/WearSnapshotBuilder.kt`

```kotlin
package com.helga.android.data.wear

import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.repository.sortAisleNames
import com.helga.android.wearprotocol.WearAisle
import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot

/**
 * Baut den Snapshot für die Uhr: Gänge in derselben Reihenfolge wie im Einkaufslisten-Tab
 * ([sortAisleNames]), Produkte innerhalb eines Gangs in DAO-Reihenfolge (sortOrder, Name).
 * Gelöschte Items fallen weg. `null`, wenn es keine Liste gibt.
 */
fun buildWearSnapshot(
    list: ShoppingListEntity?,
    items: List<ShoppingItemEntity>,
    aisleSortMap: Map<String, Int>,
): WearSnapshot? {
    if (list == null) return null
    val byAisle = items.filter { it.deleted == 0 }.groupBy { it.aisle }
    return WearSnapshot(
        listId = list.id,
        listName = list.name,
        aisles = sortAisleNames(byAisle.keys, aisleSortMap).map { aisle ->
            WearAisle(
                name = aisle,
                items = byAisle.getValue(aisle).map { item ->
                    WearItem(
                        id = item.id,
                        name = item.name,
                        quantity = item.quantity,
                        unit = item.unit,
                        checked = item.isChecked == 1,
                    )
                },
            )
        },
    )
}
```

**Prüfen:**

```bash
./gradlew :app:testDebugUnitTest --tests "com.helga.android.WearSnapshotBuilderTest" --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, 3 Tests grün.

**Commit:** `Wear: Snapshot der aktiven Liste in Markt-Reihenfolge bauen`

---

## Task 6: Handy — Uhr-Aktionen mit Last-Write-Wins übernehmen

**Warum `updatedAt = changedAt` statt `now()`:** Die Guideline `sync-patterns.md` verlangt
`updatedAt = System.currentTimeMillis()`. Hier ist der Zeitpunkt der Änderung aber der Moment des
Antippens **auf der Uhr** (`changedAt`), nicht der Moment der Nachlieferung. Nur so bleiben mehrere
offline gepufferte Uhr-Aktionen untereinander richtig geordnet, und eine spät nachgelieferte
Uhr-Aktion überschreibt keine neuere Handy-Änderung. Der Server zieht Änderungen über eine
Commit-Sequenz (`server/app/sync.py`, `pull_since`), nicht über `updated_at` — ein Zeitstempel in
der Vergangenheit geht dadurch beim Sync nicht verloren.

**Dateien:** `app/src/main/kotlin/com/helga/android/data/repository/ShoppingRepository.kt`,
`app/src/test/kotlin/com/helga/android/ShoppingRepositoryWearTest.kt`

**Schritt 1** — Test zuerst: `app/src/test/kotlin/com/helga/android/ShoppingRepositoryWearTest.kt`

```kotlin
package com.helga.android

import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.repository.ShoppingRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingRepositoryWearTest {

    private val dao = mockk<ShoppingDao>(relaxed = true)
    private val repository = ShoppingRepository(dao, mockk(relaxed = true), mockk(relaxed = true))

    private fun item(id: String, updatedAt: Long, checked: Int = 0, deleted: Int = 0) =
        ShoppingItemEntity(id = id, listId = "L1", name = id, isChecked = checked, updatedAt = updatedAt, deleted = deleted)

    @Test
    fun `newer watch check is applied with watch timestamp`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 100L)
        val saved = slot<ShoppingItemEntity>()
        coEvery { dao.upsertItem(capture(saved)) } returns Unit

        assertTrue(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        assertEquals(1, saved.captured.isChecked)
        assertEquals(200L, saved.captured.updatedAt)
        assertEquals(1, saved.captured.dirty)
    }

    @Test
    fun `older watch check is ignored`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 300L)
        assertFalse(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }

    @Test
    fun `unchanged state is not written`() = runTest {
        coEvery { dao.findItemById("a") } returns item("a", updatedAt = 100L, checked = 1)
        assertFalse(repository.applyWearChecked("a", checked = true, changedAt = 200L))
        coVerify(exactly = 0) { dao.upsertItem(any()) }
    }

    @Test
    fun `watch delete skips items changed later on phone`() = runTest {
        coEvery { dao.findItemById("old") } returns item("old", updatedAt = 100L, checked = 1)
        coEvery { dao.findItemById("new") } returns item("new", updatedAt = 900L, checked = 1)
        coEvery { dao.findItemById("gone") } returns null
        val saved = slot<List<ShoppingItemEntity>>()
        coEvery { dao.upsertItems(capture(saved)) } returns Unit

        assertEquals(1, repository.applyWearDelete(listOf("old", "new", "gone"), changedAt = 500L))
        assertEquals(listOf("old"), saved.captured.map { it.id })
        assertEquals(1, saved.captured.single().deleted)
        assertEquals(500L, saved.captured.single().updatedAt)
    }
}
```

**Schritt 2** — `ShoppingRepository.kt`: direkt **vor** `suspend fun softDeleteItem(item: ShoppingItemEntity) {`
einfügen:

```kotlin
    /**
     * Übernimmt einen Haken von der Uhr. Last-Write-Wins: nur wenn [changedAt] (Zeitpunkt des
     * Antippens auf der Uhr) neuer ist als der lokale Stand — so überschreibt ein verspätet
     * nachgelieferter Uhr-Haken keine neuere Änderung vom Handy. [changedAt] wird zum neuen
     * `updatedAt`, damit mehrere gepufferte Uhr-Aktionen untereinander richtig geordnet bleiben.
     * @return true, wenn sich etwas geändert hat.
     */
    suspend fun applyWearChecked(itemId: String, checked: Boolean, changedAt: Long): Boolean {
        val item = shoppingDao.findItemById(itemId) ?: return false
        val newValue = if (checked) 1 else 0
        if (item.deleted == 1 || changedAt <= item.updatedAt || item.isChecked == newValue) return false
        shoppingDao.upsertItem(item.copy(isChecked = newValue, updatedAt = changedAt, dirty = 1))
        return true
    }

    /**
     * Löscht (soft) die von der Uhr gemeldeten Produkte — nur die, die seit [changedAt] am Handy
     * nicht mehr geändert wurden (gleiche LWW-Regel wie [applyWearChecked]).
     * @return Anzahl gelöschter Produkte.
     */
    suspend fun applyWearDelete(itemIds: List<String>, changedAt: Long): Int {
        val toDelete = itemIds
            .mapNotNull { shoppingDao.findItemById(it) }
            .filter { it.deleted == 0 && changedAt > it.updatedAt }
        if (toDelete.isNotEmpty()) {
            shoppingDao.upsertItems(toDelete.map { it.copy(deleted = 1, updatedAt = changedAt, dirty = 1) })
        }
        return toDelete.size
    }
```

**Prüfen:**

```bash
./gradlew :app:testDebugUnitTest --tests "com.helga.android.ShoppingRepositoryWearTest" --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, 4 Tests grün.

**Commit:** `Einkaufsliste: Haken und Löschungen von der Uhr per Last-Write-Wins übernehmen`

---

## Task 7: Handy — Publisher und Listener-Service umstellen

**Dateien:** `app/src/main/kotlin/com/helga/android/data/wear/WearSyncPublisher.kt` (komplett ersetzen),
`app/src/main/kotlin/com/helga/android/data/wear/WearListenerService.kt` (neu),
`app/src/main/kotlin/com/helga/android/data/wear/WearMessageListenerService.kt` (löschen),
`app/src/main/AndroidManifest.xml`

**Schritt 1** — alten Service löschen:

```bash
git rm app/src/main/kotlin/com/helga/android/data/wear/WearMessageListenerService.kt
```

**Schritt 2** — `WearSyncPublisher.kt` **komplett** ersetzen durch:

```kotlin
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
```

**Schritt 3** — `WearListenerService.kt` anlegen:

```kotlin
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
```

**Schritt 4** — `app/src/main/AndroidManifest.xml`: den kompletten bisherigen Block ab dem
Kommentar `<!-- Empfängt Abhak-Nachrichten von der Wear-App …` bis einschließlich des zugehörigen
`</service>` ersetzen durch:

```xml
        <!-- Verarbeitet Aktionen der Uhr-App (Haken, Löschen) und Snapshot-Anfragen,
             siehe WearPaths im :wear-protocol-Modul. -->
        <service
            android:name=".data.wear.WearListenerService"
            android:exported="true">
            <intent-filter>
                <action android:name="com.google.android.gms.wearable.DATA_CHANGED" />
                <data
                    android:host="*"
                    android:pathPrefix="/wear_action"
                    android:scheme="wear" />
            </intent-filter>
            <intent-filter>
                <action android:name="com.google.android.gms.wearable.MESSAGE_RECEIVED" />
                <data
                    android:host="*"
                    android:pathPrefix="/request_snapshot"
                    android:scheme="wear" />
            </intent-filter>
        </service>
```

(`HelgaApp.kt` startet den Publisher bereits mit `wearSyncPublisher.start()` — dort nichts ändern.)

**Prüfen:**

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
grep -rn "WearMessageListenerService\|toggle_item" app/src
```

Erwartet: `BUILD SUCCESSFUL`; `grep` findet **nichts**.

**Commit:** `Wear: Handy veröffentlicht sortierten Snapshot und verarbeitet gepufferte Uhr-Aktionen`

---

## Task 8: Uhr — Build-Konfiguration, Manifest, Ressourcen

> ⚠️ **Wichtigster Fix des ganzen Plans:** `applicationId` der Uhr muss `com.helga.android` sein —
> identisch mit `:app`. Ohne das funktioniert der Data Layer nicht.

**Dateien:** `wear/build.gradle.kts`, `wear/src/main/AndroidManifest.xml`,
`wear/src/main/res/values/strings.xml`, `wear/src/main/res/drawable/ic_cart.xml`

**Schritt 1** — `wear/build.gradle.kts`: ersetze

```kotlin
        applicationId = "com.helga.android.wear"
```

durch

```kotlin
        // MUSS identisch mit der applicationId von :app sein (inkl. Debug-Suffix unten): Der Wear
        // Data Layer verbindet nur Apps mit gleichem Paketnamen und gleicher Signatur.
        applicationId = "com.helga.android"
```

**Nicht** ändern: `namespace = "com.helga.android.wear"` und `applicationIdSuffix = ".debug"`
bleiben, wie sie sind.

**Schritt 2** — `wear/build.gradle.kts`, Block `sourceSets`: ersetze

```kotlin
        getByName("main") {
            kotlin.srcDirs("src/main/kotlin")
        }
```

durch

```kotlin
        getByName("main") {
            kotlin.srcDirs("src/main/kotlin")
        }
        getByName("test") {
            kotlin.srcDirs("src/test/kotlin")
        }
```

**Schritt 3** — `wear/build.gradle.kts`, im `release { … }`-Block als erste Zeilen einfügen:

```kotlin
            // Gleiche Signatur wie :app (siehe dort) — Voraussetzung für den Data Layer.
            signingConfig = signingConfigs.getByName("debug")
```

**Schritt 4** — `wear/build.gradle.kts`, `dependencies`: nach
`implementation(libs.androidx.wear.compose.material)` einfügen:

```kotlin
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.wear.ongoing)
```

im Kommentar darunter `WearMessageListenerService` durch `WearListenerService` ersetzen, und
nach `implementation(libs.kotlinx.coroutines.play.services)` einfügen:

```kotlin
    implementation(project(":wear-protocol"))

    testImplementation(libs.junit4)
```

**Schritt 5** — `wear/src/main/AndroidManifest.xml`: nach
`<uses-feature android:name="android.hardware.type.watch" />` einfügen:

```xml

    <!-- Ongoing Activity „Einkauf läuft" (Rückkehr zur Liste per Tipp aufs Zifferblatt-Symbol). -->
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

**Schritt 6** — `wear/src/main/res/values/strings.xml` komplett ersetzen durch:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">Helga</string>
    <string name="wear_loading">Lade…</string>
    <string name="wear_no_list">Keine Liste</string>
    <string name="wear_no_items">Keine Einträge</string>
    <string name="wear_no_phone">Warte auf Handy…</string>
    <string name="wear_offline">Handy nicht verbunden – Änderungen werden nachgereicht</string>
    <string name="wear_aisle_none">Ohne Gang</string>
    <string name="wear_aisle_done">Erledigt</string>
    <string name="wear_open_items">%1$d offen</string>
    <string name="wear_delete_checked">Erledigte löschen</string>
    <string name="wear_expand_all">Alle aufklappen</string>
    <string name="wear_collapse_all">Alle zuklappen</string>
    <string name="wear_cancel">Abbrechen</string>
    <string name="wear_confirm_delete">Löschen</string>
    <string name="wear_channel_name">Einkauf läuft</string>
    <plurals name="wear_delete_confirm">
        <item quantity="one">%1$d erledigtes Produkt löschen?</item>
        <item quantity="other">%1$d erledigte Produkte löschen?</item>
    </plurals>
</resources>
```

**Schritt 7** — `wear/src/main/res/drawable/ic_cart.xml` anlegen (Einkaufswagen, einfarbig —
Pflicht für das Benachrichtigungs-Symbol):

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M7,18c-1.1,0 -1.99,0.9 -1.99,2S5.9,22 7,22s2,-0.9 2,-2 -0.9,-2 -2,-2zM1,2v2h2l3.6,7.59 -1.35,2.45c-0.16,0.28 -0.25,0.61 -0.25,0.96 0,1.1 0.9,2 2,2h12v-2L7.42,15c-0.14,0 -0.25,-0.11 -0.25,-0.25l0.03,-0.12 0.9,-1.63h7.45c0.75,0 1.41,-0.41 1.75,-1.03l3.58,-6.49c0.08,-0.14 0.12,-0.31 0.12,-0.48 0,-0.55 -0.45,-1 -1,-1L5.21,4l-0.94,-2L1,2zM17,18c-1.1,0 -1.99,0.9 -1.99,2s0.89,2 1.99,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" />
</vector>
```

**Prüfen:**

```bash
./gradlew :wear:assembleDebug --no-daemon
```

Erwartet: `BUILD SUCCESSFUL` (alter Uhr-Code nutzt nur Strings, die erhalten bleiben).

**Commit:** `Wear: Paketname an Handy-App angleichen (Data-Layer-Voraussetzung), Ressourcen ergänzen`

---

## Task 9: Uhr — Listen-Logik (rein, testbar)

**Dateien:** `wear/src/main/kotlin/com/helga/android/wear/WearListLogic.kt`,
`wear/src/test/kotlin/com/helga/android/wear/WearListLogicTest.kt`

**Schritt 1** — Test zuerst: `wear/src/test/kotlin/com/helga/android/wear/WearListLogicTest.kt`

```kotlin
package com.helga.android.wear

import com.helga.android.wearprotocol.WearAisle
import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearListLogicTest {

    private fun item(id: String, checked: Boolean = false) = WearItem(id, id, 1.0, "", checked)

    private val snapshot = WearSnapshot(
        listId = "L1",
        listName = "Wocheneinkauf",
        aisles = listOf(
            WearAisle("Obst", listOf(item("o1"), item("o2", checked = true))),
            WearAisle("Kühlregal", listOf(item("k1"), item("k2"))),
        ),
    )

    @Test
    fun `aisle ui counts open items and expanded state`() {
        val ui = buildAisleUi(snapshot, expanded = setOf("Kühlregal"))
        assertEquals(listOf(1, 2), ui.map { it.openCount })
        assertEquals(listOf(false, true), ui.map { it.expanded })
    }

    @Test
    fun `open count and checked ids`() {
        assertEquals(3, snapshot.openCount())
        assertEquals(listOf("o2"), snapshot.checkedItemIds())
    }

    @Test
    fun `checking last open item completes aisle`() {
        assertEquals("Obst", snapshot.aisleCompletedBy("o1"))
    }

    @Test
    fun `checking one of several open items does not complete aisle`() {
        assertNull(snapshot.aisleCompletedBy("k1"))
    }

    @Test
    fun `already checked or unknown item completes nothing`() {
        assertNull(snapshot.aisleCompletedBy("o2"))
        assertNull(snapshot.aisleCompletedBy("nope"))
    }

    @Test
    fun `toggle all collapses when any is open, else expands all`() {
        val names = listOf("Obst", "Kühlregal")
        assertEquals(emptySet<String>(), toggleAllExpanded(names, setOf("Obst")))
        assertEquals(names.toSet(), toggleAllExpanded(names, emptySet()))
    }

    @Test
    fun `quantity formatting`() {
        assertNull(formatQuantity(1.0, ""))
        assertNull(formatQuantity(0.0, "g"))
        assertEquals("500 g", formatQuantity(500.0, "g"))
        assertEquals("2", formatQuantity(2.0, ""))
        assertEquals("0,5 l", formatQuantity(0.5, "l"))
    }
}
```

**Schritt 2** — Implementierung: `wear/src/main/kotlin/com/helga/android/wear/WearListLogic.kt`

```kotlin
package com.helga.android.wear

import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot

/** Ein Gang, wie ihn die Uhr anzeigt. [name] leer = „Ohne Gang". */
data class AisleUi(
    val name: String,
    val items: List<WearItem>,
    val openCount: Int,
    val expanded: Boolean,
) {
    val done: Boolean get() = openCount == 0
}

fun buildAisleUi(snapshot: WearSnapshot, expanded: Set<String>): List<AisleUi> =
    snapshot.aisles.map { aisle ->
        AisleUi(
            name = aisle.name,
            items = aisle.items,
            openCount = aisle.items.count { !it.checked },
            expanded = aisle.name in expanded,
        )
    }

fun WearSnapshot.openCount(): Int = aisles.sumOf { aisle -> aisle.items.count { !it.checked } }

fun WearSnapshot.checkedItemIds(): List<String> =
    aisles.flatMap { aisle -> aisle.items.filter { it.checked }.map { it.id } }

/**
 * Gang, der durch das Abhaken von [itemId] komplett erledigt wird — sonst `null`
 * (auch wenn das Produkt schon abgehakt ist oder nicht existiert).
 */
fun WearSnapshot.aisleCompletedBy(itemId: String): String? {
    val aisle = aisles.firstOrNull { a -> a.items.any { it.id == itemId } } ?: return null
    val item = aisle.items.first { it.id == itemId }
    if (item.checked) return null
    return if (aisle.items.all { it.id == itemId || it.checked }) aisle.name else null
}

/** „Alle auf/zu": Ist irgendein Gang offen → alle zu, sonst alle auf. */
fun toggleAllExpanded(aisleNames: List<String>, expanded: Set<String>): Set<String> =
    if (aisleNames.any { it in expanded }) emptySet() else aisleNames.toSet()

/** „500 g", „2 Stk", „0,5 l". `null` für Menge 1 ohne Einheit oder Menge ≤ 0. */
fun formatQuantity(quantity: Double, unit: String): String? {
    if (quantity <= 0.0 || (quantity == 1.0 && unit.isBlank())) return null
    val number = if (quantity % 1.0 == 0.0) quantity.toLong().toString()
    else quantity.toString().replace('.', ',')
    return listOf(number, unit.trim()).filter { it.isNotEmpty() }.joinToString(" ")
}
```

**Prüfen:**

```bash
./gradlew :wear:testDebugUnitTest --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`, 7 Tests grün.

**Commit:** `Wear: Listen-Logik für Gänge, Zähler und Mengenanzeige`

---

## Task 10: Uhr — Auf/Zu-Speicher und Ongoing Activity

**Dateien:** `wear/src/main/kotlin/com/helga/android/wear/ExpandedAislesStore.kt`,
`wear/src/main/kotlin/com/helga/android/wear/ShoppingOngoingNotifier.kt`

**Schritt 1** — `ExpandedAislesStore.kt` anlegen:

```kotlin
package com.helga.android.wear

import android.content.Context

/** Merkt sich pro Liste, welche Gänge aufgeklappt sind (überlebt App-Neustarts). */
class ExpandedAislesStore(context: Context) {

    private val prefs = context.getSharedPreferences("wear_expanded_aisles", Context.MODE_PRIVATE)

    fun load(listId: String): Set<String> = prefs.getStringSet(listId, null)?.toSet().orEmpty()

    fun save(listId: String, expanded: Set<String>) {
        prefs.edit().putStringSet(listId, expanded).apply()
    }
}
```

**Schritt 2** — `ShoppingOngoingNotifier.kt` anlegen:

```kotlin
package com.helga.android.wear

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status

/**
 * Ongoing Activity „Einkauf läuft": Symbol am Zifferblatt bzw. in den letzten Apps, ein Tipp
 * führt zurück in die Liste. Startet beim ersten Haken, endet wenn nichts mehr offen ist oder
 * spätestens nach [TIMEOUT_MS]. Ohne Benachrichtigungs-Berechtigung passiert still nichts.
 */
class ShoppingOngoingNotifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun isActive(): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .activeNotifications.any { it.id == NOTIFICATION_ID }

    @SuppressLint("MissingPermission") // geprüft in canNotify()
    fun show(listName: String, openCount: Int) {
        if (!canNotify()) return
        ensureChannel()

        val touchIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val statusText = context.getString(R.string.wear_open_items, openCount)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cart)
            .setContentTitle(listName)
            .setContentText(statusText)
            .setContentIntent(touchIntent)
            .setOngoing(true)
            .setSilent(true)
            .setTimeoutAfter(TIMEOUT_MS)

        OngoingActivity.Builder(context, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_cart)
            .setTouchIntent(touchIntent)
            .setStatus(Status.Builder().addTemplate(statusText).build())
            .build()
            .apply(context)

        manager.notify(NOTIFICATION_ID, builder.build())
    }

    fun stop() {
        manager.cancel(NOTIFICATION_ID)
    }

    private fun canNotify(): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permissionGranted && manager.areNotificationsEnabled()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.wear_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "helga_shopping_ongoing"
        const val NOTIFICATION_ID = 1001
        const val TIMEOUT_MS = 3L * 60 * 60 * 1000 // 3 Stunden
    }
}
```

**Prüfen:**

```bash
./gradlew :wear:assembleDebug --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`.

**Commit:** `Wear: Auf-/Zuklapp-Zustand speichern, Ongoing Activity „Einkauf läuft"`

---

## Task 11: Uhr — Repository, ViewModel, Screen, Activity

Diese vier Dateien hängen voneinander ab und werden **gemeinsam** ersetzt; erst danach kompiliert
das Modul wieder.

**Dateien:** `wear/src/main/kotlin/com/helga/android/wear/WearShoppingRepository.kt` (ersetzen),
`WearShoppingViewModel.kt` (neu), `WearShoppingScreen.kt` (ersetzen), `MainActivity.kt` (ersetzen)
— alle in `wear/src/main/kotlin/com/helga/android/wear/`.

**Schritt 1** — `WearShoppingRepository.kt` komplett ersetzen:

```kotlin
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
```

**Schritt 2** — `WearShoppingViewModel.kt` anlegen:

```kotlin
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
```

**Schritt 3** — `WearShoppingScreen.kt` komplett ersetzen:

```kotlin
package com.helga.android.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Checkbox
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.material.dialog.Dialog
import com.helga.android.wearprotocol.WearItem

/**
 * Einkaufsliste auf der Uhr. Lünette/Krone scrollt automatisch: `ScalingLazyColumn` bringt ab
 * wear-compose 1.4 Rotary-Unterstützung mit (Standardwert von `rotaryScrollableBehavior`).
 */
@Composable
fun WearShoppingScreen(
    state: WearUiState,
    onToggleItem: (WearItem) -> Boolean,
    onToggleAisle: (String) -> Unit,
    onToggleAll: () -> Unit,
    onDeleteChecked: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val haptics = LocalHapticFeedback.current
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title") {
                ListHeader {
                    Text(
                        text = state.listName ?: stringResource(R.string.app_name),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            when {
                !state.loaded -> item(key = "loading") { InfoText(stringResource(R.string.wear_loading)) }
                state.listName == null -> item(key = "empty") {
                    InfoText(
                        stringResource(if (state.phoneConnected) R.string.wear_no_list else R.string.wear_no_phone)
                    )
                }
                else -> {
                    if (!state.phoneConnected) {
                        item(key = "offline") { InfoText(stringResource(R.string.wear_offline)) }
                    }
                    item(key = "actions") {
                        ActionRow(
                            deleteEnabled = state.checkedCount > 0,
                            anyExpanded = state.anyExpanded,
                            onDeleteClick = { confirmDelete = true },
                            onToggleAll = onToggleAll,
                        )
                    }
                    if (state.aisles.isEmpty()) {
                        item(key = "no_items") { InfoText(stringResource(R.string.wear_no_items)) }
                    }
                    state.aisles.forEach { aisle ->
                        item(key = "aisle_${aisle.name}") {
                            AisleChip(aisle = aisle, onClick = { onToggleAisle(aisle.name) })
                        }
                        if (aisle.expanded) {
                            items(aisle.items, key = { it.id }) { item ->
                                ItemChip(
                                    item = item,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val aisleDone = onToggleItem(item)
                                        if (aisleDone) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Dialog(showDialog = confirmDelete, onDismissRequest = { confirmDelete = false }) {
        Alert(
            title = {
                Text(
                    text = pluralStringResource(R.plurals.wear_delete_confirm, state.checkedCount, state.checkedCount),
                    textAlign = TextAlign.Center,
                )
            },
            negativeButton = {
                Button(
                    onClick = { confirmDelete = false },
                    colors = ButtonDefaults.secondaryButtonColors(),
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.wear_cancel))
                }
            },
            positiveButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteChecked()
                    },
                ) {
                    Icon(Icons.Default.Check, contentDescription = stringResource(R.string.wear_confirm_delete))
                }
            },
        )
    }
}

@Composable
private fun InfoText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.caption1,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ActionRow(
    deleteEnabled: Boolean,
    anyExpanded: Boolean,
    onDeleteClick: () -> Unit,
    onToggleAll: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onDeleteClick,
            enabled = deleteEnabled,
            colors = ButtonDefaults.secondaryButtonColors(),
            modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
        ) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.wear_delete_checked))
        }
        Button(
            onClick = onToggleAll,
            colors = ButtonDefaults.secondaryButtonColors(),
            modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
        ) {
            Icon(
                imageVector = if (anyExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(if (anyExpanded) R.string.wear_collapse_all else R.string.wear_expand_all),
            )
        }
    }
}

@Composable
private fun AisleChip(aisle: AisleUi, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (aisle.done) ChipDefaults.secondaryChipColors() else ChipDefaults.primaryChipColors(),
        label = {
            Text(
                text = aisle.name.ifBlank { stringResource(R.string.wear_aisle_none) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        secondaryLabel = {
            Text(
                text = if (aisle.done) stringResource(R.string.wear_aisle_done)
                else stringResource(R.string.wear_open_items, aisle.openCount),
            )
        },
        icon = {
            Icon(
                imageVector = when {
                    aisle.done -> Icons.Default.Check
                    aisle.expanded -> Icons.Default.KeyboardArrowUp
                    else -> Icons.Default.KeyboardArrowDown
                },
                contentDescription = null, // Zustand steht im Text daneben
            )
        },
    )
}

@Composable
private fun ItemChip(item: WearItem, onClick: () -> Unit) {
    val quantity = formatQuantity(item.quantity, item.unit)
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (item.checked) ChipDefaults.childChipColors() else ChipDefaults.secondaryChipColors(),
        label = {
            Text(
                text = item.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
            )
        },
        secondaryLabel = quantity?.let { { Text(text = it) } },
        icon = { Checkbox(checked = item.checked) },
    )
}
```

Hinweise zum Screen (nicht ändern, nur verstehen):
- **Lünette:** `ScalingLazyColumn` hat ab wear-compose 1.4 `rotaryScrollableBehavior` mit
  Standardwert — **keinen** eigenen `onRotaryScrollEvent`-Code ergänzen, sonst scrollt es doppelt.
- **Berechtigungs-Launcher:** In `MainActivity` wird `rememberLauncherForActivityResult` (Compose)
  benutzt, **nicht** `registerForActivityResult` — Letzteres bricht den Release-Build
  (Lint-Fehler `InvalidFragmentVersionForActivityResult`, weil play-services eine alte
  Fragment-Version mitbringt).

**Schritt 4** — `MainActivity.kt` komplett ersetzen:

```kotlin
package com.helga.android.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.MaterialTheme

class MainActivity : ComponentActivity() {

    private val repository: WearShoppingRepository
        get() = (application as WearApp).shoppingRepository

    private val viewModel: WearShoppingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Ergebnis egal: ohne Berechtigung entfällt nur die Ongoing Activity.
            val notificationPermission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            LaunchedEffect(Unit) {
                if (needsNotificationPermission()) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            MaterialTheme {
                val state by viewModel.uiState.collectAsState()
                WearShoppingScreen(
                    state = state,
                    onToggleItem = viewModel::toggleItem,
                    onToggleAisle = viewModel::toggleAisle,
                    onToggleAll = viewModel::toggleAll,
                    onDeleteChecked = viewModel::deleteChecked,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        repository.start()
    }

    override fun onStop() {
        repository.stop()
        super.onStop()
    }

    private fun needsNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
}
```

**Prüfen:**

```bash
./gradlew :wear:testDebugUnitTest :wear:lintDebug :wear:assembleDebug :wear:assembleRelease --no-daemon
```

Erwartet: `BUILD SUCCESSFUL`. `lintDebug` meldet ein paar Warnungen (u. a. fehlendes
monochromes Launcher-Icon, redundantes Activity-Label) — das sind **Warnungen**, keine Fehler,
und bleiben so.

**Commit:** `Wear: Einkaufsliste mit aufklappbaren Gängen, Durchstreichen, Löschen und Offline-Puffer`

---

## Task 12: Gesamtprüfung — Paketname und Signatur

```bash
./gradlew :wear-protocol:testDebugUnitTest :app:testDebugUnitTest :wear:testDebugUnitTest \
  :app:lintDebug :wear:lintDebug :app:assembleDebug :wear:assembleDebug --no-daemon
BT=$ANDROID_HOME/build-tools/35.0.0
for a in app/build/outputs/apk/debug/app-debug.apk wear/build/outputs/apk/debug/wear-debug.apk; do
  $BT/aapt2 dump badging $a | head -1
  $BT/apksigner verify --print-certs $a | grep SHA-256
done
```

Erwartet:
- `BUILD SUCCESSFUL`; Testzahlen: wear-protocol 8, app 115 + 13 = **128**, wear 7 — alle grün.
- **Beide** APKs: `package: name='com.helga.android.debug'`.
- **Beide** APKs: identischer `SHA-256`-Zertifikat-Digest.

Weicht der Paketname oder der Digest ab: STOPP — Task 8 Schritt 1/3 prüfen.

Kein Commit (nur Prüfung).

---

## Task 13: CI baut und veröffentlicht die Uhr-APK

**Datei:** `.github/workflows/android-ci.yml`

**Schritt 1** — ersetze

```yaml
      - name: Lint
        run: ./gradlew :app:lintDebug --no-daemon

      - name: Unit tests
        run: ./gradlew :app:testDebugUnitTest --no-daemon

      - name: Assemble debug APK (compiles Kotlin, runs KSP/Room/Hilt codegen)
        run: ./gradlew :app:assembleDebug --no-daemon
```

durch

```yaml
      - name: Lint
        run: ./gradlew :app:lintDebug :wear:lintDebug --no-daemon

      - name: Unit tests
        run: ./gradlew :app:testDebugUnitTest :wear:testDebugUnitTest :wear-protocol:testDebugUnitTest --no-daemon

      - name: Assemble debug APKs (phone + watch)
        run: ./gradlew :app:assembleDebug :wear:assembleDebug --no-daemon
```

**Schritt 2** — direkt **nach** dem Step `Upload debug APK` (der mit `name: app-debug-apk`)
einfügen:

```yaml
      - name: Upload watch debug APK
        uses: actions/upload-artifact@v7
        with:
          name: wear-debug-apk
          path: wear/build/outputs/apk/debug/wear-debug.apk
          if-no-files-found: error
```

**Prüfen:**

```bash
python3 -c "import yaml,sys; yaml.safe_load(open('.github/workflows/android-ci.yml')); print('YAML ok')"
```

Erwartet: `YAML ok`. (Fehlt PyYAML: `pip install pyyaml` oder Einrückung manuell prüfen — zwei
Leerzeichen pro Ebene, Steps mit sechs Leerzeichen vor `- name:`.)

**Commit:** `CI: Uhr-APK bauen, testen und als Artefakt hochladen`

---

## Task 14: Installationsanleitung

**Datei:** `doku/wear-installation.md` anlegen mit exakt diesem Inhalt:

````markdown
# Helga auf der Galaxy Watch 4 installieren

Die Uhr-App zeigt die Einkaufsliste vom Handy (per Bluetooth, kein Internet nötig). Ohne Play
Store kommt sie einmalig per **ADB** auf die Uhr. Updates gehen genauso.

## Was du brauchst

- Handy und Uhr sind gekoppelt (Galaxy-Wearable-App) und im **selben WLAN**.
- Aus GitHub Actions (letzter grüner Lauf → *Artifacts*): `app-debug-apk` und `wear-debug-apk`.
  Beide ZIPs entpacken → `app-debug.apk` und `wear-debug.apk`.

> ⚠️ Beide APKs haben denselben Paketnamen (`com.helga.android.debug`). Das ist Absicht, sonst
> können Handy und Uhr nicht miteinander reden. Deshalb **niemals** `wear-debug.apk` aufs Handy
> oder `app-debug.apk` auf die Uhr installieren — die jeweils andere App würde ersetzt.

## 1. Handy-App aktualisieren

`app-debug.apk` wie gewohnt auf dem Handy installieren — immer **zuerst**, und Handy- und
Uhr-APK immer aus **demselben** CI-Lauf.

## 2. ADB auf der Uhr einschalten

1. Uhr: *Einstellungen → Info zur Uhr → Software-Informationen* → mehrmals (ca. 5–7×) auf
   **Softwareversion** tippen, bis „Entwicklermodus aktiviert" erscheint.
2. *Einstellungen → Entwickleroptionen* → **ADB-Debugging** einschalten.
3. *Entwickleroptionen → Debugging über WLAN* einschalten → **Neues Gerät koppeln**. Die Uhr
   zeigt einen **Kopplungscode** und **IP:Port zum Koppeln**. Auf der Seite davor steht
   **IP:Port für die Verbindung** (anderer Port!).

Menünamen können je nach One-UI-Watch-Version leicht abweichen.

## 3a. Installieren vom PC (adb)

Android Platform-Tools installieren (enthält `adb`), dann:

```bash
adb pair <IP>:<Kopplungs-Port>      # danach den Kopplungscode von der Uhr eingeben
adb connect <IP>:<Verbindungs-Port>
adb -s <IP>:<Verbindungs-Port> install -r wear-debug.apk
```

## 3b. Installieren direkt vom Handy

Eine ADB-Installer-App aus dem Play Store nutzen, z. B. **Bugjaeger Mobile ADB** oder
**Wear Installer 2**. Der Ablauf ist bei allen gleich: in der App mit IP, Port und Kopplungscode
der Uhr koppeln (Schritt 2.3), verbinden, dann `wear-debug.apk` auswählen und installieren. Die
genaue Bedienung steht in der jeweiligen App.

## 4. Abschließen

- **Debugging über WLAN** und **ADB-Debugging** auf der Uhr wieder ausschalten (spart Akku).
- Auf der Uhr die App **Helga** öffnen und Benachrichtigungen **erlauben** (für „Einkauf läuft").
- Die Liste erscheint nach wenigen Sekunden. Steht dort „Warte auf Handy…", die Handy-App einmal
  öffnen.

## Lünette

- **Galaxy Watch 4 Classic:** Die drehbare Lünette scrollt direkt.
- **Galaxy Watch 4:** Hat eine Touch-Lünette (am Rand im Kreis wischen). Einschalten unter
  *Einstellungen → Erweiterte Funktionen → Touch-Lünette* (Menüpfad kann je nach Version
  abweichen).

## Alte Uhr-App entfernen (einmalig)

Wurde früher schon eine Helga-Uhr-App installiert, hieß sie `com.helga.android.wear.debug` und
funktioniert nicht. Entfernen, damit nicht zweimal „Helga" auf der Uhr liegt:

```bash
adb -s <IP>:<Verbindungs-Port> uninstall com.helga.android.wear.debug
```

Oder auf der Uhr: App-Symbol lange drücken → Deinstallieren.

## Updates

Bei jeder neuen Version **beide** APKs aus demselben CI-Lauf installieren: erst Handy, dann Uhr
(Schritt 2 und 3a/3b; `install -r` behält die Daten).

## Bedienung auf der Uhr

- Gang antippen → auf-/zuklappen. Pfeil oben → alle auf bzw. alle zu.
- Produkt antippen → abhaken (durchgestrichen), nochmal antippen → wieder offen.
- Ist ein Gang komplett erledigt, klappt er zu und zeigt „Erledigt".
- Papierkorb oben → erledigte Produkte löschen (mit Rückfrage) — auf Uhr, Handy und Server.
- Ohne Verbindung zum Handy funktioniert alles weiter; Änderungen werden nachgereicht.
- Angezeigt wird die zuletzt am Handy geöffnete Liste.
````

**Commit:** `Doku: Installation der Uhr-App auf der Galaxy Watch 4`

---

## Task 15: Feature-Pläne pflegen

**Schritt 1** — `.claude/features/plattform/plan.md`, Backlog-Eintrag **A5**: Kästchen `[ ]` →
`[x]` und am Ende des Eintrags anhängen:
`— **umgesetzt (<Datum>):** siehe [A5-wear-einkaufsliste.md](A5-wear-einkaufsliste.md); Abnahmetest auf der Uhr steht aus.`
Im Kopf der Datei `**Aufgaben:** 1 offen (4 erledigt)` → `**Aufgaben:** 0 offen (5 erledigt)`.

**Schritt 2** — `.claude/features/README.md`, Tabelle *Bereiche*, Zeile `| 11 | Plattform-Integration |`:
Spalte Aufgaben auf `0 offen (5 erledigt)` setzen.

**Schritt 3** — `.claude/features/ROADMAP.md`, Abschnitt „Nachtrag 2026-12-05": `**plattform A5**`
→ `✅ **plattform A5**`.

**Schritt 4** — Push auf den Arbeits-Branch.

**Commit:** `Plattform A5 als umgesetzt markieren`

---

## Abnahmetest auf echter Hardware (macht der Nutzer)

Vorher beide APKs aus der CI installieren — siehe `doku/wear-installation.md`.

| # | Schritt | Erwartet |
|---|---------|----------|
| 1 | Handy: Einkaufslisten-Tab öffnen, Liste wählen. Uhr: Helga öffnen | Uhr zeigt dieselbe Liste; Gänge in Markt-Reihenfolge, alle zugeklappt, je „N offen" |
| 2 | Lünette drehen | Liste scrollt |
| 3 | Gang antippen | Klappt auf; Produkte mit Menge |
| 4 | Produkt antippen | Durchgestrichen, Vibration; am Handy nach wenigen Sekunden abgehakt |
| 5 | Letztes offenes Produkt eines Gangs abhaken | Gang klappt zu, zeigt ✓ „Erledigt" |
| 6 | Pfeil-Button oben | Alle Gänge auf; erneut → alle zu |
| 7 | Papierkorb oben → Dialog → ✓ | Erledigte verschwinden auf Uhr und Handy; danach scrollt die Lünette weiterhin |
| 8 | Handy-Bluetooth aus, auf der Uhr abhaken | Hinweis „Handy nicht verbunden …", Haken bleibt sichtbar |
| 9 | Bluetooth wieder an | Handy übernimmt die Haken |
| 10 | Nach erstem Haken Handgelenk senken/heben | Einkaufswagen-Symbol am Zifferblatt; Tipp → zurück in der Liste |
| 11 | Alles abhaken oder löschen | Symbol verschwindet |
| 12 | Uhr-App schließen und neu öffnen | Auf/Zu-Zustand der Gänge ist erhalten |
| 13 | Handy-App beenden und neu starten | Handy zeigt die zuletzt gewählte Liste (nicht die Standardliste) |
