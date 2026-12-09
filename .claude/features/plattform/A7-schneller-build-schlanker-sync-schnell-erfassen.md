# Schneller Build, schlanker Sync, schnell erfassen — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Kein Gerät verpasst mehr Änderungen, Favoriten oder Notizen. Ein Abgleich kostet nur
noch, was sich geändert hat. Artikel landen per Widget, App-Kürzel, Teilen oder Sprache in
Sekunden auf der Liste. Installiert wird der schnelle Release-Build — einfach über die
bestehende App.

**Architecture:** Der Sync bleibt LWW über die Commit-Nummer des Servers. Die App rückt ihren
Cursor nur noch lückenlos vor, schickt nur bei Änderungen einen Push und liest Zeitstempel nur für
Tabellen mit Serverdaten. Favorit und Notizen werden Server-Spalten; rein lokale Felder überleben
jedes Übernehmen; eine einmalige Zusammenführung vereinigt beide Handys. Alle neuen Eingabewege
laufen über einen gemeinsamen Startweg (`LaunchRequest`) und einen gemeinsamen Freitext-Zerleger
(`ShoppingTextParser`) in das vorhandene `ShoppingRepository.addItem`. Die Widgets lesen über einen
Hilt-EntryPoint dieselbe Listenquelle wie die Uhr.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3), Hilt 2.56, Room 2.7.1
(DB v38, `-Xjvm-default=all`), Retrofit 2.11 / OkHttp 4.12 / Moshi 1.15.1, Coil 2.7.0,
WorkManager 2.9.1, Glance 1.1.1, AGP 8.7.3 mit R8-Vollmodus; Server FastAPI 0.115.5
(Starlette 0.41), Pydantic 2, aiosqlite. Tests: JUnit4, MockK, kotlinx-coroutines-test, Turbine;
Server pytest.

**Spec:**
- [plan.md](plan.md): „Befunde 2026-12-09“, Fragen 19–20, Ziele, Backlog **A7–A10**, Entscheidungen vom 2026-12-09.
- [../sync/plan.md](../sync/plan.md): „Befunde 2026-12-09“, Fragen 8–9, Ziele, Backlog **A5–A9**, Entscheidungen vom 2026-12-09.
- [../einkaufsliste/plan.md](../einkaufsliste/plan.md): Backlog **A8**, Entscheidungen vom 2026-12-09.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Kotlin-Code (auch nicht in Widgets).
- Jede lokale Änderung setzt `updatedAt = System.currentTimeMillis()` und `dirty = 1`; jede schreibende ViewModel- oder Widget-Aktion ruft danach `syncScheduler.triggerOneShot()` — `.claude/guidelines/sync-patterns.md`.
- Kein `!!`; `MutableStateFlow` bleibt privat — `.claude/guidelines/kotlin-quality.md`.
- Bedienelemente mit `contentDescription`, Touch-Ziele ≥ 48 dp — `.claude/guidelines/ux-accessibility.md`.
- Keine Room-Migration: DB bleibt Version 38 (alle nötigen Spalten existieren schon).
- Server: neue Spalten nur über `ADDED_COLUMNS` (ALTER TABLE ADD COLUMN), nie physisch löschen, jede Route mit `Depends(require_auth)` — `server/CLAUDE.md`.
- Paketname in **beiden** Build-Typen und **beiden** Modulen: `com.helga.android.debug`; Signatur bleibt der eingecheckte Debug-Keystore (Frage 19).
- Feste Werte: `SYNC_PROTOCOL_VERSION = 2` · Schreib-Sync startet nach 2 s Ruhe · Löschmarker-Frist 30 Tage, Aufräumen höchstens alle 24 h · Bild-Header `Cache-Control: private, max-age=31536000, immutable` · GZip nur auf `GET`/`POST /api/sync` · Server-Feature-Kennung `recipe_extras` · Release-ABIs `arm64-v8a` und `armeabi-v7a`.
- Teilen → Vorschau mit Häkchen; Sprache → direkt in die Liste mit „Rückgängig“ (Frage 20).
- Tests: App `./gradlew :app:testDebugUnitTest`, Server `cd server && python -m pytest -q` (einmalig vorher `pip install -r server/requirements.txt pytest`).
- Nach jedem Task: Punkt im zuständigen `plan.md` abhaken (mit „umgesetzt“-Vermerk und Abweichungen), Statuszeile und `../README.md` nachziehen, committen. Kein Pull Request ohne ausdrücklichen Auftrag.

## Review Focus

- **Handy der Ehefrau noch mit alter App, Server schon neu:** Ändert sie ein Rezept, bleiben Favorit und Notizen auf dem Server erhalten. Test `test_push_without_extras_keeps_server_values` (Task 2).
- **Drehen nach dem Teilen oder Wiederöffnen aus „Zuletzt verwendet“:** Die Vorschau öffnet sich nicht ein zweites Mal, nichts wird doppelt angelegt. Tests `restored activity does not repeat the launch request` und `reopening from recent apps does not repeat the launch request` (Task 7).
- **Dezimalkomma in geteiltem oder gesprochenem Text („1,5 kg Mehl“):** bleibt ein Artikel mit Menge 1,5. Test `decimal comma stays inside one entry` (Task 6).
- **Handy zwei Monate offline, Löschung noch nicht hochgeladen (`dirty = 1`):** Der Löschmarker bleibt, bis der Server ihn hat. Test `every synced table is purged only when synced and older than the cutoff` (Task 5).
- **Widget-Haken auf einen Artikel, den das andere Handy inzwischen gelöscht hat:** Nichts passiert, nichts wird wiederbelebt. Test `setChecked ignores deleted items` (Task 9).

---

### Task 1: Cursor-Fehler beheben, kein leerer Push, Protokoll 2 (sync A7, Teil von A6)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/sync/SyncCursor.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt:95-117` (`runFullSync`)
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (neben `SyncPushRequest`, Zeile 462)
- Modify: `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt:202`
- Test: Create `app/src/test/kotlin/com/helga/android/SyncCursorTest.kt`; Modify `app/src/test/kotlin/com/helga/android/SyncEngineTest.kt`

**Interfaces:**
- Produces:
  - `fun nextSyncCursor(pullTs: Long, pushTs: Long?): Long` — `pushTs == null` → `pullTs`; `pushTs == pullTs + 1` → `pushTs`; sonst `pullTs`. KDoc: Der Server zählt pro Push genau +1 (`server/app/sync.py:176`); nur eine Lücke von 1 beweist, dass kein fremder Commit dazwischen lag.
  - `fun SyncPushRequest.hasRecords(): Boolean` — `true`, sobald eine der 25 Listen nicht leer ist.
  - `runFullSync()` ruft `api.push` nur bei `hasRecords()`; `SyncOutcome.serverTs` ist der gespeicherte Cursor.

- [ ] **Step 1: Failing Tests**

`SyncCursorTest.kt`:

```kotlin
@Test fun `without push the pull cursor is kept`() = assertEquals(10L, nextSyncCursor(10L, null))
@Test fun `push right after the pull advances to the push number`() = assertEquals(11L, nextSyncCursor(10L, 11L))
@Test fun `push after a foreign commit keeps the pull cursor`() = assertEquals(10L, nextSyncCursor(10L, 12L))

@Test fun `every list in the push body counts as a change`() {
    val lists = SyncPushRequest::class.java.declaredFields.filter { List::class.java.isAssignableFrom(it.type) }
    assertEquals(25, lists.size)
    assertFalse(SyncPushRequest(clientTs = 0L).hasRecords())
    lists.forEach { field ->
        val request = SyncPushRequest(clientTs = 0L)
        field.isAccessible = true
        field.set(request, listOf(Any()))
        assertTrue(field.name, request.hasRecords())
    }
}
```

`SyncEngineTest.kt` — drei neue Tests (Mocks wie in der Datei):
- `nothing dirty - no push and the cursor is the pull number`: Pull `serverTs = 500L`, keine Dirty-Records → `coVerify(exactly = 0) { api.push(any()) }`, `coVerify { preferences.saveLastSyncTs(500L) }`.
- `foreign commit between pull and push - cursor stays at the pull number`: `recipeDao.dirtyRecipes()` liefert `RecipeEntity(id = "local", updatedAt = 50L, dirty = 1)`, Pull `500L`, Push-Antwort `502L` → `saveLastSyncTs(500L)`.
- `push right after the pull - cursor moves to the push number`: wie oben, Push-Antwort `501L` → `saveLastSyncTs(501L)`.

