# Wochenplan vereinfachen (A17) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ein Tipp auf „Wochenplan erstellen" öffnet erst eine Auswahl („Freie Tage füllen" /
„Woche neu planen"); der Plan landet direkt in der Woche mit „Rückgängig"; jedes Rezept lässt
sich festsetzen oder gegen eine passende Alternative tauschen; die Mischung hält Kalorien-,
Fleisch-, Fisch- und Veggie-Regeln wirklich ein.

**Architecture:** Auswahl- und Filterlogik wandern aus dem ViewModel in reine Funktionen mit
injizierbarem `Random` (`ui/weekplan/WeekplanPlanner.kt`) und ersetzen die drei duplizierten
Algorithmen `generateWeekplan`, `regenerateProposalDay` und `regenerateDay`. Das Repository
schreibt jede Planänderung in einem Rutsch und liefert ein `WeekplanUndo` für die Hinweisleiste.
Das Schloss sitzt künftig am Eintrag (`WeekplanRecipeEntity.isLocked`, Room 36→37, Sync App +
Server); Tages-Schloss, Tages-Würfel, `ProposalSheet` und Regler-Karte entfallen.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3), Room (exportSchema),
Hilt, Moshi; Tests JUnit4 + MockK + kotlinx-coroutines-test. Server: FastAPI, Pydantic,
aiosqlite, pytest.

