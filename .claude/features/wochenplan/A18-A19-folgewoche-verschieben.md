# Folgewoche und Verschieben (A18 + A19) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eine Woche zeigt nur noch ihre eigenen Tage (Montag + Zeitraum + selbst angehängte
Tage), und ein Rezept lässt sich per Knopf an denselben Wochentag der nächsten Woche
verschieben — festgesetzt, mit „Rückgängig".

**Architecture:** Ein angehängter Tag merkt sich das Montagsdatum seiner Woche
(`WeekplanDayEntity.appendedToWeek`, Room 37→38, Sync App + Server). Welche Tage zu einer
Woche gehören, entscheiden reine Funktionen in `ui/weekplan/WeekplanWeek.kt`; das ViewModel
filtert damit das bisherige 14-Tage-Fenster, sodass Export, Wochenbilanz, Nährwerte und
Planung automatisch nur noch die eigenen Tage sehen. Verschieben ändert nur den Tag des
Eintrags (`WeekplanRepository.moveRecipe`) und liefert ein `WeekplanUndo` wie Tauschen.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3), Room (exportSchema),
Hilt, Moshi; Tests JUnit4 + MockK + kotlinx-coroutines-test + Turbine. Server: FastAPI,
Pydantic, aiosqlite, pytest.

**Spec:** [plan.md](plan.md) — Abschnitte „Bugs" (Fund „Folgewoche erscheint in der aktuellen
Woche"), „Interview Verschieben und Folgewoche (2026-12-06)" (Fragen 21–31 und „Ohne Rückfrage
entschieden"), „Ziele", „Entscheidungen" vom 2026-12-06, Backlog **A18** und **A19**.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Compose-Code.
- Jede lokale Änderung setzt `updatedAt = System.currentTimeMillis()` und `dirty = 1`; gelöscht wird nur weich (`deleted = 1`) — `.claude/guidelines/sync-patterns.md`.
- Jede ViewModel-Methode, die schreibt, ruft danach `syncScheduler.triggerOneShot()`.
- Kein `!!`; Events als `sealed interface`; `MutableStateFlow`/`MutableSharedFlow` privat — `.claude/guidelines/kotlin-quality.md`.
- Jedes Icon mit `contentDescription` (rein dekorativ: `null`), Touch-Ziele ≥ 48 dp, Aktionen, die etwas wegnehmen, mit „Rückgängig" — `.claude/guidelines/ux-accessibility.md`.
- Room-Version 38; `app/schemas/com.helga.android.data.local.AppDatabase/38.json` wird mit eingecheckt.
- Eine Woche = Tage ab Montag mit `planDate < Montag + Zeitraum` (7/10/14 aus `preferences.weekplanDays`) plus Tage mit `appendedToWeek == Montag` (ISO, `yyyy-MM-dd`); höchstens 14 Tage ab Montag (`MAX_WEEK_DAYS`).
- Ein angehängter Tag erscheint zusätzlich normal in der Folgewoche (Frage 26); „Tag abhängen" ändert nur `appendedToWeek`, löscht nie Tag, Rezepte oder Extras (Frage 31).
- „Plan erstellen" und „Letzte Woche übernehmen" planen alle angezeigten Tage, angehängte eingeschlossen (Frage 30).
- Verschieben = gleicher Wochentag + 7 Tage, Eintrag behält Id und Mahlzeit, wird festgesetzt (`isLocked = 1`), hängt sich hinter vorhandene Rezepte, hebt „Kein Kochen" am Zieltag auf; „Rückgängig" stellt alles wieder her, auch „Kein Kochen" (Fragen 23, 27–29).
- Der Server wird vor dem App-Update ausgerollt (`cd server && make deploy`).
- Nach jedem Task committen; kein Pull Request ohne ausdrücklichen Auftrag.

## Review Focus

- **Tage der Folgewoche, die nicht durch „+ Tag" entstanden sind** (Blättern, Verschieben, Sync von einem anderen Gerät): bleiben in der aktuellen Woche unsichtbar, auch für Export, Bilanz und Planung — Tests `days of the following week stay out unless appended to this week` (Task 2) und `week hides the following week's days but shows days appended to it` (Task 4).
- **Angehängter Tag mit Rezepten der Folgewoche, dann „Tag abhängen":** nichts wird gelöscht, der Tag lebt in der Folgewoche weiter — Test `detaching a day only clears its week link` (Task 3).
- **Verschieben auf einen „Kein Kochen"-Tag, danach „Rückgängig"** (auch nachdem der Sync schon hochgeladen hat): Rezept zurück am alten Tag mit frischem Zeitstempel, Zieltag wieder „Kein Kochen" — Test `moving onto a no-cooking day lifts the mark and undo sets it again` (Task 3).
- **Verschieben in eine Woche, die nie geöffnet wurde:** Der Zieltag wird angelegt — Test `moving to a day nobody opened yet creates that day` (Task 3).
- **10/14-Tage-Einstellung und die 14-Tage-Grenze:** Basistage folgen der Einstellung, ein früher angehängter Tag im Zeitraum erscheint nicht doppelt, über 14 Tage hinaus lässt sich nichts anhängen; Jahreswechsel beim Verschieben — Tests `ten-day setting shows ten days without duplicates`, `next day to append follows the last shown day and stops after fourteen days`, `same weekday next week crosses the year` (Task 2).

---

### Task 1: Angehängte Tage im Datenmodell — Migration 37→38, Sync App + Server

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/local/entity/WeekplanDayEntity.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/local/AppDatabase.kt` (`version`, `MIGRATION_37_38`, `addMigrations`)
- Create: `app/schemas/com.helga.android.data.local.AppDatabase/38.json` (erzeugt der Build)
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (`WeekplanDayDto`)
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt` (`WeekplanDayDto.toEntity()`, `WeekplanDayEntity.toDto()`)
- Modify: `server/app/db.py` (`SCHEMA` → `weekplan_days`, `ADDED_COLUMNS["weekplan_days"]`), `server/app/models.py` (`WeekplanDayRecord`), `server/app/sync.py` (`TABLE_COLUMNS["weekplan_days"]`)
- Test: `app/src/test/kotlin/com/helga/android/SyncEngineTest.kt`; Create `server/tests/test_sync_weekplan_appended.py`

**Interfaces:**
- Consumes: —
- Produces: `WeekplanDayEntity.appendedToWeek: String = ""` (Feld direkt nach `isLocked`; ISO-Montag der Woche, an die der Tag mit „+ Tag" angehängt wurde, leer = nicht angehängt) · `WeekplanDayDto.appendedToWeek: String = ""` mit `@Json(name = "appended_to_week")` · Server: Spalte `weekplan_days.appended_to_week TEXT NOT NULL DEFAULT ''`, `WeekplanDayRecord.appended_to_week: str = ""`, in `TABLE_COLUMNS` direkt nach `"is_locked"`.

- [ ] **Step 1: Failing App-Test** — in `SyncEngineTest` ans Ende, nach dem Muster von `recipe lock travels both ways through sync`; fehlende Imports (`WeekplanDayEntity`, `WeekplanDayDto`) ergänzen:

```kotlin
@Test
fun `appended week travels both ways through sync`() = runTest {
    coEvery { api.pull(any()) } returns SyncPullResponse(
        serverTs = 500L,
        weekplanDays = listOf(
            WeekplanDayDto(id = "d1", planDate = "2026-12-14", appendedToWeek = "2026-12-07", updatedAt = 200L),
        ),
    )
    coEvery { weekplanDao.dirtyDays() } returns listOf(
        WeekplanDayEntity(id = "d2", planDate = "2026-12-15", appendedToWeek = "2026-12-07", updatedAt = 300L, dirty = 1),
    )
    val pushed = slot<SyncPushRequest>()
    coEvery { api.push(capture(pushed)) } returns SyncPullResponse(serverTs = 500L)

    engine.runFullSync()

    coVerify { weekplanDao.upsertDays(match { it.single().appendedToWeek == "2026-12-07" }) }
    assertEquals("2026-12-07", pushed.captured.weekplanDays.single().appendedToWeek)
}
```

- [ ] **Step 2: Failing Server-Test** — `server/tests/test_sync_weekplan_appended.py`, Aufbau wie `test_sync_weekplan_lock.py` (gleicher Docstring-Stil, `sys.path`-Zeile, `FIELD = PAYLOAD_FIELD["weekplan_days"]`). `_old_database(path)` legt `weekplan_days` im Stand vor A18 an (Spalten `id, plan_date, note, is_quick_day, is_guest_day, is_skipped, is_locked, updated_at, deleted`, ohne `appended_to_week`) mit der Zeile `('old', '2026-12-07', …, updated_at 1)`. Tests:

```python
def test_appended_week_survives_push_and_pull_and_old_rows_default_to_empty(tmp_path, monkeypatch):
    path = str(tmp_path / "recipes.db")
    _old_database(path)
    monkeypatch.setattr(db, "DB_PATH", path)

    async def scenario():
        await db.init_db()
        record = WeekplanDayRecord(id="d1", plan_date="2026-12-14", appended_to_week="2026-12-07", updated_at=100)
        await push_records(SyncPushRequest(**{FIELD: [record]}))
        return await pull_since(0)

    pulled = {r.id: r for r in getattr(asyncio.run(scenario()), FIELD)}
    assert pulled["d1"].appended_to_week == "2026-12-07"
    assert pulled["old"].appended_to_week == ""


def test_payload_without_appended_field_stays_valid():
    assert WeekplanDayRecord(id="d2", plan_date="2026-12-15", updated_at=100).appended_to_week == ""
```

- [ ] **Step 3: Beide Tests scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.SyncEngineTest"`
Expected: Kompilierfehler `No parameter with name 'appendedToWeek' found.`

Run: `cd server && python -m pytest tests/test_sync_weekplan_appended.py -q`
Expected: FAIL mit `AttributeError: 'WeekplanDayRecord' object has no attribute 'appended_to_week'`

- [ ] **Step 4: Feld durch alle Schichten reichen** — Entity-Feld mit KDoc „ISO-Montag der Woche, an die dieser Tag mit „+ Tag" angehängt wurde; leer = nicht angehängt. Der Tag gehört trotzdem auch zu seiner eigenen Woche (wochenplan A18)."; DTO-Feld; beide Mapper `appendedToWeek = appendedToWeek`; Server: Spalte im `CREATE TABLE`, `("appended_to_week", "TEXT NOT NULL DEFAULT ''")` in `ADDED_COLUMNS["weekplan_days"]`, Pydantic-Feld, `TABLE_COLUMNS`.

- [ ] **Step 5: Migration** — `version = 38`, `MIGRATION_37_38` hinten an `addMigrations(...)` anhängen; einziger Befehl: `ALTER TABLE weekplan_days ADD COLUMN appendedToWeek TEXT NOT NULL DEFAULT ''`. Bestehende Verlängerungen werden nicht erraten (Entscheidung 2026-12-06).

- [ ] **Step 6: Schema erzeugen und die Spalten prüfen** (keine Instrumented-Tests im Projekt)

Run: `./gradlew :app:compileDebugKotlin` — danach existiert `38.json`.

Run:
```bash
python3 - <<'EOF'
import json, sqlite3
base = 'app/schemas/com.helga.android.data.local.AppDatabase/'
con = sqlite3.connect(':memory:')
for e in json.load(open(base + '37.json'))['database']['entities']:
    con.execute(e['createSql'].replace('${TABLE_NAME}', e['tableName']))
con.execute("ALTER TABLE weekplan_days ADD COLUMN appendedToWeek TEXT NOT NULL DEFAULT ''")
want = [e for e in json.load(open(base + '38.json'))['database']['entities'] if e['tableName'] == 'weekplan_days'][0]['fields']
got = {r[1]: r[3] for r in con.execute("PRAGMA table_info(weekplan_days)")}
print('columns match 38.json:', sorted(got) == sorted(f['columnName'] for f in want))
print('appendedToWeek not null:', got['appendedToWeek'] == 1, [f['notNull'] for f in want if f['columnName'] == 'appendedToWeek'])
EOF
```
Expected:
```
columns match 38.json: True
appendedToWeek not null: True [True]
```

- [ ] **Step 7: Tests grün**

Run: `./gradlew :app:testDebugUnitTest` → `BUILD SUCCESSFUL`
Run: `cd server && python -m pytest tests -q` → `8 passed` (2 neue, 2 Schloss, 4 Paketgrößen)

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/data app/schemas/com.helga.android.data.local.AppDatabase/38.json \
  app/src/test/kotlin/com/helga/android/SyncEngineTest.kt server/app server/tests/test_sync_weekplan_appended.py
git commit -m "Wochenplan A18: angehängte Tage merken sich ihre Woche (Room 38, Sync App + Server)"
```

---

### Task 2: Welche Tage gehören zur Woche — reine Funktionen

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanWeek.kt`
- Test: `app/src/test/kotlin/com/helga/android/WeekplanWeekTest.kt`

**Interfaces:**
- Consumes: `WeekplanDayEntity.appendedToWeek` (Task 1)
- Produces (Paket `com.helga.android.ui.weekplan`):
  - `const val MAX_WEEK_DAYS = 14`
  - `fun weekDays(monday: LocalDate, planDays: Int, candidates: List<WeekplanDayEntity>): List<WeekplanDayEntity>` — behält Tage mit `monday <= planDate < monday + planDays` oder `appendedToWeek == monday.toString()`, nie vor `monday` oder nach `monday + 13`; Tage mit unlesbarem `planDate` fallen raus; Ergebnis nach `planDate` sortiert
  - `fun nextDayToAppend(monday: LocalDate, shown: List<WeekplanDayEntity>): LocalDate?` — Tag nach dem spätesten gezeigten (ohne Tage: `monday`); `null` ab `monday + MAX_WEEK_DAYS`
  - `fun lastDetachableDay(monday: LocalDate, shown: List<WeekplanDayEntity>): WeekplanDayEntity?` — der späteste gezeigte Tag, nur wenn `appendedToWeek == monday.toString()`
  - `fun sameWeekdayNextWeek(planDate: String): String` — ISO-Datum + 7 Tage

- [ ] **Step 1: Failing Tests** — `WeekplanWeekTest.kt`:

```kotlin
package com.helga.android

import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.ui.weekplan.lastDetachableDay
import com.helga.android.ui.weekplan.nextDayToAppend
import com.helga.android.ui.weekplan.sameWeekdayNextWeek
import com.helga.android.ui.weekplan.weekDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** Welche Tage eine Woche zeigt (wochenplan A18) und wohin Verschieben zielt (A19). */
class WeekplanWeekTest {

    private val monday = LocalDate.of(2026, 12, 7)
    private fun day(date: String, appendedTo: String = "") =
        WeekplanDayEntity(id = date, planDate = date, appendedToWeek = appendedTo)
    private fun days(count: Int) = (0 until count).map { day(monday.plusDays(it.toLong()).toString()) }
    private val thisWeek = days(7)

    @Test
    fun `days of the following week stay out unless appended to this week`() {
        val candidates = thisWeek + day("2026-12-14") + day("2026-12-15") + day("")
        assertEquals(thisWeek, weekDays(monday, 7, candidates))
    }

    @Test
    fun `appended days belong to the week whose monday they name`() {
        val appended = day("2026-12-14", appendedTo = "2026-12-07")
        val appendedToNextWeek = day("2026-12-15", appendedTo = "2026-12-14")
        assertEquals(thisWeek + appended, weekDays(monday, 7, thisWeek + appended + appendedToNextWeek))
    }

    @Test
    fun `ten-day setting shows ten days without duplicates`() {
        val ten = days(10)
        val candidates = ten.take(7) + ten[7].copy(appendedToWeek = "2026-12-07") + ten.drop(8) + day("2026-12-17")
        assertEquals(candidates.take(10), weekDays(monday, 10, candidates.shuffled(Random(1))))
    }

    @Test
    fun `next day to append follows the last shown day and stops after fourteen days`() {
        assertEquals(LocalDate.of(2026, 12, 14), nextDayToAppend(monday, thisWeek))
        assertEquals(monday, nextDayToAppend(monday, emptyList()))
        assertNull(nextDayToAppend(monday, days(14)))
    }

    @Test
    fun `only the last day can be detached and only when appended to this week`() {
        val appended = day("2026-12-14", appendedTo = "2026-12-07")
        assertEquals(appended, lastDetachableDay(monday, thisWeek + appended))
        assertNull(lastDetachableDay(monday, thisWeek))
        assertNull(lastDetachableDay(monday, thisWeek + day("2026-12-14", appendedTo = "2026-11-30")))
    }

    @Test
    fun `same weekday next week crosses the year`() {
        assertEquals("2026-12-15", sameWeekdayNextWeek("2026-12-08"))
        assertEquals("2027-01-05", sameWeekdayNextWeek("2026-12-29"))
    }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanWeekTest"`
Expected: Kompilierfehler `Unresolved reference 'weekDays'.`

- [ ] **Step 3: `WeekplanWeek.kt` schreiben** — Dateikopf-Kommentar „Welche Tage zu einer Woche gehören (wochenplan A18) — reine Funktionen ohne Room"; Signaturen und Regeln wie im Interfaces-Block; Datumsparsing mit `runCatching { LocalDate.parse(it.planDate) }.getOrNull()`.

- [ ] **Step 4: Grün sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanWeekTest"`
Expected: `BUILD SUCCESSFUL`, 6 Tests

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanWeek.kt app/src/test/kotlin/com/helga/android/WeekplanWeekTest.kt
git commit -m "Wochenplan A18: Wochentage als reine Funktionen (eigene + angehängte Tage)"
```

---

### Task 3: Repository — Tag anhängen/abhängen, Rezept verschieben, „Rückgängig"

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/model/WeekplanPlanChange.kt` (`WeekplanUndo`)
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/WeekplanRepository.kt`
- Test: `app/src/test/kotlin/com/helga/android/WeekplanRepositoryPlanTest.kt`

**Interfaces:**
- Consumes: `WeekplanDayEntity.appendedToWeek` (Task 1)
- Produces:
  - `WeekplanDao.setAppendedToWeek(id: String, weekMonday: String, ts: Long)` — `UPDATE weekplan_days SET appendedToWeek = :weekMonday, updatedAt = :ts, dirty = 1 WHERE id = :id`
  - `WeekplanRepository.setAppendedToWeek(dayId: String, weekMonday: String)` — leerer `weekMonday` = abhängen
  - `WeekplanUndo.reskipDayIds: List<String> = emptyList()` (drittes Feld) — Tage, die „Rückgängig" wieder auf „Kein Kochen" setzt
  - `suspend fun WeekplanRepository.moveRecipe(entry: WeekplanRecipeEntity, targetDate: String): WeekplanUndo` — Zieltag per `getOrCreateDay(targetDate)`; war er „Kein Kochen", `weekplanDao.setSkipped(id, 0, ts)`; dann `upsertWeekplanRecipe(entry.copy(weekplanDayId = ziel.id, position = (maxRecipePosition(ziel.id) ?: -1) + 1, isLocked = 1, updatedAt = ts, dirty = 1))`; liefert `WeekplanUndo(restore = listOf(entry), reskipDayIds = listOfNotNull(ziel.id falls er übersprungen war))`
  - `WeekplanRepository.undo(undo)` setzt nach dem Zurückschreiben jeden Tag aus `reskipDayIds` per `weekplanDao.setSkipped(id, 1, ts)` (nicht über `setSkipped(…, true)` des Repositorys — das würde den Tag leeren)

- [ ] **Step 1: Failing Tests** — in `WeekplanRepositoryPlanTest` ans Ende; Import `WeekplanDayEntity` ergänzen:

```kotlin
@Test
fun `moving puts the entry locked behind the target day's recipes and undo brings it back`() = runTest {
    coEvery { dao.findDayByDate("2026-12-15") } returns WeekplanDayEntity(id = "t", planDate = "2026-12-15")
    coEvery { dao.maxRecipePosition("t") } returns 1
    val moved = slot<WeekplanRecipeEntity>()
    coEvery { dao.upsertWeekplanRecipe(capture(moved)) } returns Unit
    val original = entry("e")

    val undo = repository.moveRecipe(original, "2026-12-15")

    assertEquals(original.copy(weekplanDayId = "t", position = 2, isLocked = 1, updatedAt = moved.captured.updatedAt, dirty = 1), moved.captured)
    assertTrue(moved.captured.updatedAt > original.updatedAt)
    coVerify(exactly = 0) { dao.setSkipped(any(), any(), any()) }
    assertEquals(WeekplanUndo(restore = listOf(original)), undo)
}

@Test
fun `moving onto a no-cooking day lifts the mark and undo sets it again`() = runTest {
    coEvery { dao.findDayByDate("2026-12-15") } returns WeekplanDayEntity(id = "t", planDate = "2026-12-15", isSkipped = 1)
    val original = entry("e")

    val undo = repository.moveRecipe(original, "2026-12-15")

    coVerify { dao.setSkipped("t", 0, any()) }
    assertEquals(listOf("t"), undo.reskipDayIds)

    val restored = slot<List<WeekplanRecipeEntity>>()
    coEvery { dao.upsertWeekplanRecipes(capture(restored)) } returns Unit
    repository.undo(undo)

    assertEquals("d1", restored.captured.single().weekplanDayId)
    assertTrue(restored.captured.single().updatedAt > original.updatedAt)
    coVerify { dao.setSkipped("t", 1, any()) }
}

@Test
fun `moving to a day nobody opened yet creates that day`() = runTest {
    coEvery { dao.findDayByDate("2026-12-15") } returns null
    val created = slot<WeekplanDayEntity>()
    coEvery { dao.upsertDay(capture(created)) } returns Unit
    val moved = slot<WeekplanRecipeEntity>()
    coEvery { dao.upsertWeekplanRecipe(capture(moved)) } returns Unit

    repository.moveRecipe(entry("e"), "2026-12-15")

    assertEquals("2026-12-15", created.captured.planDate)
    assertEquals(created.captured.id, moved.captured.weekplanDayId)
}

@Test
fun `detaching a day only clears its week link`() = runTest {
    repository.setAppendedToWeek("t", "")

    coVerify { dao.setAppendedToWeek("t", "", any()) }
    coVerify(exactly = 0) { dao.softDeleteDay(any(), any()) }
    coVerify(exactly = 0) { dao.softDeleteWeekplanRecipe(any(), any()) }
    coVerify(exactly = 0) { dao.softDeleteExtra(any(), any()) }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanRepositoryPlanTest"`
Expected: Kompilierfehler `Unresolved reference 'moveRecipe'.`

- [ ] **Step 3: DAO-Query, `WeekplanUndo.reskipDayIds`, `setAppendedToWeek`, `moveRecipe`, Erweiterung von `undo`** wie im Interfaces-Block; KDoc an `moveRecipe`: „Verschiebt einen Eintrag an [targetDate] (wochenplan A19): gleiche Id und Mahlzeit, festgesetzt, hinter die Rezepte des Zieltags; hebt dort „Kein Kochen" auf."

- [ ] **Step 4: Grün sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanRepositoryPlanTest"`
Expected: `BUILD SUCCESSFUL`, 9 Tests (5 bisherige + 4 neue)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/data app/src/test/kotlin/com/helga/android/WeekplanRepositoryPlanTest.kt
git commit -m "Wochenplan A18/A19: Tag an-/abhängen und Rezept verschieben im Repository"
```

---

### Task 4: ViewModel — Wochentage filtern, anhängen, abhängen, verschieben

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt`
- Modify: `app/src/test/kotlin/com/helga/android/WeekplanViewModelBalanceTest.kt` (Setup)
- Test: Create `app/src/test/kotlin/com/helga/android/WeekplanViewModelWeekTest.kt`

**Interfaces:**
- Consumes: `weekDays`, `nextDayToAppend`, `lastDetachableDay`, `sameWeekdayNextWeek`, `MAX_WEEK_DAYS` (Task 2); `WeekplanRepository.setAppendedToWeek`, `moveRecipe` (Task 3)
- Produces:
  - `days`: `combine(_weekOffset, preferences.weekplanDays)` → `flatMapLatest` auf `repository.observeDaysBetween(monday, monday + MAX_WEEK_DAYS - 1)` → `.map { weekDays(monday, planDays, it) }`; der Kommentar zum 14-Tage-Fenster wird durch einen Verweis auf A18 ersetzt
  - `canExtendWeek`: `combine(_weekOffset, days) { o, d -> nextDayToAppend(mondayForOffset(o), d) != null }`
  - `val detachableDay: StateFlow<WeekplanDayEntity?>` — `combine(_weekOffset, days) { o, d -> lastDetachableDay(mondayForOffset(o), d) }`
  - `addDayToWeek()`: Datum aus `nextDayToAppend(monday, days.value)` (sonst nichts tun), `getOrCreateDay`, und nur wenn das Datum `>= monday + preferences.weekplanDays.first()` liegt: `repository.setAppendedToWeek(day.id, monday.toString())`
  - `fun detachDay(day: WeekplanDayEntity)` — `setAppendedToWeek(day.id, "")`, Auswahl zurücksetzen, falls dieser Tag gewählt war
  - `planningWindow()` liefert `days.value` (alle angezeigten Tage); `planPreview` = `combine(days, weekRecipes) { d, r -> planPreview(d, r) }` — `preferences.weekplanDays` fällt dort weg
  - `WeekplanEvent.Moved(val targetDate: String, override val undo: WeekplanUndo)`
  - `fun moveToNextWeek(entry: WeekplanRecipeEntity, planDate: String)` — Ziel `sameWeekdayNextWeek(planDate)`, `repository.moveRecipe`, `recordHistory(entry.recipeId, ziel)`, Sync, dann `Moved(ziel, undo)`

- [ ] **Step 1: Failing Tests** — `WeekplanViewModelWeekTest.kt`, Setup wie `WeekplanViewModelBalanceTest` (`Dispatchers.setMain(UnconfinedTestDispatcher())`, ViewModel mit benannten Argumenten, übrige Abhängigkeiten `mockk(relaxed = true)`), dazu:

```kotlin
private val monday = LocalDate.now().with(DayOfWeek.MONDAY)
private val own = (0..6).map { WeekplanDayEntity(id = "o$it", planDate = monday.plusDays(it.toLong()).toString()) }
private val nextMonday = WeekplanDayEntity(id = "n0", planDate = monday.plusDays(7).toString())
private val stored = MutableStateFlow(own + nextMonday)
private val repository = mockk<WeekplanRepository>(relaxed = true) {
    every { observeDaysBetween(any(), any()) } returns stored
}
private val preferences = mockk<AppPreferences>(relaxed = true) {
    every { weekplanDays } returns flowOf(7)
}
private val syncScheduler = mockk<SyncScheduler>(relaxed = true)

@Test
fun `week hides the following week's days but shows days appended to it`() = runTest {
    viewModel.days.test {
        assertEquals(emptyList<WeekplanDayEntity>(), awaitItem())
        assertEquals(own, awaitItem())
        stored.value = own + nextMonday.copy(appendedToWeek = monday.toString())
        assertEquals(own + nextMonday.copy(appendedToWeek = monday.toString()), awaitItem())
    }
}

@Test
fun `appending a day past the planning period links it to this week`() = runTest {
    coEvery { repository.getOrCreateDay(nextMonday.planDate) } returns nextMonday
    viewModel.days.test {
        skipItems(2)
        viewModel.addDayToWeek()
        cancelAndIgnoreRemainingEvents()
    }
    coVerify { repository.setAppendedToWeek("n0", monday.toString()) }
}

@Test
fun `moving a recipe targets the same weekday next week and offers undo`() = runTest {
    val entry = WeekplanRecipeEntity(id = "e1", weekplanDayId = "o1", recipeId = "r1")
    val undo = WeekplanUndo(restore = listOf(entry))
    coEvery { repository.moveRecipe(entry, "2026-12-15") } returns undo

    viewModel.events.test {
        viewModel.moveToNextWeek(entry, "2026-12-08")
        assertEquals(WeekplanEvent.Moved("2026-12-15", undo), awaitItem())
    }
    coVerify { syncScheduler.triggerOneShot() }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanViewModelWeekTest"`
Expected: Kompilierfehler `Unresolved reference 'moveToNextWeek'.`

- [ ] **Step 3: ViewModel umstellen** wie im Interfaces-Block. KDoc an `planningWindow()`: „Alle Tage der angezeigten Woche, angehängte eingeschlossen (wochenplan A18, Frage 30)."

- [ ] **Step 4: Bilanz-Test an das neue Wochenmodell anpassen** — In `WeekplanViewModelBalanceTest` liegt der Tag `d1` fest auf `2026-12-07` und fiele je nach Testdatum aus der Woche; außerdem liefert ein relaxed gemocktes `weekplanDays` nie einen Wert. Ändern: `planDate = LocalDate.now().with(DayOfWeek.MONDAY).toString()` und `preferences = mockk<AppPreferences>(relaxed = true) { every { weekplanDays } returns flowOf(7) }`.

- [ ] **Step 5: Grün sehen**

Run: `./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, alle Tests grün (darunter 3 neue in `WeekplanViewModelWeekTest`)

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt app/src/test/kotlin/com/helga/android
git commit -m "Wochenplan A18/A19: Woche zeigt nur eigene Tage, Tag abhängen, Rezept verschieben"
```

---

### Task 5: Wochenansicht — Verschiebe-Knopf, „Tag abhängen", Hinweisleiste, Doku

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `.claude/features/wochenplan/plan.md`, `.claude/features/README.md`, `.claude/features/ROADMAP.md`

**Interfaces:**
- Consumes: `detachableDay`, `detachDay`, `moveToNextWeek`, `WeekplanEvent.Moved` (Task 4)
- Produces: — (Endpunkt)

- [ ] **Step 1: Strings** — `weekplan_move_next_week` = „In nächste Woche verschieben"; `weekplan_detach_day` = „Tag abhängen"; `weekplan_moved` = „Auf %1$s verschoben".

- [ ] **Step 2: Verschiebe-Knopf** — `RecipePlanActions(locked, onToggleLock, onSwap, onMoveToNextWeek: () -> Unit)`: nach dem Tausch-Knopf ein `IconButton` mit `Icons.AutoMirrored.Filled.ArrowForward`, `contentDescription = stringResource(R.string.weekplan_move_next_week)`, Farbe wie der Tausch-Knopf; **immer sichtbar**, auch bei festem Rezept (das Schloss schützt nur vor dem Planer). `RecipeItemRow` und `DayPreviewRecipeRow` bekommen `onMoveToNextWeek: () -> Unit` und reichen ihn durch; `DayCard` bekommt `onMoveRecipe: (WeekplanRecipeEntity) -> Unit`, Aufrufer: `onMoveRecipe = { entry -> viewModel.moveToNextWeek(entry, day.planDate) }`.

- [ ] **Step 3: „Tag abhängen"** — `val detachable by viewModel.detachableDay.collectAsStateWithLifecycle()`; das Listen-Item `"add_day"` erscheint, wenn `canExtendWeek || detachable != null`, als `Row(horizontalArrangement = Arrangement.spacedBy(8.dp))` mit bis zu zwei `OutlinedButton(modifier = Modifier.weight(1f))`: „Tag hinzufügen" (wie bisher, nur bei `canExtendWeek`) und „Tag abhängen" (Icon `Icons.Filled.Remove`, `contentDescription = null` weil Text daneben; `onClick = { detachable?.let(viewModel::detachDay) }`, nur bei `detachable != null`).

- [ ] **Step 4: Hinweisleiste** — in `weekplanEventMessage` der Zweig `is WeekplanEvent.Moved -> context.getString(R.string.weekplan_moved, LocalDate.parse(event.targetDate).format(DateTimeFormatter.ofPattern("EEEE, dd.MM.", Locale.getDefault())))`. „Rückgängig" kommt über das bestehende `event.undo` von selbst.

- [ ] **Step 5: Bauen, Tests, Lint**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug`
Expected: `BUILD SUCCESSFUL`; `grep -c weekplan app/build/reports/lint-results-debug.txt` → `0`

- [ ] **Step 6: Auf dem Gerät prüfen** (Emulator oder Handy, Server-URL eingerichtet, Zeitraum 7 Tage)
  1. In die nächste Woche blättern und zurück: Die aktuelle Woche zeigt genau Montag bis Sonntag; „Woche auf Einkaufsliste" und die Fleisch/Fisch/Veggie-Zeile zählen nur diese Tage.
  2. „Tag hinzufügen": Der Montag der Folgewoche erscheint am Ende, mit seinen Rezepten; in der Folgewoche steht er weiter als Montag. „Tag abhängen" nimmt ihn aus der aktuellen Woche, in der Folgewoche bleibt alles.
  3. „Woche neu planen" mit angehängtem Tag: Der angehängte Tag wird mitgeplant.
  4. Verschiebe-Knopf an einem Rezept vom Dienstag: Es verschwindet hier, die Hinweisleiste meldet „Auf Dienstag, …. verschoben" über der Navigationsleiste; in der nächsten Woche steht es am Dienstag mit Schloss, hinter einem vorhandenen Rezept. „Rückgängig" holt es zurück.
  5. Ziel-Dienstag vorher auf „Kein Kochen" setzen, dann verschieben: Markierung ist weg, Rezept da; „Rückgängig" setzt „Kein Kochen" wieder.
  6. Auf einem schmalen Handy (360 dp) brechen die Knöpfe sauber um; TalkBack liest „In nächste Woche verschieben".

- [ ] **Step 7: Doku** — `plan.md`: A18 und A19 auf `- [x]` mit „**umgesetzt:**"-Zusammenfassung (Dateien je Task), Status-Kopf auf „**Aufgaben:** 0 offen (17 erledigt; A7→A6 und A13→A12 zusammengelegt)" und Tagesdatum, Bug-Eintrag „Folgewoche erscheint in der aktuellen Woche" als behoben markieren; `README.md` Zeile „Wochenplan" auf „0 offen (17 erledigt)", „DB v37" → „DB v38"; `ROADMAP.md` A18 und A19 von ⬜ auf ✅.

- [ ] **Step 8: Commit**

```bash
git add app/src/main app/src/test .claude/features
git commit -m "Wochenplan A18/A19: Verschiebe-Knopf, Tag abhängen, Hinweisleiste und Doku"
```