Den bestehenden Test `aborted sync - …` anpassen: ohne Dirty-Record gäbe es keinen Push mehr, also `coEvery { recipeDao.dirtyRecipes() } returns listOf(RecipeEntity(id = "local", updatedAt = 50L, dirty = 1))` ergänzen.

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.SyncCursorTest" --tests "com.helga.android.SyncEngineTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: nextSyncCursor` / `hasRecords`.

- [ ] **Step 3: Implementieren**

`nextSyncCursor` in `SyncCursor.kt`, `hasRecords` in `SyncDto.kt` (alle 25 Listen in einer `listOf(…).any { it.isNotEmpty() }`). `runFullSync`:

```kotlin
val pushBody = buildPushBody()
val pushResponse = if (pushBody.hasRecords()) api.push(pushBody) else null
if (pushResponse != null) {
    applyServerChanges(pushResponse)
    clearDirtyFlagsExcept(pushBody, pushResponse)
}
val newTs = nextSyncCursor(pull.serverTs, pushResponse?.serverTs)
```

`SYNC_PROTOCOL_VERSION = 2` mit Kommentar „2: Cursor-Fix (sync A7) — ein einmaliger Voll-Abgleich holt übersprungene Datensätze nach“. `ensureSyncProtocol()` bleibt unverändert.

- [ ] **Step 4: Tests laufen lassen**

Run: wie Step 2. Expected: PASS, alle übrigen `SyncEngineTest`-Fälle bleiben grün.

- [ ] **Step 5: Plan pflegen und committen**

`../sync/plan.md` A7 abhaken. Commit: `Sync A7: Cursor überspringt keine fremden Änderungen mehr, kein leerer Push, Protokoll 2`.

---

### Task 2: Favorit und Notizen mitsyncen, lokale Felder schützen (sync A9)

**Files:**
- Modify: `server/app/db.py` (`CREATE TABLE recipes` um Zeile 77, `ADDED_COLUMNS["recipes"]` um Zeile 485)
- Modify: `server/app/sync.py` (`TABLE_COLUMNS["recipes"]`, neues `KEEP_IF_ABSENT`, Upsert in `push_records` Zeile 209-219)
- Modify: `server/app/models.py` (`RecipeRecord` Zeile 11, `SyncPullResponse` Zeile 259)
- Create: `server/tests/test_sync_recipe_extras.py`
- Create: `app/src/main/kotlin/com/helga/android/data/sync/LocalFieldMerge.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (`RecipeDto`, `SyncPullResponse`)
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt` (`runFullSync`, `applyServerChanges` Zeile 159 und 178, `RecipeEntity.toDto()` Zeile 361; `RecipeDto.toEntity()` Zeile 293 und `ReceiptDto.toEntity()` Zeile 537 werden `internal`)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/SyncDao.kt`, `RecipeDao.kt`, `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/LocalFieldMergeTest.kt`; Modify `SyncEngineTest.kt`

**Interfaces:**
- Consumes: `runFullSync()` aus Task 1.
- Produces (Server):
  - Spalten `is_favorite INTEGER NOT NULL DEFAULT 0` und `personal_notes TEXT NOT NULL DEFAULT ''` (in `CREATE TABLE` **und** `ADDED_COLUMNS`, wie `last_servings`); beide in `TABLE_COLUMNS["recipes"]`.
  - `RecipeRecord.is_favorite: int = 0`, `RecipeRecord.personal_notes: str = ""`.
  - `KEEP_IF_ABSENT = {"recipes": ("is_favorite", "personal_notes")}` — fehlt eine dieser Spalten in `record.model_fields_set`, lässt das `ON CONFLICT … DO UPDATE` sie aus (Serverwert bleibt); neue Zeilen bekommen den Modell-Standard. `update_set` wird dafür pro Datensatz gebaut.
  - `SyncPullResponse.features: List[str] = Field(default_factory=lambda: ["recipe_extras"])`.
- Produces (App):
  - `RecipeDto.isFavorite: Int? = null` (`@Json(name = "is_favorite")`), `RecipeDto.personalNotes: String? = null` (`@Json(name = "personal_notes")`); `RecipeEntity.toDto()` füllt beide immer.
  - `SyncPullResponse.features: List<String> = emptyList()`; `const val FEATURE_RECIPE_EXTRAS = "recipe_extras"` in `SyncDto.kt`.
  - In `SyncDao.kt` neben `TimestampRow`: `data class RecipeLocalFields(val id: String, val isFavorite: Int, val personalNotes: String, val localImageUri: String)` und `data class ReceiptLocalFields(val id: String, val localImageUri: String, val source: String)`; Abfragen `suspend fun recipeLocalFields(ids: List<String>): List<RecipeLocalFields>` (`SELECT id, isFavorite, personalNotes, localImageUri FROM recipes WHERE id IN (:ids)`) und `suspend fun receiptLocalFields(ids: List<String>): List<ReceiptLocalFields>` (`SELECT id, localImageUri, source FROM receipts WHERE id IN (:ids)`). Aufruf in Blöcken zu 500 IDs (`chunked(500)`; SQLite erlaubt auf API 26 nur 999 Variablen).
  - `LocalFieldMerge.kt`: `internal fun RecipeDto.toEntityKeeping(local: RecipeLocalFields?, unite: Boolean): RecipeEntity`, `internal fun ReceiptDto.toEntityKeeping(local: ReceiptLocalFields?): ReceiptEntity`, `internal fun mergeNotes(server: String, local: String): String`.
  - `RecipeDao.markFavoritesAndNotesDirty(now: Long): Int` — `UPDATE recipes SET dirty = 1, updatedAt = :now WHERE deleted = 0 AND (isFavorite = 1 OR personalNotes != '')`.
  - `AppPreferences.recipeExtrasMerged(): Boolean` und `markRecipeExtrasMerged()` (beide `suspend`), Schlüssel `booleanPreferencesKey("recipe_extras_merged")`.

Regeln (Frage 9 und Entscheidungen vom 2026-12-09):
- `toEntityKeeping`: `isFavorite = isFavorite ?: local?.isFavorite ?: 0`, `personalNotes = personalNotes ?: local?.personalNotes ?: ""`, `localImageUri = local?.localImageUri ?: ""` (immer lokal). Mit `unite = true` und `local != null`: `isFavorite = max(Server, lokal)`, `personalNotes = mergeNotes(Server.orEmpty(), lokal)`. Bons: `localImageUri` und `source` immer lokal, ohne lokale Zeile die Entity-Standardwerte.
- `mergeNotes`: Ist eine Seite leer (`isBlank`), gilt die andere. Sind beide nach `trim()` gleich, gilt der Server. Sonst `"$server\n\n$local"`.
- `runFullSync`: `val unite = FEATURE_RECIPE_EXTRAS in pull.features && !preferences.recipeExtrasMerged()`. Pull **und** Push-Antwort werden mit `unite` übernommen. Bei `unite` ruft der Sync vor `buildPushBody()` `recipeDao.markFavoritesAndNotesDirty(now)` und nach `saveLastSyncTs` `preferences.markRecipeExtrasMerged()`. Ohne `recipe_extras` (alter Server) passiert nichts davon. Die lokalen Felder bleiben trotzdem geschützt, weil der Server `null` schickt.

- [ ] **Step 1: Failing Server-Tests** (`server/tests/test_sync_recipe_extras.py`, Aufbau wie `test_sync_weekplan_lock.py`)

```python
def test_extras_survive_push_and_pull_and_existing_rows_default_empty(tmp_path, monkeypatch):
    # init_db auf frischer DB, dann ALTER TABLE recipes DROP COLUMN is_favorite / personal_notes,
    # Zeile 'old' per INSERT, init_db erneut (fügt die Spalten wieder an), dann
    # push RecipeRecord(id="r1", is_favorite=1, personal_notes="Mit Zimt", updated_at=100)
    pulled = {r.id: r for r in asyncio.run(scenario()).recipes}
    assert (pulled["r1"].is_favorite, pulled["r1"].personal_notes) == (1, "Mit Zimt")
    assert (pulled["old"].is_favorite, pulled["old"].personal_notes) == (0, "")

def test_push_without_extras_keeps_server_values(tmp_path, monkeypatch):
    # push r1 mit Extras (updated_at=100), danach RecipeRecord(id="r1", name="Neu", updated_at=200)
    r1 = ...pull_since(0) → r1
    assert (r1.name, r1.is_favorite, r1.personal_notes) == ("Neu", 1, "Mit Zimt")

def test_pull_announces_recipe_extras(tmp_path, monkeypatch):
    assert "recipe_extras" in asyncio.run(scenario()).features
```

Run: `cd server && python -m pytest tests/test_sync_recipe_extras.py -q` — Expected: FAIL (`is_favorite` unbekannt).

- [ ] **Step 2: Server implementieren, Tests grün**

Run: wie Step 1, dazu `python -m pytest -q` — Expected: alle PASS.

- [ ] **Step 3: Failing App-Tests**

`LocalFieldMergeTest.kt`:

```kotlin
private val local = RecipeLocalFields("r1", isFavorite = 1, personalNotes = "lokal", localImageUri = "/files/images/a.jpg")

@Test fun `server values win after the first merge`() {
    val e = RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0, personalNotes = "").toEntityKeeping(local, unite = false)
    assertEquals(0, e.isFavorite); assertEquals("", e.personalNotes)
}
@Test fun `fields missing from an old server keep the local values`() {
    val e = RecipeDto(id = "r1", updatedAt = 200L).toEntityKeeping(local, unite = false)
    assertEquals(1, e.isFavorite); assertEquals("lokal", e.personalNotes)
}
@Test fun `a pending local image always survives`() =
    assertEquals("/files/images/a.jpg", RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0).toEntityKeeping(local, unite = false).localImageUri)
@Test fun `first merge unites favorites`() {
    assertEquals(1, RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0).toEntityKeeping(local, unite = true).isFavorite)
    assertEquals(1, RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 1).toEntityKeeping(local.copy(isFavorite = 0), unite = true).isFavorite)
}
@Test fun `first merge joins different notes and keeps equal notes once`() {
    assertEquals("A\n\nB", mergeNotes("A", "B")); assertEquals("A", mergeNotes("A", ""))
    assertEquals("B", mergeNotes("", "B")); assertEquals("A", mergeNotes("A", " A "))
}
@Test fun `unknown local row falls back to server values and defaults`() {
    val e = RecipeDto(id = "r9", updatedAt = 200L, isFavorite = 1, personalNotes = "S").toEntityKeeping(null, unite = true)
    assertEquals(1, e.isFavorite); assertEquals("S", e.personalNotes); assertEquals("", e.localImageUri)
}
@Test fun `receipt keeps its local image and source`() {
    val e = ReceiptDto(id = "b1", updatedAt = 200L).toEntityKeeping(ReceiptLocalFields("b1", "/files/receipts/b1.jpg", "ai"))
    assertEquals("/files/receipts/b1.jpg", e.localImageUri); assertEquals("ai", e.source)
}
```