**Spec:** [plan.md](plan.md) — Abschnitte „Gefunden bei der Vereinfachungs-Analyse
(2026-12-05)", „Vereinfachungs-Interview (2026-12-05)" (Fragen 9–20 und „Ohne Rückfrage
entschieden"), „Ziele", „Entscheidungen" vom 2026-12-05, Backlog **A17**. Der Plan wurde am
2026-12-05 in einem Wegwerf-Prototyp vollständig umgesetzt und geprüft (159 App-Tests, 2
Server-Tests, Lint ohne Wochenplan-Befund, Migration gegen das echte Schema 36); jeder
Test-Code unten stammt aus diesem Prototyp und lief dort grün.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Compose-Code.
- Jede lokale Änderung setzt `updatedAt = System.currentTimeMillis()` und `dirty = 1`; gelöscht wird nur weich (`deleted = 1`) — `.claude/guidelines/sync-patterns.md`.
- Jede ViewModel-Methode, die schreibt, ruft danach `syncScheduler.triggerOneShot()`.
- Kein `!!`; Events als `sealed interface`; `MutableStateFlow`/`MutableSharedFlow` privat, nach außen nur `StateFlow`/`SharedFlow` — `.claude/guidelines/kotlin-quality.md`.
- Jedes Icon mit `contentDescription` (rein dekorativ: `null` plus Kommentar), Touch-Ziele ≥ 48 dp, Formular-Sheets mit `skipPartiallyExpanded = true` (Regel 9), destruktive Aktionen mit „Rückgängig" (Regel 6) — `.claude/guidelines/ux-accessibility.md`.
- Room-Version 37; `app/schemas/com.helga.android.data.local.AppDatabase/37.json` wird mit eingecheckt.
- `WeekplanDayEntity.isLocked` bleibt als LEGACY-Spalte für den Sync und wird außer in `MIGRATION_36_37` nirgends mehr gelesen oder geschrieben.
- Planungszeitraum wie bisher: `days.value.take(preferences.weekplanDays.first())` ab Montag der angezeigten Woche. Die Folgewochen-Anzeige ist A18 und bleibt unangetastet.
- Mindestens 1× Fisch pro Woche, sofern der Kandidaten-Pool Fischrezepte enthält; der Fisch-Regler bleibt Obergrenze (wirksam `min(minFish = 1, maxFish)`).
- Der Server wird vor dem App-Update ausgerollt (`cd server && make deploy`): Ein alter Server kennt `is_locked` nicht und gibt Schlösser als 0 an andere Geräte weiter.
- Nach jedem Task committen; kein Pull Request ohne ausdrücklichen Auftrag.

## Review Focus

- **Gleich bewertete Rezepte (Normalfall ohne Feedback und Favoriten):** Room liefert den Pool nach Namen sortiert; ohne Mischen vor dem stabilen Sortieren gewinnen immer die alphabetisch ersten 40 % — Test `equally rated recipes are not picked in alphabetical order` (Task 4).
- **Kleiner oder einseitiger Rezeptbestand** (ein einziges Rezept, keine Fisch- oder Veggie-Rezepte): Jeder Tag wird trotzdem belegt, notfalls mit Wiederholung, und Fehlendes wird nicht erzwungen — Tests `small pools repeat recipes and an empty pool plans nothing` und `fish is not forced when the pool has none or the fish limit is zero` (Task 4).
- **Mehrfaches Tippen auf den Tausch-Knopf:** Jedes Tippen bringt ein neues Rezept, nie das vorige zurück; nach dem letzten beginnt die Runde von vorn — Tests `swap history …` (Task 4).
- **„Rückgängig", nachdem der Sync den Plan schon hochgeladen hat** (`createPlan` stößt den Sync sofort an): Die Rücknahme braucht einen frischen Zeitstempel, sonst gewinnt per LWW wieder der Serverstand — Test `undo removes added entries and restores the old ones with a fresh timestamp` (Task 5).
- **Altbestand beim Update:** gesperrte Tage mit mehreren Rezepten, gelöschte Einträge, gelöschte Tage — nur aktive Einträge gesperrter, nicht gelöschter Tage bekommen das Schloss, und die Tagessperren werden mit neuem Zeitstempel zurückgesetzt — Migrationsprüfung (Task 1, Step 6).

---

### Task 1: Schloss pro Rezept — Datenmodell, Migration 36→37, Sync App + Server

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/local/entity/WeekplanRecipeEntity.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/local/entity/WeekplanDayEntity.kt` (nur Kommentar an `isLocked`)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/AppDatabase.kt` (`version`, `MIGRATION_36_37`, `addMigrations`)
- Create: `app/schemas/com.helga.android.data.local.AppDatabase/37.json` (erzeugt der Build)
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (`WeekplanRecipeDto`)
- Modify: `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt` (`WeekplanRecipeDto.toEntity()`, `WeekplanRecipeEntity.toDto()`)
- Modify: `server/app/db.py` (`SCHEMA` → `weekplan_recipes`, `ADDED_COLUMNS["weekplan_recipes"]`), `server/app/models.py` (`WeekplanRecipeRecord`), `server/app/sync.py` (`TABLE_COLUMNS["weekplan_recipes"]`)
- Test: `app/src/test/kotlin/com/helga/android/SyncEngineTest.kt`; Create `server/tests/test_sync_weekplan_lock.py`

**Interfaces:**
- Consumes: —
- Produces: `WeekplanRecipeEntity.isLocked: Int = 0` (1 = festgesetzt; Feld direkt nach `mealSlot`) · `WeekplanRecipeDto.isLocked: Int = 0` mit `@Json(name = "is_locked")` · Server: Spalte `weekplan_recipes.is_locked INTEGER NOT NULL DEFAULT 0`, `WeekplanRecipeRecord.is_locked: int = 0`, in `TABLE_COLUMNS` direkt nach `"meal_slot"`.

- [ ] **Step 1: Failing App-Test** — in `SyncEngineTest` ans Ende; Imports `WeekplanRecipeEntity`, `SyncPushRequest`, `WeekplanRecipeDto`, `io.mockk.slot`, `org.junit.Assert.assertEquals` ergänzen:

```kotlin
@Test
fun `recipe lock travels both ways through sync`() = runTest {
    coEvery { api.pull(any()) } returns SyncPullResponse(
        serverTs = 500L,
        weekplanRecipes = listOf(
            WeekplanRecipeDto(id = "w1", weekplanDayId = "d1", recipeId = "r1", isLocked = 1, updatedAt = 200L),
        ),
    )
    coEvery { weekplanDao.dirtyWeekplanRecipes() } returns listOf(
        WeekplanRecipeEntity(id = "w2", weekplanDayId = "d1", recipeId = "r2", isLocked = 1, updatedAt = 300L, dirty = 1),
    )
    val pushed = slot<SyncPushRequest>()
    coEvery { api.push(capture(pushed)) } returns SyncPullResponse(serverTs = 500L)

    engine.runFullSync()

    coVerify { weekplanDao.upsertWeekplanRecipes(match { it.single().isLocked == 1 }) }
    assertEquals(1, pushed.captured.weekplanRecipes.single().isLocked)
}
```

- [ ] **Step 2: Failing Server-Test** — `server/tests/test_sync_weekplan_lock.py`:

```python
"""Schloss pro Rezept im Sync (wochenplan A17).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_sync_weekplan_lock.py
"""
import asyncio
import os
import sqlite3
import sys

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app import db  # noqa: E402
from app.models import SyncPushRequest, WeekplanRecipeRecord  # noqa: E402
from app.sync import PAYLOAD_FIELD, pull_since, push_records  # noqa: E402

FIELD = PAYLOAD_FIELD["weekplan_recipes"]


def _old_database(path: str) -> None:
    """weekplan_recipes im Stand vor A17 (ohne is_locked) mit einem Eintrag."""
    con = sqlite3.connect(path)
    con.execute(
        "CREATE TABLE weekplan_recipes (id TEXT PRIMARY KEY, weekplan_day_id TEXT NOT NULL, "
        "recipe_id TEXT NOT NULL, position INTEGER DEFAULT 0, meal_slot TEXT NOT NULL DEFAULT '', "
        "updated_at INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0)"
    )
    con.execute("INSERT INTO weekplan_recipes (id, weekplan_day_id, recipe_id, updated_at) VALUES ('old', 'd0', 'r0', 1)")
    con.commit()
    con.close()


def test_lock_survives_push_and_pull_and_old_rows_default_to_unlocked(tmp_path, monkeypatch):
    path = str(tmp_path / "recipes.db")
    _old_database(path)
    monkeypatch.setattr(db, "DB_PATH", path)

    async def scenario():
        await db.init_db()
        record = WeekplanRecipeRecord(id="w1", weekplan_day_id="d1", recipe_id="r1", is_locked=1, updated_at=100)
        await push_records(SyncPushRequest(**{FIELD: [record]}))
        return await pull_since(0)

    pulled = {r.id: r for r in getattr(asyncio.run(scenario()), FIELD)}
    assert pulled["w1"].is_locked == 1
    assert pulled["old"].is_locked == 0


def test_payload_without_lock_field_stays_valid():
    assert WeekplanRecipeRecord(id="w2", weekplan_day_id="d1", recipe_id="r2", updated_at=100).is_locked == 0
```

- [ ] **Step 3: Beide Tests scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.SyncEngineTest"`
Expected: Kompilierfehler `No parameter with name 'isLocked' found.`

Run (einmalig vorher `pip install -r server/requirements.txt pytest`): `cd server && python -m pytest tests/test_sync_weekplan_lock.py -q`
Expected: FAIL mit `AttributeError: 'WeekplanRecipeRecord' object has no attribute 'is_locked'`

- [ ] **Step 4: Feld durch alle Schichten reichen** — Entity-Feld mit KDoc
  „Festgesetzt: „Woche neu planen" und Tauschen lassen den Eintrag stehen (wochenplan A17).";
  DTO-Feld; beide Mapper `isLocked = isLocked`; Server: Spalte im `CREATE TABLE`, Eintrag
  `("is_locked", "INTEGER NOT NULL DEFAULT 0")` in `ADDED_COLUMNS` (ergänzt bestehende
  Server-DBs), Pydantic-Feld, `TABLE_COLUMNS`. Kommentar an `WeekplanDayEntity.isLocked`:
  „LEGACY: Tages-Schloss (wochenplan A10) durch `WeekplanRecipeEntity.isLocked` ersetzt
  (wochenplan A17, MIGRATION_36_37). Spalte bleibt für Sync-Kompatibilität erhalten."

- [ ] **Step 5: Migration** — `version = 37`, `MIGRATION_36_37` hinten an `addMigrations(...)` anhängen:

```kotlin
private val MIGRATION_36_37 = object : Migration(36, 37) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()
        db.execSQL("ALTER TABLE weekplan_recipes ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0")
        // Tagessperren (A10) auf die aktiven Rezepte des Tages übertragen (Interview Frage 17)
        db.execSQL(
            """
            UPDATE weekplan_recipes SET isLocked = 1, updatedAt = $now, dirty = 1
            WHERE deleted = 0 AND weekplanDayId IN (
                SELECT id FROM weekplan_days WHERE isLocked = 1 AND deleted = 0
            )
            """.trimIndent()
        )
        db.execSQL("UPDATE weekplan_days SET isLocked = 0, updatedAt = $now, dirty = 1 WHERE isLocked = 1")
    }
}
```

- [ ] **Step 6: Schema erzeugen und die SQL gegen das echte Schema 36 prüfen** (das Projekt hat
  keine Instrumented-Tests, daher dieser Ersatz)

Run: `./gradlew :app:compileDebugKotlin` — danach existiert `app/schemas/com.helga.android.data.local.AppDatabase/37.json`.

Run:
```bash
python3 - <<'EOF'
import json, sqlite3
base = 'app/schemas/com.helga.android.data.local.AppDatabase/'
con = sqlite3.connect(':memory:')
for e in json.load(open(base + '36.json'))['database']['entities']:
    con.execute(e['createSql'].replace('${TABLE_NAME}', e['tableName']))
con.executemany("INSERT INTO weekplan_days VALUES (?, '', '', 0, 0, 0, ?, 5, ?, 0)", [('d1', 1, 0), ('d2', 0, 0), ('d3', 1, 1)])
con.executemany("INSERT INTO weekplan_recipes VALUES (?, ?, 'r', 0, '', 5, ?, 0)", [('a', 'd1', 0), ('b', 'd1', 0), ('c', 'd1', 1), ('d', 'd2', 0), ('e', 'd3', 0)])
con.execute("ALTER TABLE weekplan_recipes ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0")
con.execute("UPDATE weekplan_recipes SET isLocked = 1, updatedAt = 9, dirty = 1 WHERE deleted = 0 AND weekplanDayId IN (SELECT id FROM weekplan_days WHERE isLocked = 1 AND deleted = 0)")
con.execute("UPDATE weekplan_days SET isLocked = 0, updatedAt = 9, dirty = 1 WHERE isLocked = 1")
print('recipes', con.execute("SELECT id, isLocked, dirty FROM weekplan_recipes ORDER BY id").fetchall())
print('days', con.execute("SELECT id, isLocked, dirty FROM weekplan_days ORDER BY id").fetchall())
want = [e for e in json.load(open(base + '37.json'))['database']['entities'] if e['tableName'] == 'weekplan_recipes'][0]['fields']
got = [r[1] for r in con.execute("PRAGMA table_info(weekplan_recipes)")]
print('columns match 37.json:', sorted(got) == sorted(f['columnName'] for f in want))
EOF
```
Expected (die drei SQL-Befehle sind die aus Step 5):
```
recipes [('a', 1, 1), ('b', 1, 1), ('c', 0, 0), ('d', 0, 0), ('e', 0, 0)]
days [('d1', 0, 1), ('d2', 0, 0), ('d3', 0, 1)]
columns match 37.json: True
```

- [ ] **Step 7: Tests grün**

Run: `./gradlew :app:testDebugUnitTest` → `BUILD SUCCESSFUL`
Run: `cd server && python -m pytest tests/test_sync_weekplan_lock.py -q` → `2 passed`

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/data app/schemas/com.helga.android.data.local.AppDatabase/37.json \
  app/src/test/kotlin/com/helga/android/SyncEngineTest.kt server/app server/tests/test_sync_weekplan_lock.py
git commit -m "Wochenplan A17: Schloss pro Rezept (Room 37, Sync App + Server)"
```

---

### Task 2: Kandidatenfilter korrigieren und in `WeekplanPlanner.kt` bündeln

Behebt „Kalorien-Grenze vergleicht 4 Portionen mit einer Portion" und „Saison-Filter kennt
Frühling/Herbst" aus der Spec.

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt` — `WeekBalance`, `computeWeekBalance`, `filterCandidateRecipes` (Zeilen 55–137, Stand vor A17) nach `WeekplanPlanner.kt` verschieben
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt` — `parseAllergenJson` (Zeile 1181) nach `WeekplanPlanner.kt` verschieben
- Test: `app/src/test/kotlin/com/helga/android/WeekplanFiltersTest.kt`

**Interfaces:**
- Consumes: —
- Produces (Paket `com.helga.android.ui.weekplan`; alte Aufrufer im selben Paket kompilieren unverändert weiter):
  - `enum class ProteinCategory { MEAT, FISH, VEG, OTHER }`
  - `fun proteinCategory(proteinType: String): ProteinCategory` — `trim().lowercase()`; MEAT: fleisch, meat, geflügel, poultry, rind, schwein · FISH: fisch, fish, meeresfrüchte, seafood · VEG: vegetarisch, vegetarian, vegan · sonst OTHER (dieselben Listen wie bisher)
  - `val RecipeEntity.category: ProteinCategory`
  - `data class WeekBalance` und `fun computeWeekBalance(recipesByDay, recipesById): WeekBalance` — Signaturen unverändert, zählt über `category`
  - `fun parseAllergenJson(json: String): List<String>` (unverändert) · `fun allergenJson(allergens: List<String>): String` (Moshi-Adapter für `List::class.java`)
  - `internal fun currentSeason(today: LocalDate): String?` — Juni–August `"sommer"`, Dezember–Februar `"winter"`, sonst `null` (kein Saisonfilter)
  - `fun filterCandidateRecipes(candidates: List<RecipeEntity>, constraints: WeekplanConstraintsEntity, ingredientsByRecipe: Map<String, List<String>>, warnings: MutableList<String>? = null, today: LocalDate = LocalDate.now()): List<RecipeEntity>` — Signatur unverändert

- [ ] **Step 1: Failing Tests** — den Kcal-Test ersetzen, die Saison-Tests und die
  Einordnungs-Tests ergänzen (Imports `ProteinCategory`, `allergenJson`, `parseAllergenJson`,
  `proteinCategory`):

```kotlin
@Test
fun `kcal budget applies per portion of the four-portion baseline and keeps unrated recipes`() {
    val candidates = listOf(
        recipe("cheap", nutritionKcal = 1600.0),
        recipe("borderline", nutritionKcal = 2800.0),
        recipe("expensive", nutritionKcal = 3600.0),
        recipe("unrated", nutritionKcal = 0.0),
    )
    val constraints = WeekplanConstraintsEntity(maxKcalPerPortion = 700)
    val result = filterCandidateRecipes(candidates, constraints, emptyMap())
    assertEquals(setOf("cheap", "borderline", "unrated"), result.map { it.id }.toSet())
}

@Test
fun `winter keeps winter, year-round and unrated recipes`() {
    val january = LocalDate.of(2027, 1, 10)
    val candidates = listOf(
        recipe("summerDish", seasonFit = "sommer"),
        recipe("winterDish", seasonFit = "Winter"),
        recipe("anytime", seasonFit = "ganzjährig"),
        recipe("unrated", seasonFit = ""),
    )
    val result = filterCandidateRecipes(candidates, WeekplanConstraintsEntity(), emptyMap(), today = january)
    assertEquals(setOf("winterDish", "anytime", "unrated"), result.map { it.id }.toSet())
}

@Test
fun `transitional months apply no season filter`() {
    val april = LocalDate.of(2027, 4, 10)
    val candidates = listOf(
        recipe("summerDish", seasonFit = "sommer"),
        recipe("winterDish", seasonFit = "winter"),
        recipe("anytime", seasonFit = "ganzjährig"),
    )
    val result = filterCandidateRecipes(candidates, WeekplanConstraintsEntity(), emptyMap(), today = april)
    assertEquals(setOf("summerDish", "winterDish", "anytime"), result.map { it.id }.toSet())
}

@Test
fun `protein category trims and ignores case`() {
    assertEquals(ProteinCategory.FISH, proteinCategory("  Fisch "))
    assertEquals(ProteinCategory.MEAT, proteinCategory("POULTRY"))
    assertEquals(ProteinCategory.VEG, proteinCategory("vegan"))
    assertEquals(ProteinCategory.OTHER, proteinCategory("Tofu"))
    assertEquals(ProteinCategory.OTHER, proteinCategory(""))
}

@Test
fun `allergen json round-trips through the parser`() {
    val json = allergenJson(listOf("Nuss", "Milch"))
    assertEquals(listOf("Nuss", "Milch"), parseAllergenJson(json))
    assertEquals("[]", allergenJson(emptyList()))
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanFiltersTest"`
Expected: Kompilierfehler `Unresolved reference 'proteinCategory'.` (bzw. `'allergenJson'`)

- [ ] **Step 3: Verschieben und korrigieren** — Kcal-Stufe:
  `recipe.nutritionKcal <= 0.0 || recipe.nutritionKcal / NUTRITION_BASELINE_PORTIONS <= constraints.maxKcalPerPortion`
  (`com.helga.android.data.model.NUTRITION_BASELINE_PORTIONS` = 4). Saison-Stufe:
  `val season = currentSeason(today) ?: return kcalFilteredSafe`, behalten wird leeres
  `seasonFit`, `"ganzjährig"` oder `season` (Vergleich klein geschrieben); Rückfall auf die
  vorige Stufe wie bisher. KDoc an `currentSeason`: Die Klassifikation (`server/app/ai.py`) kennt
  nur `sommer`/`winter`/`ganzjährig`.

- [ ] **Step 4: Tests grün**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanFiltersTest"`
Expected: PASS, 16 Tests

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/ui/weekplan app/src/test/kotlin/com/helga/android/WeekplanFiltersTest.kt
git commit -m "Wochenplan A17: Kaloriengrenze pro Portion, Saisonfilter, Planer-Datei"
```

---

### Task 3: Planziele — was ein Plan-Lauf anfasst, und die Vorwoche

Behebt „Gesperrter Tag mit mehreren Rezepten verliert alle bis auf das erste" und „Letzte Woche
übernehmen ignoriert Sperren" (Spec); setzt Fragen 9 und 18 um.

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/model/WeekplanPlanChange.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt`

**Interfaces:**
- Consumes: `WeekplanRecipeEntity.isLocked` (Task 1)
- Produces:
  - in `data/model/WeekplanPlanChange.kt`: `data class NewWeekplanEntry(val dayId: String, val recipeId: String, val mealSlot: String = "")` · `data class PlanChange(val removals: List<WeekplanRecipeEntity> = emptyList(), val additions: List<NewWeekplanEntry> = emptyList())` · `data class WeekplanUndo(val restore: List<WeekplanRecipeEntity> = emptyList(), val removeIds: List<String> = emptyList())` — `restore` = Einträge im Zustand vor der Änderung, `removeIds` = dabei neu angelegte Einträge
  - `enum class PlanMode { FILL_EMPTY, REPLAN }`
  - `data class PlanTargets(val removals: List<WeekplanRecipeEntity>, val daysToFill: List<WeekplanDayEntity>, val kept: List<WeekplanRecipeEntity>)` · `fun planTargets(days: List<WeekplanDayEntity>, recipesByDay: Map<String, List<WeekplanRecipeEntity>>, mode: PlanMode): PlanTargets`
  - `data class PlanPreview(val freeDays: Int = 0, val replanDays: Int = 0, val lockedRecipes: Int = 0)` · `fun planPreview(days: List<WeekplanDayEntity>, recipesByDay: Map<String, List<WeekplanRecipeEntity>>): PlanPreview`
  - `fun previousWeekChange(window: List<WeekplanDayEntity>, recipesByDay: Map<String, List<WeekplanRecipeEntity>>, previousDays: List<WeekplanDayEntity>, previousRecipesByDay: Map<String, List<WeekplanRecipeEntity>>): PlanChange`

- [ ] **Step 1: Failing Test** — `app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt`
  (Paket `com.helga.android`; Imports: die Entities, `NewWeekplanEntry`, die Planer-Symbole oben,
  `org.junit.Assert.*`):

```kotlin
/** Reine Planungslogik des Wochenplans (wochenplan A17). */
class WeekplanPlannerTest {

    private fun day(id: String, date: String = "", skipped: Int = 0, quick: Int = 0) =
        WeekplanDayEntity(id = id, planDate = date, isSkipped = skipped, isQuickDay = quick)

    private fun entry(id: String, dayId: String, recipeId: String = "r-$id", locked: Int = 0, mealSlot: String = "") =
        WeekplanRecipeEntity(id = id, weekplanDayId = dayId, recipeId = recipeId, isLocked = locked, mealSlot = mealSlot)

    // ── planTargets / planPreview ────────────────────────────────────────────────

    @Test
    fun `fill mode keeps everything and fills only empty days`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("e1", "mon")),
            "thu" to listOf(entry("e2", "thu", locked = 1)),
        )
        val targets = planTargets(days, byDay, PlanMode.FILL_EMPTY)
        assertEquals(listOf("tue"), targets.daysToFill.map { it.id })
        assertEquals(listOf("e1", "e2"), targets.kept.map { it.id })
        assertTrue(targets.removals.isEmpty())
    }

    @Test
    fun `replan mode keeps only locked entries and refills days without one`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("loose1", "mon")),
            "wed" to listOf(entry("skippedEntry", "wed")),
            "thu" to listOf(entry("fixed", "thu", locked = 1), entry("loose2", "thu")),
        )
        val targets = planTargets(days, byDay, PlanMode.REPLAN)
        assertEquals(listOf("loose1", "loose2"), targets.removals.map { it.id })
        assertEquals(listOf("mon", "tue"), targets.daysToFill.map { it.id })
        assertEquals(listOf("fixed"), targets.kept.map { it.id })
    }

    @Test
    fun `preview counts free days, replanned days and locked recipes`() {
        val days = listOf(day("mon"), day("tue"), day("wed", skipped = 1), day("thu"))
        val byDay = mapOf(
            "mon" to listOf(entry("loose", "mon")),
            "thu" to listOf(entry("fixed", "thu", locked = 1)),
        )
        assertEquals(PlanPreview(freeDays = 1, replanDays = 2, lockedRecipes = 1), planPreview(days, byDay))
    }

    // ── previousWeekChange ───────────────────────────────────────────────────────

    @Test
    fun `previous week replaces loose days but keeps locked, skipped and source-less days`() {
        val window = listOf(
            day("mon", "2026-12-07"),
            day("tue", "2026-12-08"),
            day("wed", "2026-12-09", skipped = 1),
            day("thu", "2026-12-10"),
        )
        val byDay = mapOf(
            "mon" to listOf(entry("old", "mon")),
            "tue" to listOf(entry("fixed", "tue", locked = 1)),
            "thu" to listOf(entry("stay", "thu")),
        )
        val previousDays = listOf(day("pMon", "2026-11-30"), day("pTue", "2026-12-01"), day("pWed", "2026-12-02"))
        val previousByDay = mapOf(
            "pMon" to listOf(entry("p1", "pMon", "soup", mealSlot = "lunch"), entry("p2", "pMon", "cake")),
            "pTue" to listOf(entry("p3", "pTue", "fish")),
            "pWed" to listOf(entry("p4", "pWed", "pasta")),
        )
        val change = previousWeekChange(window, byDay, previousDays, previousByDay)
        assertEquals(listOf("old"), change.removals.map { it.id })
        assertEquals(
            listOf(NewWeekplanEntry("mon", "soup", "lunch"), NewWeekplanEntry("mon", "cake", "")),
            change.additions,
        )
    }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanPlannerTest"`
Expected: Kompilierfehler `Unresolved reference 'planTargets'.`

- [ ] **Step 3: Datenmodell, Planziele, Vorschau und Vorwoche** — die Tests legen das
  Verhalten fest. `planTargets`: „Kein Kochen"-Tage (`isSkipped == 1`) werden nie
  angefasst; FILL_EMPTY behält alles und füllt leere Tage; REPLAN behält Einträge mit
  `isLocked == 1`, entfernt die übrigen und füllt Tage ohne festes Rezept (Frage 18).
  `planPreview` = `daysToFill.size` aus FILL_EMPTY, `daysToFill.size` und `kept.size` aus
  REPLAN. `previousWeekChange`: Quelle ist der Tag mit `planDate` minus 7 Tage; übernommen werden
  alle Einträge mit `mealSlot`, ohne Schloss; Tage mit festem Rezept, „Kein Kochen"-Tage, Tage
  ohne Quelle und unlesbare Daten (`runCatching { LocalDate.parse(...) }`) bleiben unverändert.

- [ ] **Step 4: Tests grün**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanPlannerTest"`
Expected: PASS, 4 Tests

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/data/model/WeekplanPlanChange.kt \
  app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt \
  app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt
git commit -m "Wochenplan A17: Planziele (füllen/neu planen) und Vorwoche als reine Funktionen"
```

---

### Task 4: Rezeptauswahl — Regeln, Woche füllen, Alternative

Behebt „Fisch-Limit wird ignoriert" (Spec) und den Alphabet-Vorzug bei Gleichstand; setzt
Fragen 11, 12 und 15 um.

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt`
- Test: Modify `app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt`

**Interfaces:**
- Consumes: `ProteinCategory`, `RecipeEntity.category` (Task 2) · `NewWeekplanEntry` (Task 3)
- Produces:
  - `data class PlanRules(val maxMeat: Int, val maxFish: Int, val minVeg: Int, val minFish: Int = 1)` · `fun WeekplanConstraintsEntity.toPlanRules(): PlanRules` (aus `maxMeatPerWeek`, `maxFishPerWeek`, `minVegetarianPerWeek`)
  - `data class PlanScoring(val feedbackScores: Map<String, Int> = emptyMap(), val organicIds: Set<String> = emptySet())` — Score = Feedback-Summe + 2 (Favorit) + 1 (Bio), wie bisher
  - `internal fun allowedCategories(counts: Map<ProteinCategory, Int>, rules: PlanRules, remainingSlots: Int?, available: Set<ProteinCategory>): Set<ProteinCategory>`
  - `fun planWeek(daysToFill: List<WeekplanDayEntity>, pool: List<RecipeEntity>, kept: List<RecipeEntity>, rules: PlanRules, scoring: PlanScoring, random: Random = Random.Default): List<NewWeekplanEntry>`
  - `fun pickAlternative(day: WeekplanDayEntity, current: RecipeEntity?, pool: List<RecipeEntity>, weekOthers: List<RecipeEntity>, excludeIds: Set<String>, rules: PlanRules, scoring: PlanScoring, random: Random = Random.Default): RecipeEntity?`
  - `class SwapHistory` mit `fun excluded(entryId: String, currentRecipeId: String): Set<String>` (vermerkt das aktuelle Rezept als gezeigt, liefert alle gezeigten) und `fun restart(entryId: String, currentRecipeId: String)`

- [ ] **Step 1: Failing Tests** — in `WeekplanPlannerTest` Helfer und Tests ergänzen
  (zusätzliche Imports: `RecipeEntity`, `PlanRules`, `PlanScoring`, `ProteinCategory`,
  `SwapHistory`, `allowedCategories`, `category`, `pickAlternative`, `planWeek`,
  `kotlin.random.Random`):

```kotlin
    private fun recipe(id: String, protein: String = "", effort: String = "", favorite: Int = 0) =
        RecipeEntity(id = id, proteinType = protein, effort = effort, isFavorite = favorite)

    private fun pool(prefix: String, protein: String, count: Int) = (1..count).map { recipe("$prefix$it", protein) }

    private val week = (1..7).map { day("d$it") }
    private val openRules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 0)

    // ── allowedCategories ────────────────────────────────────────────────────────

    @Test
    fun `both upper limits reached leaves only veggie and other`() {
        val counts = mapOf(ProteinCategory.MEAT to 2, ProteinCategory.FISH to 1)
        val allowed = allowedCategories(counts, PlanRules(maxMeat = 2, maxFish = 1, minVeg = 0), 3, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.VEG, ProteinCategory.OTHER), allowed)
    }

    @Test
    fun `missing minimums are forced once the remaining slots are just enough`() {
        val rules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 2)
        val all = ProteinCategory.entries.toSet()
        assertEquals(4, allowedCategories(emptyMap(), rules, 4, all).size)
        assertEquals(setOf(ProteinCategory.VEG, ProteinCategory.FISH), allowedCategories(emptyMap(), rules, 3, all))
    }

    @Test
    fun `fish is not forced when the pool has none or the fish limit is zero`() {
        val rules = PlanRules(maxMeat = 7, maxFish = 7, minVeg = 2)
        val noFish = setOf(ProteinCategory.MEAT, ProteinCategory.VEG)
        assertEquals(setOf(ProteinCategory.VEG), allowedCategories(emptyMap(), rules, 2, noFish))
        val noFishAllowed = allowedCategories(emptyMap(), PlanRules(maxMeat = 7, maxFish = 0, minVeg = 0), 1, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.MEAT, ProteinCategory.VEG, ProteinCategory.OTHER), noFishAllowed)
    }

    @Test
    fun `swap mode never forces minimums`() {
        val rules = PlanRules(maxMeat = 1, maxFish = 7, minVeg = 5)
        val allowed = allowedCategories(mapOf(ProteinCategory.MEAT to 1), rules, null, ProteinCategory.entries.toSet())
        assertEquals(setOf(ProteinCategory.FISH, ProteinCategory.VEG, ProteinCategory.OTHER), allowed)
    }

    // ── planWeek ─────────────────────────────────────────────────────────────────

    @Test
    fun `a full week respects both limits and contains at least one fish dish`() {
        val pool = pool("m", "Fleisch", 6) + pool("f", "Fisch", 6) + pool("v", "Vegetarisch", 6) + pool("o", "", 6)
        val byId = pool.associateBy { it.id }
        val rules = PlanRules(maxMeat = 2, maxFish = 1, minVeg = 2)
        repeat(50) { seed ->
            val plan = planWeek(week, pool, emptyList(), rules, PlanScoring(), Random(seed))
            val categories = plan.map { byId.getValue(it.recipeId).category }
            assertEquals(7, plan.size)
            assertTrue("seed $seed: $categories", categories.count { it == ProteinCategory.MEAT } <= 2)
            assertEquals("seed $seed: $categories", 1, categories.count { it == ProteinCategory.FISH })
            assertTrue("seed $seed: $categories", categories.count { it == ProteinCategory.VEG } >= 2)
            assertEquals(7, plan.map { it.recipeId }.toSet().size)
        }
    }

    @Test
    fun `minimum veggie dishes win over better-rated meat dishes`() {
        val favorites = (1..6).map { recipe("m$it", "Fleisch", favorite = 1) }
        val pool = favorites + pool("v", "Vegetarisch", 3)
        val byId = pool.associateBy { it.id }
        repeat(20) { seed ->
            val plan = planWeek(week, pool, emptyList(), PlanRules(maxMeat = 7, maxFish = 7, minVeg = 3), PlanScoring(), Random(seed))
            assertEquals(3, plan.count { byId.getValue(it.recipeId).category == ProteinCategory.VEG })
        }
    }

    @Test
    fun `kept recipes count towards the limits and are not picked again`() {
        val kept = listOf(recipe("f1", "Fisch"))
        val pool = kept + pool("f", "Fisch", 4).drop(1) + pool("v", "Vegetarisch", 4)
        val byId = pool.associateBy { it.id }
        repeat(20) { seed ->
            val plan = planWeek(week.take(3), pool, kept, PlanRules(maxMeat = 7, maxFish = 1, minVeg = 0), PlanScoring(), Random(seed))
            assertTrue(plan.none { byId.getValue(it.recipeId).category == ProteinCategory.FISH })
        }
    }

    @Test
    fun `quick days prefer quick recipes over better-rated elaborate ones`() {
        val pool = listOf(recipe("fancy", effort = "aufwendig", favorite = 1), recipe("fast", effort = "Schnell"))
        repeat(10) { seed ->
            val plan = planWeek(listOf(day("d1", quick = 1)), pool, emptyList(), openRules, PlanScoring(), Random(seed))
            assertEquals(listOf(NewWeekplanEntry(dayId = "d1", recipeId = "fast")), plan)
        }
    }

    @Test
    fun `small pools repeat recipes and an empty pool plans nothing`() {
        val single = listOf(recipe("only"))
        assertEquals(List(3) { "only" }, planWeek(week.take(3), single, emptyList(), openRules, PlanScoring()).map { it.recipeId })
        assertTrue(planWeek(week, emptyList(), emptyList(), openRules, PlanScoring()).isEmpty())
    }

    @Test
    fun `feedback and organic scoring rank recipes before the random pick`() {
        val pool = pool("o", "", 5)
        val scoring = PlanScoring(feedbackScores = mapOf("o4" to 3), organicIds = setOf("o5"))
        repeat(10) { seed ->
            val plan = planWeek(week.take(1), pool, emptyList(), openRules, scoring, Random(seed))
            assertTrue(plan.single().recipeId in setOf("o4", "o5"))
        }
    }

    @Test
    fun `equally rated recipes are not picked in alphabetical order`() {
        val pool = (0..9).map { recipe("a$it") }
        val chosen = (0 until 100).map { seed ->
            planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed)).single().recipeId
        }.toSet()
        assertTrue("only $chosen", chosen.size > 4)
    }

    // ── pickAlternative / SwapHistory ────────────────────────────────────────────

    @Test
    fun `alternative prefers the same category as the current recipe`() {
        val current = recipe("m1", "Fleisch")
        val pool = listOf(current, recipe("m2", "Fleisch"), recipe("v1", "Vegetarisch"), recipe("f1", "Fisch"))
        repeat(10) { seed ->
            val alternative = pickAlternative(day("d1"), current, pool, emptyList(), setOf("m1"), openRules, PlanScoring(), Random(seed))
            assertEquals("m2", alternative?.id)
        }
    }

    @Test
    fun `alternative leaves the category when the rest of the week hits its limit`() {
        val current = recipe("m1", "Fleisch")
        val pool = listOf(current, recipe("m2", "Fleisch"), recipe("v1", "Vegetarisch"))
        val alternative = pickAlternative(
            day("d1"), current, pool, weekOthers = listOf(recipe("m9", "Fleisch")), excludeIds = setOf("m1"),
            rules = PlanRules(maxMeat = 1, maxFish = 7, minVeg = 0), scoring = PlanScoring(),
        )
        assertEquals("v1", alternative?.id)
    }

    @Test
    fun `alternative skips excluded recipes and the rest of the week`() {
        val pool = listOf(recipe("a"), recipe("b"), recipe("c"))
        val alternative = pickAlternative(day("d1"), recipe("a"), pool, listOf(recipe("b")), setOf("a"), openRules, PlanScoring())
        assertEquals("c", alternative?.id)
        assertNull(pickAlternative(day("d1"), recipe("a"), pool, listOf(recipe("b")), setOf("a", "c"), openRules, PlanScoring()))
    }

    @Test
    fun `alternative for a deleted recipe still finds something`() {
        val alternative = pickAlternative(day("d1"), null, listOf(recipe("x")), emptyList(), setOf("ghost"), openRules, PlanScoring())
        assertEquals("x", alternative?.id)
    }

    @Test
    fun `swap history remembers every recipe shown for an entry`() {
        val history = SwapHistory()
        assertEquals(setOf("bratkartoffeln"), history.excluded("e1", "bratkartoffeln"))
        assertEquals(setOf("bratkartoffeln", "salat"), history.excluded("e1", "salat"))
        assertEquals(setOf("suppe"), history.excluded("e2", "suppe"))
    }

    @Test
    fun `swap history restart keeps only the current recipe`() {
        val history = SwapHistory()
        history.excluded("e1", "a")
        history.excluded("e1", "b")
        history.restart("e1", "b")
        assertEquals(setOf("b"), history.excluded("e1", "b"))
    }
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanPlannerTest"`
Expected: Kompilierfehler `Unresolved reference 'allowedCategories'.`

- [ ] **Step 3: Kategorien und Auswahl** — diese beiden Bodies legen die „gesunde Mischung" fest:

```kotlin
internal fun allowedCategories(
    counts: Map<ProteinCategory, Int>,
    rules: PlanRules,
    remainingSlots: Int?,
    available: Set<ProteinCategory>,
): Set<ProteinCategory> {
    val meat = counts[ProteinCategory.MEAT] ?: 0
    val fish = counts[ProteinCategory.FISH] ?: 0
    val veg = counts[ProteinCategory.VEG] ?: 0
    val allowed = buildSet {
        add(ProteinCategory.VEG)
        add(ProteinCategory.OTHER)
        if (meat < rules.maxMeat) add(ProteinCategory.MEAT)
        if (fish < rules.maxFish) add(ProteinCategory.FISH)
    }
    if (remainingSlots == null) return allowed  // Tausch-Knopf: Mindestwerte nicht erzwingen
    val needVeg = if (ProteinCategory.VEG in available) (rules.minVeg - veg).coerceAtLeast(0) else 0
    val needFish = if (ProteinCategory.FISH in available) {
        (minOf(rules.minFish, rules.maxFish) - fish).coerceAtLeast(0)
    } else {
        0
    }
    val required = buildSet {
        if (needVeg > 0) add(ProteinCategory.VEG)
        if (needFish > 0) add(ProteinCategory.FISH)
    }
    return if (required.isNotEmpty() && needVeg + needFish >= remainingSlots) required else allowed
}

/** Jede Stufe fällt auf die vorige zurück, wenn sie leer wäre. */
internal fun pickRecipe(
    day: WeekplanDayEntity,
    candidates: List<RecipeEntity>,
    counts: Map<ProteinCategory, Int>,
    rules: PlanRules,
    remainingSlots: Int?,
    usedCuisines: List<String>,
    scoring: PlanScoring,
    random: Random,
    prefer: ProteinCategory? = null,
): RecipeEntity? {
    if (candidates.isEmpty()) return null
    val allowed = allowedCategories(counts, rules, remainingSlots, candidates.map { it.category }.toSet())
    val byCategory = candidates.filter { it.category in allowed }.ifEmpty { candidates }
    val byPreference = byCategory.filter { it.category == prefer }.ifEmpty { byCategory }
    val byEffort = when {
        day.isQuickDay == 1 -> byPreference.filter { it.effort.lowercase() in QUICK_EFFORTS }
        day.isGuestDay == 1 -> byPreference.filter { it.effort.lowercase() in FANCY_EFFORTS }
        else -> byPreference
    }.ifEmpty { byPreference }
    // Mischen vor dem stabilen Sortieren: der Pool kommt nach Namen sortiert aus Room
    val ranked = byEffort.shuffled(random).sortedWith(
        compareByDescending<RecipeEntity> { score(it, scoring) }
            .thenBy { recipe ->
                val cuisine = recipe.cuisine.lowercase()
                if (cuisine.isBlank()) 0 else usedCuisines.count { it == cuisine }
            },
    )
    return ranked.take(maxOf(1, (ranked.size * 0.4).toInt())).random(random)
}
```

  `QUICK_EFFORTS` = einfach, easy, schnell, quick, 15min, 20min, 30min; `FANCY_EFFORTS` =
  aufwendig, elaborate, gourmet, fancy (wie bisher). `private fun score(recipe: RecipeEntity,
  scoring: PlanScoring): Int` = `feedbackScores[recipe.id] ?: 0` + 2 bei `isFavorite == 1` + 1
  bei `recipe.id in organicIds`. Küchen = `cuisine.lowercase()`, leere zählen nicht.
  `planWeek`: `counts`, verwendete Ids und Küchen starten aus `kept`; je Tag (Index `i`) `pickRecipe` mit
  `candidates = pool.filter { it.id !in usedIds }.ifEmpty { pool }` und
  `remainingSlots = daysToFill.size - i`, danach Zähler, Ids und Küche fortschreiben; `null` →
  Tag auslassen. `pickAlternative`: `pickRecipe` mit `pool` ohne `excludeIds` und ohne Ids aus
  `weekOthers`, `counts` und Küchen aus `weekOthers`, `remainingSlots = null`,
  `prefer = current?.category` (Frage 12). `SwapHistory`: Map Eintrag-Id → Menge der schon
  gezeigten Rezept-Ids (Frage 11).

- [ ] **Step 4: Tests grün**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanPlannerTest"`
Expected: PASS, 21 Tests

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt \
  app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt
git commit -m "Wochenplan A17: Rezeptauswahl mit Fleisch-/Fisch-Grenzen, Mindestwerten und Alternative"
```

---

### Task 5: Repository — Plan anwenden, Tauschen, Schloss, Rückgängig

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/WeekplanRepository.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/WeekplanRepositoryPlanTest.kt`

**Interfaces:**
- Consumes: `PlanChange`, `NewWeekplanEntry`, `WeekplanUndo` (Task 3) · `WeekplanRecipeEntity.isLocked` (Task 1)
- Produces (`WeekplanRepository`):
  - `suspend fun recipesForDays(dayIds: List<String>): List<WeekplanRecipeEntity>` — leere Liste ohne DB-Zugriff bei leeren `dayIds`
  - `suspend fun setRecipeLocked(entry: WeekplanRecipeEntity, locked: Boolean)`
  - `suspend fun applyPlanChange(change: PlanChange): WeekplanUndo`
  - `suspend fun replaceRecipe(entry: WeekplanRecipeEntity, newRecipeId: String): WeekplanUndo`
  - `suspend fun undo(undo: WeekplanUndo)`

- [ ] **Step 1: Failing Test** — `app/src/test/kotlin/com/helga/android/WeekplanRepositoryPlanTest.kt`
  (Muster wie `ShoppingRepositoryWearTest`):

```kotlin
/** Schreibpfade von „Plan erstellen", Tausch-Knopf, Schloss und „Rückgängig" (wochenplan A17). */
class WeekplanRepositoryPlanTest {

    private val dao = mockk<WeekplanDao>(relaxed = true)
    private val repository = WeekplanRepository(dao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))

    private fun entry(id: String, dayId: String = "d1", position: Int = 0, locked: Int = 0) = WeekplanRecipeEntity(
        id = id, weekplanDayId = dayId, recipeId = "r-$id", position = position, mealSlot = "dinner",
        isLocked = locked, updatedAt = 1L,
    )

    @Test
    fun `plan change soft-deletes removals and appends additions per day`() = runTest {
        coEvery { dao.maxRecipePosition("d1") } returns 2
        coEvery { dao.maxRecipePosition("d2") } returns null
        val saved = slot<List<WeekplanRecipeEntity>>()
        coEvery { dao.upsertWeekplanRecipes(capture(saved)) } returns Unit
        val removal = entry("old")

        val undo = repository.applyPlanChange(
            PlanChange(
                removals = listOf(removal),
                additions = listOf(
                    NewWeekplanEntry("d1", "a"),
                    NewWeekplanEntry("d1", "b", mealSlot = "lunch"),
                    NewWeekplanEntry("d2", "c"),
                ),
            ),
        )

        coVerify { dao.softDeleteWeekplanRecipe("old", any()) }
        assertEquals(listOf(3, 4, 0), saved.captured.map { it.position })
        assertEquals(listOf("a", "b", "c"), saved.captured.map { it.recipeId })
        assertEquals("lunch", saved.captured[1].mealSlot)
        assertTrue(saved.captured.all { it.dirty == 1 && it.isLocked == 0 && it.updatedAt > 0 })
        assertEquals(WeekplanUndo(restore = listOf(removal), removeIds = saved.captured.map { it.id }), undo)
    }

    @Test
    fun `plan change without additions writes no entries`() = runTest {
        repository.applyPlanChange(PlanChange(removals = listOf(entry("old"))))
        coVerify(exactly = 0) { dao.upsertWeekplanRecipes(any()) }
    }

    @Test
    fun `swap keeps position, meal slot and lock and returns the old entry for undo`() = runTest {
        val saved = slot<WeekplanRecipeEntity>()
        coEvery { dao.upsertWeekplanRecipe(capture(saved)) } returns Unit
        val old = entry("e1", position = 5)

        val undo = repository.replaceRecipe(old, "new")

        assertEquals(old.copy(recipeId = "new", updatedAt = saved.captured.updatedAt, dirty = 1), saved.captured)
        assertTrue(saved.captured.updatedAt > old.updatedAt)
        assertEquals(WeekplanUndo(restore = listOf(old)), undo)
    }

    @Test
    fun `undo removes added entries and restores the old ones with a fresh timestamp`() = runTest {
        val restored = slot<List<WeekplanRecipeEntity>>()
        coEvery { dao.upsertWeekplanRecipes(capture(restored)) } returns Unit

        repository.undo(WeekplanUndo(restore = listOf(entry("old").copy(deleted = 1)), removeIds = listOf("added")))

        coVerify { dao.softDeleteWeekplanRecipe("added", any()) }
        val back = restored.captured.single()
        assertEquals("old", back.id)
        assertEquals(0, back.deleted)
        assertEquals(1, back.dirty)
        assertTrue(back.updatedAt > 1L)
    }

    @Test
    fun `lock flag is written as 1 and 0`() = runTest {
        repository.setRecipeLocked(entry("e1"), locked = true)
        repository.setRecipeLocked(entry("e1"), locked = false)
        coVerify { dao.setRecipeLocked("e1", 1, any()) }
        coVerify { dao.setRecipeLocked("e1", 0, any()) }
    }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanRepositoryPlanTest"`
Expected: Kompilierfehler `Unresolved reference 'applyPlanChange'.`

- [ ] **Step 3: DAO-Abfragen** in `WeekplanDao` ergänzen:

```kotlin
@Query("SELECT * FROM weekplan_recipes WHERE weekplanDayId IN (:dayIds) AND deleted = 0 ORDER BY position ASC")
suspend fun recipesForDays(dayIds: List<String>): List<WeekplanRecipeEntity>

@Query("UPDATE weekplan_recipes SET isLocked = :locked, updatedAt = :ts, dirty = 1 WHERE id = :id")
suspend fun setRecipeLocked(id: String, locked: Int, ts: Long)
```

- [ ] **Step 4: Repository-Methoden** — ein Zeitstempel pro Aufruf. `applyPlanChange`:
  `removals` per `softDeleteWeekplanRecipe`; neue Einträge mit UUID, `dirty = 1`, `mealSlot` aus
  der Addition; Position je Tag ab `(maxRecipePosition(dayId) ?: -1) + 1`, innerhalb des Aufrufs
  hochgezählt (Map Tag → nächste Position); alle Additions in **einem**
  `upsertWeekplanRecipes`-Aufruf, keiner bei leerer Liste; Rückgabe
  `WeekplanUndo(restore = change.removals, removeIds = <neue Ids>)`. `replaceRecipe`: nur
  `recipeId`, `updatedAt`, `dirty` ändern (Position, Mahlzeiten-Tag, Schloss bleiben), Rückgabe
  `WeekplanUndo(restore = listOf(entry))`. `undo`: `removeIds` weich löschen, `restore` als
  Kopien mit `deleted = 0`, frischem `updatedAt`, `dirty = 1` in einem Aufruf zurückschreiben —
  der frische Zeitstempel lässt den alten Stand per LWW auch auf dem Server gewinnen.

- [ ] **Step 5: Tests grün**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanRepositoryPlanTest"`
Expected: PASS, 5 Tests

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt \
  app/src/main/kotlin/com/helga/android/data/repository/WeekplanRepository.kt \
  app/src/test/kotlin/com/helga/android/WeekplanRepositoryPlanTest.kt
git commit -m "Wochenplan A17: Plan anwenden, Tauschen, Schloss und Rückgängig im Repository"
```

---

### Task 6: ViewModel auf den Planer umstellen

Die alte API (`generateWeekplan`, `generateStatus`, `applyProposal`, …) bleibt in diesem Task
noch stehen, damit `WeekplanScreen` kompiliert; Task 7 entfernt sie.

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt`

**Interfaces:**
- Consumes: alles aus Task 2–5 (`planTargets`, `planPreview`, `planWeek`, `pickAlternative`, `SwapHistory`, `previousWeekChange`, `toPlanRules`, `PlanScoring`, `PlanMode`, `PlanPreview`, `PlanChange`, `NewWeekplanEntry`, `WeekplanUndo`; Repository-Methoden aus Task 5)
- Produces (für Task 7):
  - `sealed interface WeekplanEvent` (genau so):

```kotlin
/** Einmalige Rückmeldungen an die Wochenansicht (Hinweisleiste, wochenplan A17). */
sealed interface WeekplanEvent {
    /** Für „Rückgängig" in der Hinweisleiste; `null` = nichts zurückzunehmen. */
    val undo: WeekplanUndo? get() = null

    /** Plan erstellt oder Vorwoche übernommen: [count] Rezepte neu eingeplant. */
    data class Planned(val count: Int, val warning: String?, override val undo: WeekplanUndo) : WeekplanEvent
    data class Swapped(val recipeName: String, override val undo: WeekplanUndo) : WeekplanEvent
    data object NothingToPlan : WeekplanEvent
    data object NoRecipes : WeekplanEvent
    data object NoAlternative : WeekplanEvent
    data object NoPreviousWeek : WeekplanEvent
}
```

  - `val events: SharedFlow<WeekplanEvent>` (privat `MutableSharedFlow(extraBufferCapacity = 1)`)
  - `val planPreview: StateFlow<PlanPreview>` = `combine(days, weekRecipes, preferences.weekplanDays) { d, r, n -> planPreview(d.take(n), r) }`, `stateIn(viewModelScope, WhileSubscribed(5_000), PlanPreview())`
  - `fun createPlan(mode: PlanMode, rules: WeekplanConstraintsEntity)`
  - `fun swapRecipe(entry: WeekplanRecipeEntity)`
  - `fun toggleRecipeLock(entry: WeekplanRecipeEntity)` — `setRecipeLocked(entry, locked = entry.isLocked == 0)`
  - `fun undo(undo: WeekplanUndo)` — `repository.undo(undo)`
  - `fun repeatLastWeek()` — gleiche Signatur, neuer Ablauf

- [ ] **Step 1: Private Helfer** — `planningWindow()` = `days.value.take(preferences.weekplanDays.first())`;
  `candidatePool(c, warnings)` = aktive Rezepte (`allRecipes.value`, `deleted == 0`) ohne die
  seit `heute − c.maxRepeatDays` gekochten (`recipeHistoryDao.getRecentRecipeIds(since)`; leer →
  alle aktiven), dann durch das bestehende `applyRecipeFilters(…, c, warnings)`;
  `planScoring(c)` = `feedbackScores` als Summe von `liked` je `recipeId` aus
  `recipeFeedbackDao.getAll()`, `organicIds` aus `recipeDao.recipeIdsWithOrganicTag()`, wenn
  `c.preferOrganic == 1`, sonst leer;
  `private val swapHistory = SwapHistory()`.

- [ ] **Step 2: `createPlan`** — in genau dieser Reihenfolge, alles in `viewModelScope.launch`:
  1. `rules != constraints.value` → `weekplanConstraintsDao.upsert(rules.copy(id = "global", updatedAt = now, dirty = 1))`.
  2. Fenster und Einträge **frisch aus Room** (`repository.recipesForDays(...)`, nicht
     `weekRecipes.value` — ein eben gesetztes Schloss muss zählen), `planTargets(window, byDay, mode)`.
  3. `daysToFill` leer → `NothingToPlan`, Ende.
  4. `candidatePool(rules, warnings)` leer → `NoRecipes`, Ende (nichts wurde gelöscht).
  5. `planWeek(targets.daysToFill, pool, kept = targets.kept → RecipeEntity über allRecipes.value, rules.toPlanRules(), planScoring(rules))`.
  6. `repository.applyPlanChange(PlanChange(targets.removals, additions))`, je Addition
     `recordHistory(recipeId, planDate)`, `triggerOneShot()`,
     `Planned(additions.size, warnings.firstOrNull(), undo)`.

- [ ] **Step 3: `swapRecipe`** — festes Rezept (`isLocked == 1`) → sofort zurück. Sonst:
  `day = days.value.find { it.id == entry.weekplanDayId } ?: return`; einmal vorab
  `c = constraints.value`, `pool = candidatePool(c)`, `scoring = planScoring(c)` und
  `weekOthers` = Rezepte des Planungsfensters ohne diesen Eintrag (frisch aus Room); `pick()` =
  `pickAlternative(day, allRecipes.value[entry.recipeId], pool, weekOthers, swapHistory.excluded(entry.id, entry.recipeId), c.toPlanRules(), scoring)`;
  `pick() ?: run { swapHistory.restart(entry.id, entry.recipeId); pick() }`; weiter `null` →
  `NoAlternative`. Sonst `repository.replaceRecipe(entry, chosen.id)`,
  `recordHistory(chosen.id, day.planDate)`, `triggerOneShot()`,
  `Swapped(chosen.name.ifBlank { chosen.slug }, undo)`.

- [ ] **Step 4: `repeatLastWeek`** neu — Vorwoche = `weekplanDao.getDaysBetween(montag − 7 Tage, montag − 1 Tag)`
  (`montag = mondayForOffset(_weekOffset.value)`), `previousWeekChange(planningWindow(), …)`;
  keine Additions → `NoPreviousWeek`; sonst `applyPlanChange`, `recordHistory` je Addition,
  `triggerOneShot()`, `Planned(additions.size, warning = null, undo)`.

- [ ] **Step 5: `toggleRecipeLock`, `undo`** — je Repository-Aufruf plus `triggerOneShot()`.

- [ ] **Step 6: Kompilieren und alle Tests**

Run: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL` (Das Projekt hat keine ViewModel-Tests; die Logik dahinter ist in
Task 1–5 getestet, der ViewModel verdrahtet nur.)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt
git commit -m "Wochenplan A17: ViewModel plant, tauscht und nimmt zurück über den Planer"
```

---

### Task 7: Wochenansicht umstellen, Altlasten entfernen, Doku

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt` (alte API entfernen)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt` (Tages-`setLocked` entfernen)
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (`WeekplanAssignmentDto` entfernen — nur das Vorschlagsfenster nutzte sie)
- Modify: `.claude/features/wochenplan/plan.md`, `.claude/features/README.md`, `ROADMAP.md`

**Interfaces:**
- Consumes: `WeekplanEvent`, `events`, `planPreview`, `createPlan`, `swapRecipe`, `toggleRecipeLock`, `undo`, `repeatLastWeek` (Task 6) · `PlanMode`, `PlanPreview` (Task 3) · `allergenJson`, `parseAllergenJson` (Task 2)
- Produces: —

- [ ] **Step 1: Texte** — `<resources xmlns:tools="http://schemas.android.com/tools">`;
  `weekplan_generate` wird „Wochenplan erstellen"; löschen: `weekplan_regenerate_day`,
  `weekplan_lock_day`, `weekplan_lock_badge`, `weekplan_ai_generating`,
  `weekplan_constraints_title`, `weekplan_proposal_title`, `weekplan_proposal_accept`,
  `weekplan_proposal_discard`, `weekplan_constraints_save`, `weekplan_anchor_title`,
  `weekplan_anchor_subtitle`, `weekplan_anchor_skip`, `weekplan_anchor_generate`,
  `weekplan_toggle_skip`. Neu (z. B. hinter `weekplan_add_day`):

```xml
<!-- Wochenplan vereinfachen (wochenplan A17) -->
<string name="weekplan_create_fill">Freie Tage füllen</string>
<plurals name="weekplan_create_fill_hint">
    <item quantity="one">%d freier Tag wird belegt – Geplantes bleibt</item>
    <item quantity="other">%d freie Tage werden belegt – Geplantes bleibt</item>
</plurals>
<string name="weekplan_create_fill_none">Keine freien Tage – alles ist schon geplant</string>
<string name="weekplan_create_replan">Woche neu planen</string>
<plurals name="weekplan_create_replan_hint">
    <item quantity="one">%d Tag wird neu belegt</item>
    <item quantity="other">%d Tage werden neu belegt</item>
</plurals>
<plurals name="weekplan_create_locked_hint">
    <item quantity="one">%d festes Rezept bleibt</item>
    <item quantity="other">%d feste Rezepte bleiben</item>
</plurals>
<string name="weekplan_rules">Regeln anpassen</string>
<!-- „kcal" ist eine Einheit, kein Plural-Wort -->
<string name="weekplan_rules_summary" tools:ignore="PluralsCandidate">🥩 ≤ %1$d · 🐟 ≤ %2$d · 🥬 ≥ %3$d · 🔥 ≤ %4$d kcal</string>
<string name="weekplan_max_kcal">Max. kcal pro Portion</string>
<string name="weekplan_prefer_organic">🌿 Bio bevorzugt</string>
<string name="weekplan_exclude_allergens">🚫 Allergene ausschließen</string>
<plurals name="weekplan_planned">
    <item quantity="one">%d Rezept eingeplant</item>
    <item quantity="other">%d Rezepte eingeplant</item>
</plurals>
<string name="weekplan_swapped">Ersetzt durch %s</string>
<string name="weekplan_undo">Rückgängig</string>
<string name="weekplan_nothing_to_plan">Nichts zu planen – alle Tage sind belegt oder ausgelassen</string>
<string name="weekplan_no_alternative">Keine weitere passende Alternative gefunden</string>
<string name="weekplan_no_previous_week">Vorwoche hat keine Rezepte</string>
<string name="weekplan_swap_recipe">Alternative vorschlagen</string>
<string name="weekplan_lock_recipe">Rezept festsetzen</string>
<string name="weekplan_unlock_recipe">Festsetzen aufheben</string>
```

- [ ] **Step 2: Kopfzeile und Hinweisleiste** (Zeilen Stand vor A17) — entfernen:
  `generateStatus` (144), `exportEvent`-Sammler (159–169), `ProposalSheet`-Aufruf (216–228),
  Tune-Knopf samt `constraintsExpanded` (240–248), `ConstraintsPanel`-Item (327–337),
  Lade-Overlay (440–460). Der Restaurant-Knopf (`contentDescription = weekplan_generate`) setzt
  nur `showCreateSheet = true` — er plant nie selbst (Frage 9). Einkaufswagen-Knopf und der
  Überlaufmenü-Eintrag „Letzte Woche übernehmen" (`viewModel.repeatLastWeek()`) bleiben. Neuer
  Sammler (`val context = LocalContext.current`):

```kotlin
LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
        // Neue Meldung ersetzt die alte, statt sich hinten anzustellen.
        snackbarHostState.currentSnackbarData?.dismiss()
        launch {
            val undo = event.undo
            val result = snackbarHostState.showSnackbar(
                message = weekplanEventMessage(context, event),
                actionLabel = undo?.let { context.getString(R.string.weekplan_undo) },
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && undo != null) viewModel.undo(undo)
        }
    }
}
```

  `private fun weekplanEventMessage(context: Context, event: WeekplanEvent): String`:
  `Planned` → Plural `weekplan_planned(count)`, bei `warning != null` mit Zeilenumbruch
  angehängt · `Swapped` → `weekplan_swapped(recipeName)` · `NothingToPlan` →
  `weekplan_nothing_to_plan` · `NoRecipes` → vorhandenes `weekplan_no_recipes_error` ·
  `NoAlternative` → `weekplan_no_alternative` · `NoPreviousWeek` → `weekplan_no_previous_week`.

- [ ] **Step 3: Erstellen-Sheet** —
  `private fun CreatePlanSheet(preview: PlanPreview, constraints: WeekplanConstraintsEntity, allergies: List<String>, onCreate: (PlanMode, WeekplanConstraintsEntity) -> Unit, onDismiss: () -> Unit)`:
  `ModalBottomSheet` mit `rememberModalBottomSheetState(skipPartiallyExpanded = true)`,
  scrollbare Spalte; Entwurf `remember(constraints) { mutableStateOf(constraints) }` — gilt für
  diesen Lauf, gespeichert wird er erst in `createPlan`, „Abbrechen" verwirft ihn. Inhalt von
  oben: Titel `weekplan_generate` · gefüllter Button „Freie Tage füllen" mit Hinweiszeile
  (`weekplan_create_fill_hint`, bei 0 freien Tagen `weekplan_create_fill_none` und
  deaktiviert) · umrandeter Button „Woche neu planen" mit `weekplan_create_replan_hint`, bei
  festen Rezepten „ · " + `weekplan_create_locked_hint`, deaktiviert bei `replanDays == 0` ·
  Trennlinie · klickbare Zeile (≥ 48 dp) „Regeln anpassen" mit `weekplan_rules_summary` aus dem
  Entwurf und ExpandMore/ExpandLess-Icon (`contentDescription = null`, Zustand steht im Text) ·
  aufgeklappt `ConstraintsEditor` · TextButton `recipe_delete_confirm_cancel`. Beide Buttons:
  Sheet schließen, dann `viewModel.createPlan(mode, draft)`. Helfer
  `PlanModeButton(title, hint, enabled, primary, onClick)` (Button bzw. OutlinedButton mit
  Titel- und Hinweiszeile).

  `private fun ConstraintsEditor(value: WeekplanConstraintsEntity, allergies: List<String>, onChange: (WeekplanConstraintsEntity) -> Unit)`
  ohne eigenen Zustand, ersetzt `ConstraintsPanel` (1196) und `ConstraintsEditorContent` (1236):
  Regler über `RuleSlider(label: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit)`
  (`steps = (range.last - range.first) / step - 1`, Wert per `roundToInt()`) — Max. Fleisch
  0..7, Max. Fisch 0..7, Min. Veggie 0..7 (vorhandene Texte `weekplan_max_meat`,
  `weekplan_max_fish`, `weekplan_min_veg`), Wiederholungssperre 7..28 (`weekplan_max_repeat`),
  Max. kcal pro Portion 300..1200 in 50er-Schritten; Switch „Bio bevorzugt"; bei vorhandenen
  Allergien FilterChips, die `excludeAllergens` über `allergenJson` schreiben.

- [ ] **Step 4: Schloss und Tausch-Knopf je Rezept** — `DayCard`: Parameter
  `onRegenerateDay`/`onToggleLock` (490–491) werden zu
  `onToggleRecipeLock: (WeekplanRecipeEntity) -> Unit` und
  `onSwapRecipe: (WeekplanRecipeEntity) -> Unit` (Aufruf mit `viewModel::toggleRecipeLock`,
  `viewModel::swapRecipe`); Tages-Schloss-Badge (~542) sowie Schloss- und Würfel-Knopf des Tages
  (585–610) entfallen. `RecipeItemRow` (875) und `DayPreviewRecipeRow` (964) bekommen
  `locked: Boolean, onToggleLock: () -> Unit, onSwap: () -> Unit` und zeigen am Zeilenende
  `RecipePlanActions(locked, onToggleLock, onSwap)` (Frage 20): Schloss-`IconButton`
  (`Icons.Filled.Lock`, Farbe `primary`, Text `weekplan_unlock_recipe` / `Icons.Filled.LockOpen`,
  `onSurfaceVariant` mit Alpha 0.6, Text `weekplan_lock_recipe`), daneben nur bei losem Rezept
  `Icons.Filled.Autorenew` mit `weekplan_swap_recipe`. Das bisherige `ProposalSheet` (1389–Ende)
  entfällt.

- [ ] **Step 5: Altlasten entfernen** — im ViewModel `WeekplanGenerateStatus`,
  `_generateStatus`/`generateStatus`, `_exportEvent`/`exportEvent`, `toggleLocked`,
  `saveConstraints`, `generateWeekplan`, `applyProposal`, `discardProposal`,
  `regenerateProposalDay`, `regenerateDay`; `WeekplanDao.setLocked` (Tag);
  `WeekplanAssignmentDto` samt Imports.

Run: `grep -rn "WeekplanAssignmentDto\|generateWeekplan\|regenerateDay\|regenerateProposalDay\|toggleLocked\|ProposalSheet\|ConstraintsPanel\|weekplan_lock_badge\|weekplan_ai_generating" app/src`
Expected: keine Ausgabe

- [ ] **Step 6: Build, Tests, Lint**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug`
Expected: `BUILD SUCCESSFUL`; `grep -c weekplan app/build/reports/lint-results-debug.txt` → `0`

- [ ] **Step 7: Auf dem Gerät prüfen** (Emulator oder Handy, Server-URL eingerichtet)
  1. Besteck-Symbol öffnet nur die Auswahl; „Abbrechen" ändert nichts.
  2. „Freie Tage füllen": Geplantes bleibt, nur leere Tage werden belegt; „Rückgängig" stellt den
     alten Stand her.
  3. Bratkartoffeln festsetzen, Spiegelei am selben Tag lose → „Woche neu planen":
     Bratkartoffeln bleiben, Spiegelei ist weg, der Tag bekommt nichts Neues.
  4. Tausch-Knopf dreimal: jedes Mal ein anderes Rezept, möglichst gleicher Art;
     „Rückgängig" holt das vorige zurück; am festen Rezept fehlt der Tausch-Knopf.
  5. „Regeln anpassen" zeigt die Regler; geänderte Werte gelten und stehen beim nächsten Öffnen
     noch da.
  6. „Letzte Woche übernehmen" (Überlaufmenü) lässt feste Rezepte stehen und bietet
     „Rückgängig".
  7. TalkBack liest „Rezept festsetzen", „Festsetzen aufheben", „Alternative vorschlagen".

- [ ] **Step 8: Doku** — `.claude/features/wochenplan/plan.md`: A17 auf `- [x]` mit
  „**umgesetzt:**"-Zusammenfassung (geänderte Dateien je Task wie oben), Status-Kopf auf
  „**Aufgaben:** 1 offen (15 erledigt; A7→A6 und A13→A12 zusammengelegt)" und Tagesdatum; `.claude/features/README.md` Zeile
  „Wochenplan" auf „1 offen (15 erledigt)"; `ROADMAP.md` A17 von ⬜ auf ✅.

- [ ] **Step 9: Commit**

```bash
git add app/src/main app/src/test .claude/features ROADMAP.md
git commit -m "Wochenplan A17: Erstellen-Sheet, Schloss und Tausch-Knopf je Rezept, Altlasten entfernt"
```