`SyncEngineTest.kt`:
- `first sync with a capable server unites favorites and marks them for upload`: `syncDao.recipeTimestamps()` → `TimestampRow("r1", 100L)`; `syncDao.recipeLocalFields(any())` → `RecipeLocalFields("r1", 1, "", "")`; Pull mit `features = listOf("recipe_extras")` und `RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0, personalNotes = "")` → `coVerify { recipeDao.upsertRecipes(match { it.single().isFavorite == 1 }) }`, `coVerify { recipeDao.markFavoritesAndNotesDirty(any()) }`, `coVerifyOrder { preferences.saveLastSyncTs(any()); preferences.markRecipeExtrasMerged() }`.
- `server without recipe extras neither unites nor marks the merge as done`: gleicher Aufbau, `features` leer, `RecipeDto` ohne Extras → Upsert mit `isFavorite == 1`; `coVerify(exactly = 0)` für `markFavoritesAndNotesDirty` und `markRecipeExtrasMerged`.
- `after the merge server favorites win normally`: `coEvery { preferences.recipeExtrasMerged() } returns true`, `features = listOf("recipe_extras")`, Server-`isFavorite = 0` → Upsert mit `isFavorite == 0`, kein `markFavoritesAndNotesDirty`.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.LocalFieldMergeTest" --tests "com.helga.android.SyncEngineTest"` — Expected: FAIL (Kompilierfehler).

- [ ] **Step 4: App implementieren**

In `applyServerChanges(response, uniteRecipeExtras: Boolean)` die Rezept- und Bon-Gewinner im bestehenden `withTransaction`-Block über `toEntityKeeping` schreiben. Die lokalen Felder vorher per `chunked(500)` lesen und nach `id` zuordnen.

- [ ] **Step 5: Tests laufen lassen**

Run: wie Step 3 und danach `./gradlew :app:testDebugUnitTest` — Expected: PASS (auch `SyncCompletenessTest`: die Mapper-Signaturen bleiben gleich, nur `internal`).

- [ ] **Step 6: Plan pflegen und committen**

`../sync/plan.md` A9 abhaken; in `../rezepte/plan.md` den Hinweis vom 2026-12-09 auf „behoben“ setzen. Commit: `Sync A9: Favorit und Notizen werden gesynct und überleben jeden Abgleich; einmalige Zusammenführung`.

---

### Task 3: Sync schlanker — GZip, Zeitstempel nur bei Bedarf, Schreib-Syncs bündeln (sync A6)

**Files:**
- Modify: `server/app/main.py:61-68` (beide `/api/sync`-Routen, neue Hilfsfunktion `_sync_response`)
- Create: `server/tests/test_sync_gzip.py`
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt` (`filterServerWins` Zeile 275, 25 Aufrufe ab Zeile 120)
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncScheduler.kt:42`
- Modify: `ForegroundSyncObserver.kt`, `NetworkObserver.kt`, `ui/settings/SettingsViewModel.kt:197-199` (`syncNow`), `ui/onboarding/OnboardingViewModel.kt` (erster Sync nach der Einrichtung) → `triggerNow()`
- Test: Modify `SyncEngineTest.kt`

**Interfaces:**
- Produces (Server): `def _sync_response(request: Request, body: SyncPullResponse) -> Response` (Probe vom 2026-12-09: voller Pull mit 200 Rezepten 836 KB → 112 KB). JSON aus `body.model_dump_json()`. Enthält `Accept-Encoding` (Groß/klein egal) `gzip`, dann `gzip.compress(raw, compresslevel=6)` mit den Headern `Content-Encoding: gzip` und `Vary: Accept-Encoding`; `media_type="application/json"`. Beide Routen bekommen `request: Request` und geben `_sync_response(request, …)` zurück; `response_model` und `Depends(require_auth)` bleiben. **Keine** `GZipMiddleware` (puffert in Starlette 0.41 auch die SSE-Antworten der KI).
- Produces (App):
  - `private inline fun <T> filterServerWins(remote: List<T>, localTimestamps: () -> List<TimestampRow>, crossinline keyOf: (T) -> Pair<String, Long>): List<T>` — gibt bei leerem `remote` zurück, **bevor** `localTimestamps()` läuft. Aufruf: `filterServerWins(response.recipes, { syncDao.recipeTimestamps() }) { it.id to it.updatedAt }`. Weil die Funktion `inline` ist und in die suspend-Funktion `applyServerChanges` eingesetzt wird, darf die Lambda den suspend-DAO aufrufen.
  - `SyncScheduler.triggerOneShot()` — dieselbe Kette Sync → Upload → Download mit `REPLACE`, aber der Sync bekommt `setInitialDelay(WRITE_SYNC_DELAY_SECONDS, TimeUnit.SECONDS)`. Jede weitere Schreibaktion innerhalb der 2 s startet die Wartezeit neu.
  - `SyncScheduler.triggerNow()` — dieselbe Kette ohne Verzögerung. Beide über `private fun enqueueChain(delaySeconds: Long)`; `const val WRITE_SYNC_DELAY_SECONDS = 2L` im Companion.

- [ ] **Step 1: Failing Tests**

`server/tests/test_sync_gzip.py` (FastAPI `TestClient`; `db.DB_PATH` auf `tmp_path`, `main.API_KEY` auf `"test-key"`, Header `X-Api-Key: test-key`; `with TestClient(main.app) as client:` startet `init_db`):
- `test_sync_pull_is_gzipped_when_the_client_accepts_it`: `GET /api/sync?since=0` mit `Accept-Encoding: gzip` → `r.headers["content-encoding"] == "gzip"`, `r.json()["server_ts"] == 0`.
- `test_sync_pull_stays_plain_without_gzip`: `Accept-Encoding: identity` → `"content-encoding" not in r.headers`, `r.json()["server_ts"] == 0`.
- `test_sync_push_answer_is_gzipped`: `POST /api/sync` mit `json={"client_ts": 1}` und gzip → `content-encoding == "gzip"`, `r.json()["server_ts"] == 1`.

`SyncEngineTest.kt`:
- `timestamps are only read for tables the server sent`: Pull nur mit einem Rezept, keine Dirty-Records → `coVerify(exactly = 1) { syncDao.recipeTimestamps() }`, `coVerify(exactly = 0) { syncDao.shoppingItemTimestamps() }`, `coVerify(exactly = 0) { syncDao.weekplanDayTimestamps() }`.

Run: `cd server && python -m pytest tests/test_sync_gzip.py -q` und `./gradlew :app:testDebugUnitTest --tests "com.helga.android.SyncEngineTest"` — Expected: FAIL (kein `content-encoding`; `shoppingItemTimestamps` wird aufgerufen).

- [ ] **Step 2: Implementieren** (Server-Hilfsfunktion, `filterServerWins` samt 25 Aufrufen, Scheduler, vier Aufrufer auf `triggerNow()`)

- [ ] **Step 3: Tests laufen lassen**

Run: `cd server && python -m pytest -q` und `./gradlew :app:testDebugUnitTest` — Expected: PASS.

- [ ] **Step 4: Plan pflegen und committen**

`../sync/plan.md` A6 abhaken (Teil „kein leerer Push“ stammt aus Task 1). Commit: `Sync A6: GZip für /api/sync, Zeitstempel nur bei Bedarf, Schreib-Syncs gebündelt`.

---

### Task 4: Bilder nur einmal laden (sync A5)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/sync/ImagePrefetch.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/ImageDownloadWorker.kt`
- Modify: `app/src/main/kotlin/com/helga/android/HelgaApp.kt:63-66`
- Modify: `server/app/main.py:141-148` (`get_image`)
- Test: Create `app/src/test/kotlin/com/helga/android/ImagePrefetchTest.kt`, `server/tests/test_images_cache.py`

**Interfaces:**
- Produces:
  - `internal suspend fun prefetchImages(urls: List<String>, isCached: (String) -> Boolean, fetch: suspend (String) -> Throwable?): Boolean` — Rückgabe `true` = Worker soll es später erneut versuchen. Gecachte URLs werden nicht geholt. `fetch` liefert `null` bei Erfolg. Ein `coil.network.HttpException` mit Code 400–499 zählt als erledigt (Bild fehlt auf dem Server), jeder andere Fehler bedeutet Wiederholung.
  - Worker: `isCached = { url -> loader.diskCache?.openSnapshot(url)?.use { true } ?: false }` (Snapshot immer schließen). `fetch` führt `loader.execute(ImageRequest.Builder(ctx).data(url).memoryCachePolicy(CachePolicy.DISABLED).build())` aus und gibt `(result as? ErrorResult)?.throwable` zurück. `Result.retry()` nur, wenn `prefetchImages` `true` liefert.
  - `HelgaApp.newImageLoader()`: zusätzlich `.respectCacheHeaders(false)` mit Kommentar „Bildnamen sind UUIDs (`server/app/main.py:133`), ein Bild ändert sich unter seinem Namen nie“.
  - Server: `FileResponse(path, headers={"Cache-Control": "private, max-age=31536000, immutable"})`.

- [ ] **Step 1: Failing Tests**

`ImagePrefetchTest.kt` (Fehler-Antwort per `okhttp3.Response.Builder()` mit `Request` auf `http://server/api/images/x.jpg`, `Protocol.HTTP_1_1`, Code, `message("x")`):
- `cached images are not fetched again`: URLs `a`, `b`, `c`, gecacht `a` und `b` → `fetch` genau einmal mit `c`, Rückgabe `false`.
- `missing image on the server is not retried`: `fetch` liefert `HttpException(response(404))` → `false`.
- `network and server errors are retried`: `IOException()` → `true`; `HttpException(response(500))` → `true`.

`server/tests/test_images_cache.py`: `main.IMAGES_DIR` auf `tmp_path`, Datei `abc.jpg` anlegen, `GET /api/images/abc.jpg` → 200 und `r.headers["cache-control"] == "private, max-age=31536000, immutable"`.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.ImagePrefetchTest"` und `cd server && python -m pytest tests/test_images_cache.py -q` — Expected: FAIL.

- [ ] **Step 2: Implementieren** (Datei `ImagePrefetch.kt`, Worker auf `prefetchImages` umstellen, Lader, Server-Header)

- [ ] **Step 3: Tests laufen lassen** — wie Step 1, Expected: PASS; danach die vollen Suites.

- [ ] **Step 4: Plan pflegen und committen**

`../sync/plan.md` A5 abhaken. Commit: `Sync A5: Bilder nur einmal laden, unbegrenzt aus dem Cache, fehlende Bilder ohne Endlos-Wiederholung`.

---

### Task 5: Gelöschtes auf dem Handy endgültig aufräumen (sync A8)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/sync/TombstonePurger.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/SyncDao.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncWorker.kt:35-40`
- Modify: `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/TombstonePurgeCompletenessTest.kt`, `TombstonePurgerTest.kt`

**Interfaces:**
- Produces:
  - `SyncDao`: je Tabelle aller 25 Entities `@Query("DELETE FROM <tableName> WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff") suspend fun purge<Entity-Name>(cutoff: Long): Int`. Dazu drei Abfragen für verwaiste Kinder, deren Eltern-Zeile fehlt: `recipe_ingredients` (`recipeId` → `recipes`), `recipe_instructions` (`recipeId` → `recipes`), `shopping_items` (`listId` → `shopping_lists`), jeweils `WHERE dirty = 0 AND <spalte> NOT IN (SELECT id FROM <eltern>)`. `RecipeRepository.softDelete` und `ShoppingRepository.deleteList` markieren nur die Eltern, die Kinder bleiben sonst ewig liegen.
  - `SyncDao.purgeableRecipeImages(cutoff: Long): List<String>` (`SELECT localImageUri FROM recipes WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff AND localImageUri != ''`), ebenso `purgeableReceiptImages` für `receipts`.
  - `@Transaction suspend fun SyncDao.purgeTombstones(cutoff: Long): Int` (Default-Methode, `-Xjvm-default=all` ist gesetzt) — Summe aller Löschungen; Kinder vor Eltern (`receipt_items` vor `receipts`, Rezept-Kinder vor `recipes`), Waisen zuletzt.
  - `class TombstonePurger @Inject constructor(syncDao: SyncDao, preferences: AppPreferences, @ApplicationContext context: Context)` mit `suspend fun purgeIfDue(now: Long = System.currentTimeMillis()): Int`. Liegt der letzte Lauf weniger als 24 h zurück, gibt sie 0 zurück, ohne DAO-Aufruf. Sonst gilt `cutoff = now - TOMBSTONE_RETENTION_MS` (30 Tage): erst die Bildpfade lesen, dann `purgeTombstones(cutoff)`, dann jede Bilddatei löschen, deren kanonischer Pfad in `context.filesDir` liegt (andere Pfade nie), zum Schluss `saveTombstonePurgeAt(now)`.
  - `AppPreferences.lastTombstonePurgeAt(): Long` und `saveTombstonePurgeAt(ts: Long)`, Schlüssel `longPreferencesKey("last_tombstone_purge_at")`.
  - `SyncWorker` bekommt `TombstonePurger` injiziert und ruft nach `statusHolder.update(SyncStatus.Success(…))` `purgeIfDue()` in `runCatching` auf (Fehler nur loggen). Bei Offline/Fehler wird nicht aufgeräumt.

- [ ] **Step 1: Failing Tests**

`TombstonePurgeCompletenessTest.kt` (reiner Quelltext-Test, Muster `SyncCompletenessTest`): für jede `XEntity::class` aus dem `entities`-Block von `AppDatabase.kt` den `tableName` aus `data/local/entity/XEntity.kt` lesen.
- `every synced table is purged only when synced and older than the cutoff`: `SyncDao.kt` enthält `DELETE FROM $table WHERE deleted = 1 AND dirty = 0 AND updatedAt < :cutoff` (25 Treffer).
- `purgeTombstones calls every purge query`: Jede in `SyncDao.kt` deklarierte `suspend fun (purge\w+)\([^)]*\): Int` außer `purgeTombstones` selbst (also auch die drei Waisen-Abfragen) wird im Rumpf von `purgeTombstones` aufgerufen.

`TombstonePurgerTest.kt` (MockK, `TemporaryFolder`, `mockk<Context> { every { filesDir } returns files }`, `now = 1_800_000_000_000L`):
- `purge runs at most once a day`: `lastTombstonePurgeAt()` = `now - 3_600_000` → Ergebnis 0, `coVerify(exactly = 0) { syncDao.purgeTombstones(any()) }`.
- `purge uses a cutoff of thirty days and remembers the run`: letzter Lauf 0 → `coVerify { syncDao.purgeTombstones(now - 30L * 24 * 60 * 60 * 1000) }`, `coVerify { preferences.saveTombstonePurgeAt(now) }`.
- `image files of purged rows are deleted only inside the app folder`: `purgeableRecipeImages` liefert `files/images/a.jpg` und `<tmp>/other.jpg` → `a.jpg` ist weg, `other.jpg` existiert noch.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.TombstonePurge*"` — Expected: FAIL.

- [ ] **Step 2: Implementieren**

Room prüft jede Abfrage beim Bauen — ein Tippfehler im Tabellennamen fällt bei `:app:kspDebugKotlin` auf.

- [ ] **Step 3: Tests laufen lassen** — Run: wie Step 1, danach `./gradlew :app:testDebugUnitTest`. Expected: PASS.

- [ ] **Step 4: Plan pflegen und committen**

`../sync/plan.md` A8 abhaken. Commit: `Sync A8: Löschmarker 30 Tage nach dem Sync vom Handy entfernen, Server unverändert`.

---

### Task 6: Freitext-Zerleger für Sprache, Teilen und Widget

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/util/ShoppingTextParser.kt`
- Create: `app/src/main/kotlin/com/helga/android/data/util/QuantityLabel.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/ShoppingTextParserTest.kt`

**Interfaces:**
- Consumes: `IngredientLineParser.parse(raw): ParsedIngredientLine(quantity, unit, food, note)` (vorhanden; kennt Dezimalkomma und normalisiert `Liter` → `l`, `Gramm` → `g`).
- Produces:
  - `data class ShoppingEntry(val name: String, val quantity: Double, val unit: String, val likelyItem: Boolean)`
  - `object ShoppingTextParser { fun parse(text: String): List<ShoppingEntry> }`
  - `fun quantityLabel(name: String, quantity: Double, unit: String): String` — Zahlen wie `formatQuantity` der Uhr (`wear/src/main/kotlin/com/helga/android/wear/WearListLogic.kt:47`), damit Widget und Uhr gleich aussehen: `quantity == 1.0` ohne Einheit → nur der Name; ganze Zahlen ohne Nachkommastellen; sonst Dezimalkomma; Reihenfolge Menge, Einheit, Name. Beispiele: `("Milch", 1.0, "")` → `"Milch"`, `("Zwiebeln", 2.0, "")` → `"2 Zwiebeln"`, `("Mehl", 1.5, "kg")` → `"1,5 kg Mehl"`, `("Hack", 500.0, "g")` → `"500 g Hack"`.

Zerlege-Regeln (in dieser Reihenfolge):
1. Trennen an Zeilenumbruch, `;`, einem Komma, das **nicht** zwischen zwei Ziffern steht, und den Wörtern ` und `, ` sowie `, ` & `, ` + ` (Groß/klein egal): `(?i)\r?\n|;|(?<!\d),|,(?!\d)|\s+(?:und|sowie|&|\+)\s+`.
2. `likelyItem` am Rohteil bestimmen: `false`, wenn er auf `?`, `:` oder `!` endet, mehr als 4 Wörter hat oder sein erstes Wort (klein) in `hallo, hi, hey, moin, servus, liebe, lieber, danke, gruß, grüße, lg` steht.
3. Aufzählungszeichen entfernen: erst `^\d+[.)]\s+`, dann alle führenden Zeichen, die weder Buchstabe noch Ziffer sind (`^[^\p{L}\p{N}]+`), dann abschließende `.?!:`.
4. Füllwörter als ganze Wörter entfernen: vorne beliebig oft `bitte`, `noch`, `auch`; hinten `bitte`, `danke`.
5. Ein führendes Zahlwort wird zur Zahl: `ein/eine/einen/einem/einer` → 1, `zwei` … `zwölf` → 2–12, `halb/halbe/halber/halbes` → 0,5, `anderthalb/eineinhalb` → 1,5.
6. `IngredientLineParser.parse`: `name = food`, bei nicht leerer Notiz `"$food ($note)"`; `quantity = if (parsed.quantity > 0) parsed.quantity else 1.0`; `unit = parsed.unit`.
7. Leere Namen fallen weg, Dubletten (`name.lowercase()`) ebenso (der erste gewinnt); Namen über 40 Zeichen bekommen `likelyItem = false`.

- [ ] **Step 1: Failing Tests** (`ShoppingTextParserTest.kt`; Hilfsfunktionen im Test: `parse(t) = ShoppingTextParser.parse(t)`, `triples(t) = parse(t).map { Triple(it.name, it.quantity, it.unit) }`, `names(t) = parse(t).map { it.name }`)

```kotlin
@Test fun `chat message with commas and und gives three items`() =
    assertEquals(listOf(Triple("Milch", 1.0, ""), Triple("Zwiebeln", 2.0, ""), Triple("Butter", 1.0, "")),
        triples("Milch, 2 Zwiebeln und Butter"))
@Test fun `decimal comma stays inside one entry`() =
    assertEquals(listOf(Triple("Mehl", 1.5, "kg"), Triple("Eier", 2.0, "")), triples("1,5 kg Mehl und 2 Eier"))
@Test fun `spoken number words become quantities`() =
    assertEquals(listOf(Triple("Wasser", 2.0, "l"), Triple("Brot", 1.0, "")), triples("zwei Liter Wasser und ein Brot"))
@Test fun `list markers and emojis are removed`() =
    assertEquals(listOf("Milch", "Brot", "Mehl", "Salz", "Eier"), names("- Milch\n• Brot\n1. Mehl\n☐ Salz\n🥚 Eier"))
@Test fun `greetings and questions start unchecked`() {
    val e = parse("Hallo Schatz, kannst du noch was mitbringen?\nMilch\nDanke!")
    assertEquals(listOf("Hallo Schatz", "kannst du noch was mitbringen", "Milch"), e.map { it.name })
    assertEquals(listOf(false, false, true), e.map { it.likelyItem })
}
@Test fun `filler words around an item are removed`() = assertEquals(listOf("Milch"), names("noch Milch bitte"))
@Test fun `duplicates are merged`() = assertEquals(listOf("Milch"), names("Milch, milch"))
@Test fun `note in brackets stays in the name`() = assertEquals(listOf("Tomaten (passiert)"), names("Tomaten (passiert)"))
@Test fun `blank text gives no entries`() = assertEquals(emptyList<ShoppingEntry>(), parse("  \n "))
@Test fun `quantity labels read like the list`() {
    assertEquals("Milch", quantityLabel("Milch", 1.0, "")); assertEquals("2 Zwiebeln", quantityLabel("Zwiebeln", 2.0, ""))
    assertEquals("1,5 kg Mehl", quantityLabel("Mehl", 1.5, "kg")); assertEquals("500 g Hack", quantityLabel("Hack", 500.0, "g"))
}
```

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.ShoppingTextParserTest"` — Expected: FAIL (Kompilierfehler).

- [ ] **Step 2: Implementieren** — Regeln 1–7 wie oben; keine weiteren Heuristiken.

- [ ] **Step 3: Tests laufen lassen** — Expected: PASS.

- [ ] **Step 4: Committen** (kein eigener Backlog-Punkt; Grundlage für einkaufsliste A8 und plattform A10). Commit: `Einkaufsliste: gemeinsamer Freitext-Zerleger für Sprache, Teilen und Widget`.

---

### Task 7: Gemeinsamer Startweg und Text teilen (plattform A10)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/LaunchRequest.kt`
- Create: `app/src/main/kotlin/com/helga/android/ui/shopping/ShareDraft.kt`, `ShareItemsSheet.kt`
- Modify: `app/src/main/kotlin/com/helga/android/MainActivity.kt`
- Modify: `app/src/main/kotlin/com/helga/android/HelgaNavGraph.kt:65` (Import-Route), `:94-108` (Signatur und Startlogik), `:192-197` (`UrlImportScreen`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListViewModel.kt`, `ShoppingListScreen.kt` (Sheet, `SnackbarHost` im `Scaffold` Zeile 232), `app/src/main/res/values/strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/LaunchRequestTest.kt`, `ShareDraftTest.kt`

**Interfaces:**
- Consumes: `ShoppingTextParser.parse`, `ShoppingEntry`, `quantityLabel` (Task 6).
- Produces:
  - `sealed interface LaunchRequest` mit `data class ImportRecipe(val url: String)`, `data class SharedText(val text: String)`, `data object AddItem`, `data object VoiceItem`, `data object OpenShopping`, `data object OpenWeekplan`, `data class OpenRecipe(val recipeId: String)`.
  - `object LaunchActions { ADD_ITEM = "com.helga.android.action.ADD_ITEM"; VOICE_ITEM = "com.helga.android.action.VOICE_ITEM"; OPEN_SHOPPING = "com.helga.android.action.OPEN_SHOPPING"; OPEN_WEEKPLAN = "com.helga.android.action.OPEN_WEEKPLAN"; OPEN_RECIPE = "com.helga.android.action.OPEN_RECIPE"; EXTRA_RECIPE_ID = "recipe_id" }` (alles `const val`). Die Aktionen sind fest, damit sie nicht vom Paketnamen abhängen.
  - `fun launchRequestOf(action: String?, mimeType: String?, text: String?, recipeId: String?, flags: Int, restored: Boolean): LaunchRequest?`:
    - `null`, wenn `restored` (Activity nach Drehung oder Prozess-Tod neu aufgebaut) oder `flags` `Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` enthält (Android liefert beim Öffnen aus „Zuletzt verwendet“ den alten Intent noch einmal).
    - `ACTION_SEND` mit `text/*` und nicht leerem Text → `ImportRecipe(firstUrl)`, wenn der Text eine Adresse enthält, sonst `SharedText(text)`.
    - Eigene Aktionen → ihr Request; `OPEN_RECIPE` ohne ID und alles andere → `null`.
  - `fun firstUrl(text: String): String?` — erster Treffer von `https?://\S+`, am Ende ohne `. , ) ! ? " ' “ ”`.
  - `fun Intent.toLaunchRequest(restored: Boolean): LaunchRequest?` — dünne Hülle: `launchRequestOf(action, type, getStringExtra(Intent.EXTRA_TEXT), getStringExtra(LaunchActions.EXTRA_RECIPE_ID), flags, restored)`.
  - `fun launchIntent(context: Context, action: String, recipeId: String? = null): Intent` — explizit `MainActivity`, Flags `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TOP or FLAG_ACTIVITY_SINGLE_TOP` (eine offene App bekommt `onNewIntent` statt einer zweiten Instanz); für Kürzel (Task 8) und Widgets (Task 9).
  - `MainActivity`: `private val launchRequest = MutableStateFlow<LaunchRequest?>(null)`; `onCreate` → `intent.toLaunchRequest(restored = savedInstanceState != null)`; `onNewIntent` → `setIntent(intent)` und `toLaunchRequest(restored = false)`; `HelgaNavGraph(preferences, launchRequest = …, onLaunchHandled = { launchRequest.value = null })`. `resolveSharedUrl` entfällt.
  - `HelgaNavGraph(preferences: AppPreferences, launchRequest: LaunchRequest?, onLaunchHandled: () -> Unit)`:
    - Onboarding-Weiterleitung wird `LaunchedEffect(currentRoute)`: Steht die Route auf `ROUTE_ONBOARDING` und ist `preferences.connection.first().isConfigured`, dann `navigate(ROUTE_SHOPPING) { popUpTo(ROUTE_ONBOARDING) { inclusive = true } }`. Heute ist es `LaunchedEffect(Unit)` mit der Route aus der **ersten** Komposition. Die ist noch `null`, weil `NavHost` im `Scaffold` erst beim Messen entsteht. Verdacht (nicht auf dem Gerät geprüft): Nach einem Kaltstart bleibt die App dann auf der leeren Einrichtungsseite, und ein geteilter Link kommt nie im Import an. Der neue Schlüssel prüft bei jedem Routenwechsel neu und springt trotzdem nur von der Einrichtungsseite weg (einkaufsliste A4 bleibt erfüllt).
    - `LaunchedEffect(launchRequest, currentRoute)`: nichts tun, solange `launchRequest`, `currentRoute` oder beides fehlt oder die Route `ROUTE_ONBOARDING` ist (vor der Einrichtung wartet der Request). Sonst:
      - `ImportRecipe` → `onLaunchHandled()`, dann `navigate(recipeUrlImportRoute(url))`
      - `OpenShopping` / `OpenWeekplan` → `onLaunchHandled()`, dann zum Wurzel-Ziel
      - `OpenRecipe` → `onLaunchHandled()`, dann `navigate(recipeDetailRoute(id))`
      - `SharedText`, `AddItem`, `VoiceItem` → zum Wurzel-Ziel Einkaufsliste, falls sie nicht schon offen ist. Verbraucht wird der Request erst im Screen (nächster Punkt).
      - Wurzel-Ziele werden navigiert wie in der Bottom-Bar (`popUpTo(ROUTE_SHOPPING) { saveState = true }`, `launchSingleTop`, `restoreState`).
    - `composable(ROUTE_SHOPPING)` reicht `launchRequest` (nur `SharedText`, `AddItem`, `VoiceItem`, sonst `null`) und `onLaunchHandled` an `ShoppingListScreen` weiter. Dort führt `LaunchedEffect(launchRequest)` `SharedText` → `viewModel.startShare(text)` aus und ruft danach `onLaunchHandled()`. `AddItem` und `VoiceItem` öffnen in diesem Task nur die Liste; Fokus und Sprache ergänzt Task 8.
    - Bewusst kein Umweg über `NavBackStackEntry.savedStateHandle`: Das ist ein anderer Handle als der, den das Hilt-ViewModel injiziert bekommt.
  - Import-Route: `ROUTE_RECIPE_URL_IMPORT = "recipe/url-import"` bleibt die Basis; das Composable registriert `"$ROUTE_RECIPE_URL_IMPORT?url={url}"` mit `navArgument("url") { type = NavType.StringType; nullable = true; defaultValue = null }`; `fun recipeUrlImportRoute(url: String) = "$ROUTE_RECIPE_URL_IMPORT?url=${Uri.encode(url)}"`; `UrlImportScreen(initialUrl = entry.arguments?.getString("url"))`.
  - `ShareDraft.kt`: `data class ShareDraft(val entries: List<ShoppingEntry>, val selected: Set<Int>, val targetListId: String?)` mit `val selectedEntries: List<ShoppingEntry>`; `fun shareDraftOf(text: String, selected: Set<Int>?, targetListId: String?): ShareDraft` (`selected == null` → Indizes mit `likelyItem`); `fun ShareDraft.toggle(index: Int): ShareDraft`.
  - `ShoppingListViewModel` bekommt ein injiziertes `SavedStateHandle`. Konstanten `KEY_SHARED_TEXT = "shared_text"`, `KEY_SHARE_SELECTED = "share_selected"` (`ArrayList<Int>`), `KEY_SHARE_TARGET = "share_target"`. Der Entwurf liegt nur im Handle und überlebt so Drehung und Prozess-Tod.
    - `fun startShare(text: String)` — setzt `KEY_SHARED_TEXT`, entfernt `KEY_SHARE_SELECTED` und `KEY_SHARE_TARGET`
    - `val shareDraft: StateFlow<ShareDraft?>` — `null` ohne geteilten Text; Ziel-Standard = aktive Liste
    - `fun toggleShareEntry(index: Int)`, `fun setShareTarget(listId: String)`
    - `fun confirmShare()` — legt die gewählten Einträge an, leert die drei Share-Schlüssel, schickt `ItemsAdded(n, emptyList())`
    - `fun dismissShare()` — leert die drei Share-Schlüssel
    - `val messages: Flow<ShoppingMessage>` aus einem `Channel(Channel.BUFFERED)`, `sealed interface ShoppingMessage { data class ItemsAdded(val count: Int, val undoIds: List<String>) }`
    - `private suspend fun addEntries(listId: String, entries: List<ShoppingEntry>): List<String>` — Gang wie in `addItem` über `storeRepository.findAisleForProduct(name, storeId)`, dann `repository.addItem(listId, name, quantity, unit, aisle)`; liefert die neuen IDs; danach einmal `syncScheduler.triggerOneShot()`.
  - `ShareItemsSheet(draft: ShareDraft, lists: List<ShoppingListEntity>, onToggle: (Int) -> Unit, onTarget: (String) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit)` — `ModalBottomSheet` mit:
    - Titel `share_items_title` „Artikel aus geteiltem Text“
    - Zielzeile `share_items_target` „Liste: %1$s“, mit `DropdownMenu` nur bei mehr als einer Liste
    - je Eintrag eine Zeile `Modifier.toggleable(role = Role.Checkbox)` mit `Checkbox` und `quantityLabel(...)`, mindestens 48 dp hoch
    - `share_items_cancel` „Abbrechen“; `share_items_add` „Hinzufügen (%1$d)“, gesperrt bei 0
  - Snackbar: `SnackbarHostState` im `Scaffold` von `ShoppingListScreen`, sammelt `messages`. Text als Plural `items_added` „%d Artikel hinzugefügt“; Aktion `shopping_undo` „Rückgängig“ nur bei nicht leeren `undoIds` (Task 8).

- [ ] **Step 1: Failing Tests**

`LaunchRequestTest.kt` (`Intent.ACTION_SEND` und die Flag-Werte sind Konstanten und funktionieren im JVM-Test). Hilfsfunktion `share(text, flags = 0, restored = false) = launchRequestOf(Intent.ACTION_SEND, "text/plain", text, null, flags, restored)`:
- `url at the start imports the recipe`: `share("https://www.chefkoch.de/rezepte/1/a.html")` → `ImportRecipe` mit genau dieser Adresse.
- `url inside a chat message imports the recipe`: `share("Schau mal: https://www.chefkoch.de/rezepte/123/Gulasch.html.")` → `ImportRecipe("https://www.chefkoch.de/rezepte/123/Gulasch.html")`.
- `text without url becomes shared text`: `share("Milch, 2 Zwiebeln und Butter")` → `SharedText` mit demselben Text.
- `shortcut and widget actions map to their requests`: `ADD_ITEM` → `AddItem`, `VOICE_ITEM` → `VoiceItem`, `OPEN_SHOPPING` → `OpenShopping`, `OPEN_WEEKPLAN` → `OpenWeekplan`.
- `open recipe needs an id`: `OPEN_RECIPE` mit `null` → `null`; mit `"r1"` → `OpenRecipe("r1")`.
- `restored activity does not repeat the launch request`: `share("Milch", restored = true)` → `null`.
- `reopening from recent apps does not repeat the launch request`: `share("Milch", flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)` → `null`.
- `blank shares and unknown actions are ignored`: `share("")` → `null`; `Intent.ACTION_MAIN` → `null`.

`ShareDraftTest.kt` mit `text = "Hallo Schatz, kannst du noch was mitbringen?\nMilch\n2 Zwiebeln"`:
- `likely items start selected`: `shareDraftOf(text, null, "l1").selected == setOf(2, 3)`.
- `toggling twice restores the selection`: `draft.toggle(2).toggle(2) == draft`.
- `only selected entries are added`: `draft.toggle(3).selectedEntries.map { it.name } == listOf("Milch")`.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.LaunchRequestTest" --tests "com.helga.android.ShareDraftTest"` — Expected: FAIL.

- [ ] **Step 2: Implementieren** (Startweg, Navigation, ViewModel, Sheet, Snackbar, Strings)

- [ ] **Step 3: Tests und Build**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` — Expected: PASS, keine neuen Lint-Fehler.

- [ ] **Step 4: Plan pflegen und committen**

`plan.md` A10 abhaken; dort „Share-Target“ in der Ist-Analyse nachziehen. Commit: `Plattform A10: Text teilen → Artikel-Vorschau, Adresse irgendwo im Text → Rezept-Import, gemeinsamer Startweg`.

---

### Task 8: Spracheingabe und App-Kürzel (einkaufsliste A8, plattform A9)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/shopping/VoiceInput.kt`
- Create: `app/src/main/kotlin/com/helga/android/ui/AppShortcuts.kt`
- Create: `app/src/main/res/drawable/ic_shortcut_add.xml`, `ic_shortcut_mic.xml`, `ic_shortcut_weekplan.xml`
- Modify: `app/src/main/AndroidManifest.xml` (`<queries>`)
- Modify: `ShoppingListScreen.kt` (`QuickAddBar`, `LaunchedEffect(launchRequest)`, Snackbar-Aktion), `ShoppingListViewModel.kt`, `app/src/main/kotlin/com/helga/android/data/repository/ShoppingRepository.kt`, `MainActivity.kt`, `strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/ShoppingRepositoryQuickCaptureTest.kt`

**Interfaces:**
- Consumes: `ShoppingTextParser` (Task 6); `addEntries`, `messages`, `ShoppingMessage.ItemsAdded`, den `LaunchedEffect(launchRequest)` in `ShoppingListScreen`, `launchIntent`, `LaunchActions` (Task 7).
- Produces:
  - `object VoiceInput { fun isAvailable(context: Context): Boolean; fun intent(prompt: String): Intent }`:
    - `isAvailable` = `queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()`
    - `intent` setzt `EXTRA_LANGUAGE_MODEL = LANGUAGE_MODEL_FREE_FORM`, `EXTRA_LANGUAGE = "de-DE"`, `EXTRA_PROMPT = prompt`, `EXTRA_MAX_RESULTS = 1`
    - Manifest: `<queries><intent><action android:name="android.speech.action.RECOGNIZE_SPEECH" /></intent></queries>` (sonst sieht Android 11+ den Dienst nicht)
  - `@Composable fun rememberVoiceLauncher(onText: (String) -> Unit): (() -> Unit)?` — `null`, wenn nicht verfügbar. Bei `RESULT_OK` geht der erste nicht leere Eintrag aus `EXTRA_RESULTS` an `onText`; Abbruch oder leeres Ergebnis → nichts.
  - `ShoppingListViewModel.addSpokenItems(text: String)` — alle Einträge aus `parse(text)` (auch `likelyItem = false`) direkt in die aktive Liste, dann `ItemsAdded(n, ids)`. `fun undoAdded(ids: List<String>)` → `repository.softDeleteItemsById(ids)` + `triggerOneShot()`.
  - `ShoppingRepository.softDeleteItemsById(ids: List<String>)` — je ID `findItemById`; fehlende oder schon gelöschte überspringen; sonst `deleted = 1`, `updatedAt = now`, `dirty = 1`.
  - `QuickAddBar`: Hinten bei leerem Feld und vorhandener Spracherkennung ein `IconButton` mit `Icons.Filled.Mic`, `contentDescription = stringResource(R.string.voice_add_item)` („Artikel sprechen“); mit Text bleibt das „+“. Ein `FocusRequester` kommt als Parameter herein.
  - `LaunchedEffect(launchRequest)` aus Task 7 ergänzen: `AddItem` → `focusRequester.requestFocus()` und `LocalSoftwareKeyboardController.current?.show()`; `VoiceItem` → Sprach-Dialog starten, ohne Spracherkennung wie `AddItem`. Danach wie bisher `onLaunchHandled()`.
  - `AppShortcuts.publish(context: Context)` in `MainActivity.onCreate` → `ShortcutManagerCompat.setDynamicShortcuts`:
    - `add_item`: `shortcut_add_item_short` „Eintippen“ / `_long` „Artikel eintippen“, Aktion `ADD_ITEM`
    - `voice_item` (nur wenn `VoiceInput.isAvailable`): „Sprechen“ / „Artikel sprechen“, `VOICE_ITEM`
    - `weekplan`: „Wochenplan“ / „Wochenplan öffnen“, `OPEN_WEEKPLAN`
    - Intents über `launchIntent`; Symbole über `IconCompat.createWithResource` aus den drei Vektoren (24 dp, Material-Pfade „add“, „mic“, „calendar_today“, Farbe `#1B5E20`)
  - Strings: `voice_add_item` „Artikel sprechen“, `voice_prompt` „Was soll auf die Liste? Mehrere Artikel mit „und“ trennen“, `shopping_undo` „Rückgängig“ und die Kürzel-Texte oben.

- [ ] **Step 1: Failing Test** (`ShoppingRepositoryQuickCaptureTest.kt`, MockK auf `ShoppingDao`)
- `soft delete by id marks only existing items`: `findItemById("a")` → offener Artikel, `findItemById("b")` → `null`, `findItemById("c")` → Artikel mit `deleted = 1` → genau ein `upsertItem(match { it.id == "a" && it.deleted == 1 && it.dirty == 1 })`.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.ShoppingRepositoryQuickCaptureTest"` — Expected: FAIL.

- [ ] **Step 2: Implementieren**

- [ ] **Step 3: Tests und Build** — Run: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Expected: PASS.

- [ ] **Step 4: Plan pflegen und committen**

`../einkaufsliste/plan.md` A8 und `plan.md` A9 abhaken. Commit: `Einkaufsliste A8 + Plattform A9: Spracheingabe mit Rückgängig, App-Kürzel`.

---

### Task 9: Widget „Einkaufsliste“ und Heute-Widget (plattform A8)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/repository/ActiveListSnapshotSource.kt`
- Create: `app/src/main/kotlin/com/helga/android/ui/widget/WidgetEntryPoint.kt`, `ShoppingListWidget.kt`, `WidgetUpdater.kt`, `DayTicks.kt`
- Create: `app/src/main/res/xml/shopping_list_widget_info.xml`
- Modify: `app/src/main/kotlin/com/helga/android/ui/widget/TodayRecipeWidget.kt`, `app/src/main/kotlin/com/helga/android/data/wear/WearSyncPublisher.kt:56-85`, `HelgaApp.kt` (Start), `AndroidManifest.xml` (Receiver), `ShoppingRepository.kt`, `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt`, `app/proguard-rules.pro`, `strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/DayTicksTest.kt`; Modify `ShoppingRepositoryQuickCaptureTest.kt`

**Interfaces:**
- Consumes: `launchIntent`, `LaunchActions` (Task 7), `VoiceInput.isAvailable` (Task 8), `quantityLabel` (Task 6), `WearSnapshot(listId, listName, aisles: List<WearAisle(name, items: List<WearItem(id, name, quantity, unit, checked)>)>)` aus `:wear-protocol`.
- Produces:
  - `@Singleton class ActiveListSnapshotSource @Inject constructor(shoppingDao: ShoppingDao, preferences: AppPreferences, storeRepository: StoreRepository) { fun snapshots(): Flow<WearSnapshot?> }` — Code unverändert aus `WearSyncPublisher.snapshots()` verschoben; `WearSyncPublisher` nutzt die Klasse.
  - `@EntryPoint @InstallIn(SingletonComponent::class) interface WidgetEntryPoint { fun activeListSnapshots(): ActiveListSnapshotSource; fun shoppingRepository(): ShoppingRepository; fun weekplanDao(): WeekplanDao; fun syncScheduler(): SyncScheduler }`, Zugriff über `fun Context.widgetEntryPoint(): WidgetEntryPoint = EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)`. Kein `AppDatabase.build` mehr im Widget.
  - `ShoppingRepository.setChecked(itemId: String, checked: Boolean): Boolean` — `false` bei fehlendem, gelöschtem oder schon so stehendem Artikel; sonst `isChecked`, `updatedAt = now`, `dirty = 1` → `true`.
  - `WeekplanDao.observeTodayRecipe(date: String): Flow<TodayRecipeRow?>` mit `data class TodayRecipeRow(val id: String, val name: String)` — wie `observeTodayRecipeId`, zusätzlich `INNER JOIN recipes r ON r.id = wr.recipeId AND r.deleted = 0`. Damit überspringt sie gelöschte Rezepte und liefert den Namen gleich mit. `observeTodayRecipeId` und `recipeName` bleiben (`NotificationScheduler` nutzt sie).
  - `class ShoppingListWidget : GlanceAppWidget()` — `provideGlance` liest `snapshots().first()` und `VoiceInput.isAvailable(context)`:
    - Kopfzeile: Listenname (→ `OPEN_SHOPPING`), „+“ (→ `ADD_ITEM`), Mikrofon (→ `VOICE_ITEM`, nur wenn verfügbar)
    - darunter `LazyColumn`: Gänge in Snapshot-Reihenfolge, je Gang nur offene Artikel unter einer Gang-Überschrift (leer → `shopping_no_aisle` „Ohne Gang“)
    - Artikelzeile mit `quantityLabel`, Tipp → `actionRunCallback<CheckItemAction>(actionParametersOf(CheckItemAction.ITEM_ID to item.id))`
    - Leerzustände: `widget_shopping_all_done` „Alles erledigt“, `widget_shopping_no_list` „Keine Einkaufsliste“
    - Symbol-Knöpfe mit `contentDescription` aus `strings.xml`
  - `class CheckItemAction : ActionCallback` mit `ITEM_ID = ActionParameters.Key<String>("item_id")` — `setChecked(id, true)`; bei `true` folgt `syncScheduler().triggerOneShot()`; danach `ShoppingListWidget().update(context, glanceId)`. `class ShoppingListWidgetReceiver : GlanceAppWidgetReceiver()`.
  - `fun dayTicks(now: () -> LocalDateTime = LocalDateTime::now): Flow<LocalDate>` — sendet das heutige Datum, wartet bis 1 s nach Mitternacht, sendet erneut, endlos.
  - `@Singleton class WidgetUpdater @Inject constructor(@ApplicationContext context: Context, snapshots: ActiveListSnapshotSource, weekplanDao: WeekplanDao) { fun start() }`:
    - `snapshots().debounce(500)` → `ShoppingListWidget().updateAll(context)`
    - `dayTicks().flatMapLatest { weekplanDao.observeTodayRecipe(it.toString()) }.distinctUntilChanged()` → `TodayRecipeWidget().updateAll(context)`
    - Scope `CoroutineScope(SupervisorJob() + Dispatchers.Default)`; Start in `HelgaApp.onCreate()` neben `WearSyncPublisher`
  - `TodayRecipeWidget`:
    - liest per EntryPoint `observeTodayRecipe(LocalDate.now().toString()).first()`
    - Texte `widget_today_title` „Helga – %1$s“ (Wochentag) und `widget_no_recipe` „Kein Rezept geplant“
    - Tipp: mit Rezept → `launchIntent(context, OPEN_RECIPE, id)`, ohne → `OPEN_WEEKPLAN`
    - `updatePeriodMillis` bleibt 1 h als Rückfall für den Datumswechsel bei beendetem Prozess
  - `shopping_list_widget_info.xml`:
    - Maße: `minWidth` 180dp, `minHeight` 110dp, `minResizeWidth` 110dp, `minResizeHeight` 80dp, `targetCellWidth`/`targetCellHeight` 3
    - `resizeMode` `horizontal|vertical`, `widgetCategory` `home_screen`, `updatePeriodMillis` 0
    - Layouts: `initialLayout`/`previewLayout` `@layout/glance_default_loading_layout`
    - `description` `@string/widget_shopping_description` („Einkaufsliste zum Abhaken“)
  - `app/proguard-rules.pro`: `-keep public class * extends androidx.glance.appwidget.action.ActionCallback { public <init>(); }` — R8-Vollmodus hält bei Glances eigener Regel den Konstruktor nicht fest.

- [ ] **Step 1: Failing Tests**

`DayTicksTest.kt` (`runTest`, Turbine; `start = LocalDateTime.of(2026, 12, 9, 23, 59)`, `now = { start.plus(Duration.ofMillis(testScheduler.currentTime)) }`):
- `day ticks emit today and again after midnight`: erstes Element `2026-12-09`; nach `advanceTimeBy(61_001)` → `2026-12-10` (`advanceTimeBy` führt Aufgaben genau am Zielzeitpunkt nicht aus, daher 1 ms mehr).

`ShoppingRepositoryQuickCaptureTest.kt`:
- `setChecked ignores deleted items`: Artikel mit `deleted = 1` → Rückgabe `false`, kein `upsertItem`.
- `setChecked writes the new state with dirty flag`: offener Artikel → `true`, `upsertItem(match { it.isChecked == 1 && it.dirty == 1 })`.
- `setChecked twice does nothing the second time`: schon abgehakter Artikel → `false`, kein `upsertItem`.

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.DayTicksTest" --tests "com.helga.android.ShoppingRepositoryQuickCaptureTest"` — Expected: FAIL.

- [ ] **Step 2: Implementieren**

- [ ] **Step 3: Tests und Build** — Run: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Expected: PASS; im gebauten Manifest stehen beide Widget-Receiver.

- [ ] **Step 4: Plan pflegen und committen**

`plan.md` A8 abhaken. Commit: `Plattform A8: Widget Einkaufsliste zum Abhaken, Heute-Widget aktuell und ohne zweite Datenbank`.

---

### Task 10: Schneller Release-Build, CI und Anleitung (plattform A7)

**Files:**
- Modify: `app/build.gradle.kts` (Block `release`), `wear/build.gradle.kts` (Block `release`)
- Create: `app/src/main/baseline-prof.txt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/settings/SettingsScreen.kt` (letzte Zeile), `strings.xml`
- Modify: `.github/workflows/android-ci.yml`
- Delete: `benchmark/`
- Modify: `doku/installation-handy-und-uhr.md`, `doku/wear-installation.md`, `plan.md` (Ist-Analyse „Build“, „CI“, Umfang „Benchmark“)

**Interfaces:**
- Consumes: alle vorherigen Tasks (der Release-Build prüft R8 über den ganzen Stand, auch die Glance-Aktion aus Task 9).
- Produces:
  - `release` in `app/build.gradle.kts`: `applicationIdSuffix = ".debug"` mit Kommentar „Frage 19: gleicher Paketname wie Debug → drüberinstallieren ohne Datenverlust, Uhr bleibt verbunden“ und `ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }`. Der Debug-Build behält alle ABIs (Emulator).
  - `release` in `wear/build.gradle.kts`: `applicationIdSuffix = ".debug"`.
  - `baseline-prof.txt` (Regeln mit Platzhaltern, kompiliert den App-Code beim Installieren vor):
    ```
    HSPLcom/helga/android/**->**(**)**
    Lcom/helga/android/**;
    ```
  - Einstellungen, letzte Zeile: `settings_version` „Version %1$s (Build %2$d) · %3$s“ mit `BuildConfig.VERSION_NAME`, `BuildConfig.VERSION_CODE` und `build_release` „schneller Build“ bzw. `build_debug` „Debug-Build“ je nach `BuildConfig.DEBUG`.
  - CI:
    - nach „Assemble debug APKs“ der Schritt `./gradlew :app:assembleRelease :wear:assembleRelease --no-daemon`
    - Uploads `app-release-apk` (`app/build/outputs/apk/release/app-release.apk`) und `wear-release-apk` (`wear/build/outputs/apk/release/wear-release.apk`), je `if-no-files-found: error`
    - die Debug-Uploads bleiben
    - Server-Job zusätzlich `pip install pytest` und `cd server && python -m pytest -q`

- [ ] **Step 1: Build-Änderungen, Profil, Versionszeile, CI; `benchmark/` löschen**

- [ ] **Step 2: Release bauen und prüfen**

Run: `./gradlew :app:assembleRelease :wear:assembleRelease`. Expected: BUILD SUCCESSFUL. Dann mit `aapt2` und `apksigner` aus `<sdk.dir>/build-tools/<neueste>/` (`sdk.dir` steht in `local.properties`). Die Vergleichswerte stammen aus einem Probe-Build vom 2026-12-09 mit genau diesen Build-Änderungen:
- `aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -1` → `package: name='com.helga.android.debug'`; dasselbe für `wear-release.apk`.
- `apksigner verify --print-certs` für beide Release-APKs und `app-debug.apk` → überall derselbe `SHA-256 digest` (Probe: `4edf2cd1…e220`).
- `unzip -l app-release.apk | grep lib/` → nur `arm64-v8a` und `armeabi-v7a`.
- `wc -l app/build/intermediates/combined_art_profile/release/compileReleaseArtProfile/baseline-prof.txt` → weit über 5 444 Zeilen (so viele hat das Profil nur mit Bibliotheken; Probe mit App-Regeln: 17 819). Im APK ist `assets/dexopt/baseline.prof` größer als 7 576 Bytes (Probe: 8 382).
- Größe: Handy ≈ 31 MB (Probe: 31,3 MB; Release mit allen ABIs 65,7 MB, installierter Debug-Build 87,5 MB), Uhr ≈ 1,5 MB.

- [ ] **Step 3: Volle Prüfung**

Run: `./gradlew :app:lintDebug :wear:lintDebug :app:testDebugUnitTest :wear:testDebugUnitTest :wear-protocol:testDebugUnitTest` und `cd server && python -m pytest -q` — Expected: alles grün.

- [ ] **Step 4: Anleitung**

In `doku/installation-handy-und-uhr.md`:
- Neuer Abschnitt „Schneller Build“: Artefakte `app-release-apk` und `wear-release-apk`; einfach über die installierte App installieren (Daten und Uhr-Verbindung bleiben); Kontrolle in den Einstellungen („schneller Build“); Rückweg = Debug-APK desselben oder eines neueren Stands drüberinstallieren.
- Server neu bauen (`cd server && make deploy`). Die Reihenfolge App/Server ist egal: Ohne `recipe_extras` verhält sich die App wie bisher.
- Hinweis: Der Release-Build ist sofort schneller. Das Startprofil wirkt voll, sobald Android die App im Leerlauf optimiert hat (meist über Nacht am Ladegerät); mit PC geht es sofort per `adb shell cmd package compile -m speed-profile -f com.helga.android.debug`.
- Testliste um die Abnahme unten ergänzen.

In `doku/wear-installation.md`: Release-Artefakt nennen.

- [ ] **Step 5: Plan pflegen und committen**

`plan.md` A7 abhaken; Ist-Analyse (Build, CI, Benchmark) korrigieren; `../README.md` und `../ROADMAP.md` (Nachtrag 2026-12-09) auf ✅. Commit: `Plattform A7: schneller Release-Build für Handy und Uhr, gleicher Paketname, nur ARM, CI liefert Debug und Release`.

---

## Abnahme auf dem Gerät (durch den Nutzer)

Hier gab es weder Handy noch Uhr noch Emulator — diese Punkte sind nur kompiliert und per Unit-Test geprüft, nicht gelaufen.

1. Release-APK über die Debug-App installieren: Rezepte, Listen, Einstellungen und die Uhr-Verbindung sind noch da; in den Einstellungen steht „schneller Build“.
2. Erster Sync nach dem Update auf **beiden** Handys: Die Favoriten beider Handys sind danach auf beiden gesetzt; ein neuer Stern auf Handy A erscheint nach dem Sync auf Handy B, eine Notiz von B auf A.
3. Zehn Artikel schnell hintereinander abhaken: Auf dem anderen Handy kommen alle an.
4. Flugmodus: Rezeptbilder bleiben sichtbar.
5. Aus WhatsApp „Milch, 2 Zwiebeln und Butter“ teilen → Vorschau mit drei Haken. Einen Chefkoch-Link mit Begleittext teilen → Rezept-Import. Danach drehen: keine zweite Vorschau.
6. Mikrofon: „Milch, zwei Liter Wasser und Brot“ → drei Artikel; „Rückgängig“ entfernt alle drei.
7. App-Symbol lange drücken: drei Kürzel, jedes funktioniert — auch bei schon offener App.
8. Widget „Einkaufsliste“: Abhaken auf dem Startbildschirm → App und Uhr zeigen den Haken.
9. Heute-Widget: Rezept im Wochenplan tauschen → Widget sofort aktuell; ein Tipp öffnet das Rezept.
10. Rückweg testen: Debug-APK desselben Stands drüberinstallieren → alles noch da.
11. Helga in „Zuletzt verwendet“ wegwischen (oder das Handy neu starten) und öffnen → direkt die Einkaufsliste, nicht die Einrichtungsseite (Verdacht aus Task 7).
