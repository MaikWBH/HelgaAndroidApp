# Zuletzt gekocht, Rezept abfotografieren, Rückgängig beim Löschen — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Im Rezept steht, wann es zuletzt auf den Tisch kam und wie oft; die Rezeptauswahl im
Wochenplan zeigt das klein bei jedem Rezept. Ein Rezept aus Kochbuch oder Zeitschrift ist mit bis
zu drei Fotos in der App. Ein versehentlich gelöschter Artikel ist mit einem Tipp zurück.

**Architecture:** „Gekocht“ wird nicht gespeichert, sondern aus zwei vorhandenen Quellen gelesen:
vergangene, nicht übersprungene Wochenplantage und Bestätigungen in der Kochansicht
(`recipe_history.cooked = 1`). Eine reine Funktion fasst beide je Rezept und Tag zusammen,
`CookedStatsRepository` liefert das Ergebnis als Flow. Der Foto-Import bekommt einen eigenen
Server-Endpunkt, der alle Fotos in einem Vision-Aufruf liest und dieselbe Antwort liefert wie der
Import per Adresse, samt Einordnung. In der App teilen sich beide Importe Vorschau und Speicherweg
(`ImportedRecipeSaver`); die Einordnung läuft in einem eigenen Coroutine-Bereich (`RecipeClassifier`)
und überlebt das Schließen des Bildschirms. „Rückgängig“ beim Löschen nutzt den vorhandenen
Hinweis-Kanal der Einkaufsliste (`ShoppingMessage`).

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3), Hilt 2.56, Room 2.7.1
(DB v38), Retrofit 2.11 / OkHttp 4.12 / Moshi 1.15.1, Coil 2.7.0, Activity-Result-API (Kamera,
Photo Picker); Server FastAPI 0.115.5, Pydantic 2, httpx 0.28. Tests: JUnit4, MockK,
kotlinx-coroutines-test, Turbine, org.json; Server pytest.

**Spec:**
- [plan.md](plan.md): „Befunde 2026-12-11“, Fragerunde 2026-12-11 (Fragen 14–16 und „Ohne Rückfrage entschieden“), Backlog **A13–A14**, Entscheidungen vom 2026-12-11.
- [../einkaufsliste/plan.md](../einkaufsliste/plan.md): Backlog **A9**.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Kotlin-Code. Fehlertexte des Servers (`detail`) werden unverändert angezeigt.
- Jede lokale Änderung setzt `updatedAt = System.currentTimeMillis()` und `dirty = 1`; jede schreibende Aktion ruft danach `syncScheduler.triggerOneShot()` — `.claude/guidelines/sync-patterns.md`.
- Kein `!!`; neue `MutableStateFlow` bleiben privat — `.claude/guidelines/kotlin-quality.md`.
- Bedienelemente mit `contentDescription`, Touch-Ziele ≥ 48 dp — `.claude/guidelines/ux-accessibility.md`; Listen mit `key` — `.claude/guidelines/compose-performance.md`.
- Keine Room-Migration: DB bleibt Version 38, die neuen Abfragen lesen nur vorhandene Spalten.
- Server: jede Route mit `Depends(require_auth)`, keine Schemaänderung — `server/CLAUDE.md`.
- „Gekocht“ (Frage 14): Wochenplantag mit `planDate < heute`, Tag und Eintrag nicht gelöscht, `isSkipped = 0` — oder `recipe_history.cooked = 1` mit `plannedDate <= heute`. Je Rezept und Datum einmal.
- Altersangabe: 0 Tage „heute“ · 1 „gestern“ · 2–13 „vor n Tagen“ · 14–62 „vor n Wochen“ (n = Tage / 7, abgerundet) · ab 63 „vor n Monaten“ (n = Tage / 30, abgerundet) · Datum in der Zukunft = „heute“.
- Anzeige (Frage 15): Detail „Zuletzt gekocht vor 3 Wochen · insgesamt 7×“ bzw. „Noch nie gekocht“; Rezeptauswahl „Zuletzt vor 3 Wochen“ bzw. nichts. Keine neue Sortierung.
- Foto-Import (Frage 16): 1–3 Fotos · längste Seite 1600 px · JPEG-Qualität 85 · `POST /api/ai/import-photo` · die App wartet auf diesen Pfad 150 s (der Server höchstens 120 s auf die KI) · Server-Fehler 422 „Auf den Fotos wurde kein Rezept erkannt“, 502 „KI nicht erreichbar“ · ein Rezept ohne erkennbaren Titel heißt „Rezept vom Foto“ · höchstens 5 Tags.
- Das Foto wird nicht Rezeptbild; nach dem Speichern öffnet sich das neue Rezept. Der Import per Adresse kehrt wie bisher zurück.
- Tests: App `./gradlew :app:testDebugUnitTest`, Server `cd server && python -m pytest -q` (einmalig vorher `pip install -r server/requirements.txt pytest`).
- Nach jedem Task: Punkt im zuständigen `plan.md` abhaken (mit „umgesetzt“-Vermerk und Abweichungen), Statuszeile und `../README.md` nachziehen, committen. Kein Pull Request ohne ausdrücklichen Auftrag.
- [A15-rezeptsuche-filter-vereinfachen.md](A15-rezeptsuche-filter-vereinfachen.md) ändert ebenfalls `RecipeListScreen`, `RecipeDetailScreen` und die Rezeptauswahl. Nicht gleichzeitig umsetzen. Ist A15 schon umgesetzt, die Stellen hier in dessen Struktur einsetzen: `PickerRecipeCard`, `CreateFab` und die Abschnitte des Rezeptdetails gibt es dort weiterhin. Gemeinsam genutzt: `querySource` in `app/src/test/kotlin/com/helga/android/SourceText.kt` (Task 1) und `RecipeEntity.withClassification` in `data/repository/RecipeClassifier.kt` (Task 4) — hat A15 sie schon angelegt, dort ergänzen statt neu anlegen.

## Review Focus

- **Rezept direkt nach dem Speichern bearbeitet, die Einordnung kommt erst danach an:** Name und von Hand gesetzte Felder bleiben; die Einordnung füllt nur leere Felder. Test `late classification keeps edits made in the meantime` (Task 4).
- **Android beendet Helga, während die Kamera offen ist:** Die schon aufgenommenen Fotos sind nach der Rückkehr noch da. Test `photos survive a restart of the screen` (Task 5).
- **Server noch nicht aktualisiert (`/api/ai/import-photo` fehlt, HTTP 404):** Hinweis „bitte den Helga-Server aktualisieren“ statt „Fehler 404“. Test `server without photo endpoint shows update hint` (Task 5).
- **Ein Foto lässt sich nicht öffnen (in der Galerie gelöscht, Freigabe abgelaufen):** klare Meldung, kein halbes Rezept, kein Server-Aufruf. Test `unreadable photo stops before calling the server` (Task 5).
- **„Rückgängig“, nachdem der Sync die Löschung schon hochgeladen hat:** Der Artikel kommt mit seinem Haken zurück und geht beim nächsten Sync als neuere Änderung raus — auch auf Uhr und anderes Handy. Test `restored items keep their check mark and sync again` (Task 6).

---

### Task 1: „Gekocht“ aus Wochenplan und Kochansicht lesen (rezepte A13, Teil 1)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/model/CookedStats.kt`
- Create: `app/src/main/kotlin/com/helga/android/data/repository/CookedStatsRepository.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt` (neben `observeTodayRecipe`, Zeile 48–56)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/RecipeHistoryDao.kt`
- Test: Create `app/src/test/kotlin/com/helga/android/CookedStatsTest.kt`, `app/src/test/kotlin/com/helga/android/SourceText.kt`

**Interfaces:**
- Produces (`data/model/CookedStats.kt`, Paket `com.helga.android.data.model`):
  - `data class RecipeDate(val recipeId: String, val date: String)` — Ergebniszeile beider Abfragen, `date` als ISO `yyyy-MM-dd`.
  - `data class CookedStat(val lastCooked: LocalDate, val count: Int)`
  - `sealed interface CookedAgo` mit `data object Today`, `data object Yesterday`, `data class Days(val n: Int)`, `data class Weeks(val n: Int)`, `data class Months(val n: Int)`
  - `sealed interface CookedLine` mit `data object Never` und `data class Last(val ago: CookedAgo, val count: Int)`
  - `fun cookedStats(planned: List<RecipeDate>, confirmed: List<RecipeDate>): Map<String, CookedStat>` — beide Listen vereinigt, je `(recipeId, date)` einmal; nicht lesbare Datumstexte fallen weg.
  - `fun cookedAgo(lastCooked: LocalDate, today: LocalDate): CookedAgo` — Schwellen aus Global Constraints.
  - `fun cookedLine(stat: CookedStat?, today: LocalDate): CookedLine` — `null` → `Never`.
- Produces (DAO):
  - `WeekplanDao.observePastPlannedDates(today: String): Flow<List<RecipeDate>>` mit
    `SELECT DISTINCT wr.recipeId AS recipeId, wd.planDate AS date FROM weekplan_days wd INNER JOIN weekplan_recipes wr ON wr.weekplanDayId = wd.id WHERE wd.planDate < :today AND wd.deleted = 0 AND wd.isSkipped = 0 AND wr.deleted = 0`
  - `RecipeHistoryDao.observeConfirmedCookDates(today: String): Flow<List<RecipeDate>>` mit
    `SELECT DISTINCT recipeId, plannedDate AS date FROM recipe_history WHERE deleted = 0 AND cooked = 1 AND plannedDate <= :today`
- Produces (`@Singleton class CookedStatsRepository @Inject constructor(weekplanDao: WeekplanDao, recipeHistoryDao: RecipeHistoryDao)`):
  - `fun observeAll(today: LocalDate = LocalDate.now()): Flow<Map<String, CookedStat>>` — `combine` beider Abfragen mit `today.toString()` → `cookedStats`.
  - `fun observe(recipeId: String, today: LocalDate = LocalDate.now()): Flow<CookedStat?>` — `observeAll(today).map { it[recipeId] }.distinctUntilChanged()`.

- [ ] **Step 1: Failing Tests**

```kotlin
private val today = LocalDate.of(2026, 12, 11)

@Test fun `plan and confirmation on the same day count once`() {
    val stats = cookedStats(
        planned = listOf(RecipeDate("r1", "2026-12-01")),
        confirmed = listOf(RecipeDate("r1", "2026-12-01"), RecipeDate("r1", "2026-12-08")),
    )
    assertEquals(CookedStat(LocalDate.of(2026, 12, 8), count = 2), stats["r1"])
}

@Test fun `unreadable dates are skipped`() {
    val planned = listOf(RecipeDate("r1", ""), RecipeDate("r1", "2026-13-40"), RecipeDate("r1", "2026-12-01"))
    val stats = cookedStats(planned, confirmed = emptyList())
    assertEquals(CookedStat(LocalDate.of(2026, 12, 1), count = 1), stats["r1"])
    assertNull(stats["r2"])
}

@Test fun `age follows the thresholds`() {
    mapOf(
        0L to CookedAgo.Today, -2L to CookedAgo.Today, 1L to CookedAgo.Yesterday,
        2L to CookedAgo.Days(2), 13L to CookedAgo.Days(13), 14L to CookedAgo.Weeks(2),
        62L to CookedAgo.Weeks(8), 63L to CookedAgo.Months(2), 365L to CookedAgo.Months(12),
    ).forEach { (daysAgo, ago) -> assertEquals("$daysAgo", ago, cookedAgo(today.minusDays(daysAgo), today)) }
}

@Test fun `never cooked recipes say so`() {
    assertEquals(CookedLine.Never, cookedLine(null, today))
    assertEquals(CookedLine.Last(CookedAgo.Weeks(3), 7), cookedLine(CookedStat(today.minusDays(21), 7), today))
}

@Test fun `today's plan does not count yet, skipped and deleted days never`() {
    val sql = querySource("data/local/dao/WeekplanDao.kt", "observePastPlannedDates")
    listOf("wd.planDate < :today", "wd.deleted = 0", "wr.deleted = 0", "wd.isSkipped = 0").forEach { assertTrue(it, it in sql) }
}

@Test fun `only confirmed cooking up to today counts`() {
    val sql = querySource("data/local/dao/RecipeHistoryDao.kt", "observeConfirmedCookDates")
    listOf("cooked = 1", "deleted = 0", "plannedDate <= :today").forEach { assertTrue(it, it in sql) }
}

@Test fun `repository merges both sources for the given day`() = runTest {
    val weekplanDao = mockk<WeekplanDao> {
        every { observePastPlannedDates("2026-12-11") } returns flowOf(listOf(RecipeDate("r1", "2026-12-01")))
    }
    val historyDao = mockk<RecipeHistoryDao> {
        every { observeConfirmedCookDates("2026-12-11") } returns flowOf(listOf(RecipeDate("r1", "2026-12-08")))
    }
    val stat = CookedStatsRepository(weekplanDao, historyDao).observe("r1", today).first()
    assertEquals(CookedStat(LocalDate.of(2026, 12, 8), count = 2), stat)
}
```

`internal fun querySource(file: String, function: String): String` in `SourceText.kt` (auch von A15
benutzt) liest den Quelltext wie `TombstonePurgeCompletenessTest` (Projektwurzel über
`settings.gradle.kts`, dann `app/src/main/kotlin/com/helga/android/<file>`) und liefert den Text vom
letzten `@Query(` vor `fun <function>` bis zu dieser Zeile.

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.CookedStatsTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: cookedStats` / `RecipeDate`.

- [ ] **Step 3: Implementieren**

Typen, Funktionen und Abfragen wie unter Interfaces. `cookedStats` liest Datumstexte mit
`runCatching { LocalDate.parse(it) }.getOrNull()`; `cookedAgo` rechnet mit `ChronoUnit.DAYS.between`.

- [ ] **Step 4: Tests laufen lassen**

Run: wie Step 2. Expected: PASS.

- [ ] **Step 5: Committen**

Commit: `Rezepte A13: „gekocht“ aus vergangenen Plantagen und der Kochansicht lesen` (A13 wird nach Task 2 abgehakt).

---

### Task 2: „Zuletzt gekocht“ im Rezeptdetail und in der Rezeptauswahl (rezepte A13, Teil 2)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/components/CookedAgoText.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailViewModel.kt` (Konstruktor Zeile 61–72, neuer Flow neben `nutrition`, Zeile 120)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailScreen.kt` (LazyColumn Zeile 359; neue `CookedSection` neben `RatingSection`, Zeile 462)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanRecipePickerViewModel.kt` (Konstruktor Zeile 27–33)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanRecipePickerScreen.kt` (Aufruf Zeile 154, `PickerRecipeCard` Zeile 240)
- Modify: `app/src/main/res/values/strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/CookedDisplayTest.kt`

**Interfaces:**
- Consumes: `CookedStatsRepository.observe/observeAll`, `cookedAgo`, `cookedLine`, `CookedAgo`, `CookedLine` (Task 1).
- Produces:
  - `RecipeDetailViewModel`: neuer letzter Konstruktor-Parameter `cookedStatsRepository: CookedStatsRepository`; `val cooked: StateFlow<CookedLine?>` — `null`, solange nichts geladen ist (das Detail zeigt dann nichts statt kurz „Noch nie gekocht“).
  - `WeekplanRecipePickerViewModel`: neuer letzter Konstruktor-Parameter `cookedStatsRepository: CookedStatsRepository`; `val lastCooked: StateFlow<Map<String, CookedAgo>>` — nur Rezepte, die schon gekocht wurden.
  - `@Composable fun cookedAgoText(ago: CookedAgo): String`
  - `PickerRecipeCard(recipe, imageUrl, lastCooked: CookedAgo?, onClick, onPick)`
  - Strings: `recipe_cooked_last` „Zuletzt gekocht %1$s · insgesamt %2$d×“ · `recipe_cooked_never` „Noch nie gekocht“ · `weekplan_pick_cooked_last` „Zuletzt %s“ · `cooked_ago_today` „heute“ · `cooked_ago_yesterday` „gestern“ · Plurals `cooked_ago_days` („vor %d Tag“ / „vor %d Tagen“), `cooked_ago_weeks` („vor %d Woche“ / „vor %d Wochen“), `cooked_ago_months` („vor %d Monat“ / „vor %d Monaten“).

- [ ] **Step 1: Failing Tests**

`CookedDisplayTest.kt`: `Dispatchers.setMain(UnconfinedTestDispatcher())`, relaxed Mocks wie in
`RecipeCookViewModelTest`; für das Detail liefern `observeById("r1")` ein `RecipeEntity(id = "r1")`
und `observeIngredients`, `observeInstructions`, `observeTags` je `flowOf(emptyList())`.

```kotlin
@Test fun `detail shows last cooking and count`() = runTest {
    every { cookedStatsRepository.observe("r1", any()) } returns flowOf(CookedStat(LocalDate.now().minusDays(21), 7))
    assertEquals(CookedLine.Last(CookedAgo.Weeks(3), 7), detailViewModel().cooked.first { it != null })
}

@Test fun `detail without cooking says never`() = runTest {
    every { cookedStatsRepository.observe("r1", any()) } returns flowOf(null)
    assertEquals(CookedLine.Never, detailViewModel().cooked.first { it != null })
}

@Test fun `picker labels only cooked recipes`() = runTest {
    every { cookedStatsRepository.observeAll(any()) } returns flowOf(mapOf("r1" to CookedStat(LocalDate.now().minusDays(1), 3)))
    assertEquals(mapOf("r1" to CookedAgo.Yesterday), pickerViewModel().lastCooked.first { it.isNotEmpty() })
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.CookedDisplayTest"`
Expected: FAIL — Kompilierfehler (`cooked`, `lastCooked`, Konstruktor-Parameter fehlen).

- [ ] **Step 3: Implementieren**

Detail: `observe(recipeId).map { cookedLine(it, LocalDate.now()) }.stateIn(viewModelScope, WhileSubscribed(5_000), null)`.
Auswahl: `observeAll().map { stats -> stats.mapValues { cookedAgo(it.value.lastCooked, today) } }` mit
`today = LocalDate.now()`, Startwert `emptyMap()`. `CookedSection(line: CookedLine?)` steht direkt
nach `RatingSection` (Text `bodyMedium`, Farbe `onSurfaceVariant`, Abstände wie `RatingSection`).
`PickerRecipeCard` zeigt „Zuletzt …“ unter der Zeitangabe (`bodySmall`, `onSurfaceVariant`).

- [ ] **Step 4: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest`. Expected: PASS, alle übrigen Tests grün.

- [ ] **Step 5: Plan pflegen und committen**

`plan.md` A13 abhaken. Commit: `Rezepte A13: „Zuletzt gekocht“ im Rezeptdetail und in der Rezeptauswahl`.

---

### Task 3: Server liest ein Rezept aus bis zu drei Fotos (rezepte A14, Teil 1)

**Files:**
- Modify: `server/app/models.py` (neben `AiUrlImportRequest`, Zeile 311)
- Modify: `server/app/ai.py` (Vision-Aufrufe Zeile 398–457; neue Funktionen nach `import_url`, Zeile 258–316)
- Modify: `server/app/main.py` (neben `/api/ai/import-url`, Zeile 124–126)
- Modify: `server/CLAUDE.md` (Tabelle „KI-Endpunkte“: `import-url` und `import-photo` ergänzen)
- Test: Create `server/tests/test_import_photo.py`

**Interfaces:**
- Produces (`models.py`): `AiPhotoImage(image_base64: str, mime_type: str = "image/jpeg")` · `AiPhotoImportRequest(images: List[AiPhotoImage] = Field(min_length=1, max_length=3))`.
- Produces (`ai.py`):
  - `async def _vision(system: str, user_text: str, images: list[tuple[str, str]]) -> str` — alle Bilder (`(base64, mime)`) in **einer** Nachricht, Reihenfolge wie übergeben. `_vision_openai`/`_vision_anthropic` nehmen `images` statt eines Bildes, Timeout bleibt 120 s. `_vision_once(system, user_text, image_b64, mime_type)` bleibt für die Bon-Erkennung und ruft `_vision(system, user_text, [(image_b64, mime_type)])`.
  - `def _openai_user_content(user_text: str, images: list[tuple[str, str]]) -> list[dict]` — erst der Text, dann je Bild `{"type": "image_url", "image_url": {"url": f"data:{mime};base64,{b64}", "detail": "high"}}`.
  - `def _anthropic_user_content(user_text: str, images: list[tuple[str, str]]) -> list[dict]` — erst je Bild `{"type": "image", "source": {"type": "base64", "media_type": mime, "data": b64}}`, dann der Text. Mit einem Bild sind beide Listen genau der bisherige Bon-Aufruf.
  - `RECIPE_PHOTO_SYSTEM`, `RECIPE_PHOTO_USER` (Inhalt siehe Step 3).
  - `def parse_recipe_photo_json(raw: str) -> AiImportResponse | None`
  - `async def import_photo(req: AiPhotoImportRequest) -> AiImportResponse` — ruft `_vision` einmal mit allen Fotos; `httpx.HTTPError` → `HTTPException(502, "KI nicht erreichbar")`; `None` → `HTTPException(422, "Auf den Fotos wurde kein Rezept erkannt")`.
- Produces (`main.py`): `@app.post("/api/ai/import-photo", response_model=AiImportResponse, dependencies=[Depends(require_auth)])` → `ai_module.import_photo(req)`.

- [ ] **Step 1: Failing Tests**

`server/tests/test_import_photo.py` — Kopf und Fixture `client` wie in `test_images_cache.py`
(ohne `IMAGES_DIR`), dazu `import httpx` und `from app import ai, db, main`.

```python
RAW = '''```json
{"name": "Linsensuppe", "recipe_yield": "4 Portionen", "prep_time_minutes": 15, "cook_time_minutes": 45,
 "ingredients": ["200 g rote Linsen", "Für die Einlage:", "1 Zwiebel", " "],
 "instructions": ["Zwiebel würfeln.", "", "Alles 45 Minuten köcheln."],
 "tags": ["Suppe", "Eintopf", "Linsen", "Winter", "Schnell", "Vegan"],
 "protein_type": "vegan", "effort": "mittel", "cuisine": "klingonisch", "meal_slot": "brunch", "season_fit": "winter"}
```'''
ONE_PHOTO = {"images": [{"image_base64": "AAA"}]}


def test_parse_reads_the_recipe():
    r = ai.parse_recipe_photo_json(RAW)
    assert (r.name, r.recipe_yield) == ("Linsensuppe", "4 Portionen")
    assert [(i.quantity, i.unit, i.food) for i in r.ingredients] == [(200.0, "g", "rote Linsen"), (1.0, "", "Zwiebel")]
    assert [s.text for s in r.instructions] == ["Zwiebel würfeln.", "Alles 45 Minuten köcheln."]
    assert (r.prep_time, r.cook_time, r.total_time) == ("PT15M", "PT45M", "")
    assert r.tags == ["Suppe", "Eintopf", "Linsen", "Winter", "Schnell"]
    assert (r.protein_type, r.effort, r.cuisine, r.meal_slot, r.season_fit) == ("vegan", "mittel", "", "other", "winter")
    assert (r.source_url, r.image_url) == ("", "")


def test_parse_without_recipe_is_none():
    assert ai.parse_recipe_photo_json("Auf dem Bild ist eine Katze.") is None
    assert ai.parse_recipe_photo_json('{"name": "", "ingredients": [], "instructions": []}') is None
    assert ai.parse_recipe_photo_json('{"name": "Kaputt",') is None


def test_parse_names_an_untitled_recipe():
    assert ai.parse_recipe_photo_json('{"ingredients": ["1 Ei"]}').name == "Rezept vom Foto"


def test_one_image_keeps_the_receipt_payload():
    assert ai._openai_user_content("t", [("AAA", "image/jpeg")]) == [
        {"type": "text", "text": "t"},
        {"type": "image_url", "image_url": {"url": "data:image/jpeg;base64,AAA", "detail": "high"}},
    ]
    assert ai._anthropic_user_content("t", [("AAA", "image/jpeg")]) == [
        {"type": "image", "source": {"type": "base64", "media_type": "image/jpeg", "data": "AAA"}},
        {"type": "text", "text": "t"},
    ]


def test_vision_content_keeps_the_photo_order():
    images = [("AAA", "image/jpeg"), ("BBB", "image/png")]
    assert [p["image_url"]["url"] for p in ai._openai_user_content("t", images)[1:]] == [
        "data:image/jpeg;base64,AAA", "data:image/png;base64,BBB"]
    assert [p["source"]["data"] for p in ai._anthropic_user_content("t", images)[:2]] == ["AAA", "BBB"]


def test_all_photos_go_into_one_call(client, monkeypatch):
    calls = []

    async def fake_vision(system, user_text, images):
        calls.append(images)
        return RAW

    monkeypatch.setattr(ai, "_vision", fake_vision)
    body = {"images": [{"image_base64": "AAA"}, {"image_base64": "BBB", "mime_type": "image/png"}]}
    r = client.post("/api/ai/import-photo", json=body, headers=KEY)
    assert r.status_code == 200 and r.json()["name"] == "Linsensuppe"
    assert calls == [[("AAA", "image/jpeg"), ("BBB", "image/png")]]


@pytest.mark.parametrize("count", [0, 4])
def test_one_to_three_photos(client, count):
    body = {"images": [{"image_base64": "AAA"}] * count}
    assert client.post("/api/ai/import-photo", json=body, headers=KEY).status_code == 422


def test_no_recipe_on_the_photos_is_422(client, monkeypatch):
    async def fake_vision(*_, **__):
        return "Kein Rezept zu sehen."

    monkeypatch.setattr(ai, "_vision", fake_vision)
    r = client.post("/api/ai/import-photo", json=ONE_PHOTO, headers=KEY)
    assert r.status_code == 422 and r.json()["detail"] == "Auf den Fotos wurde kein Rezept erkannt"


def test_unreachable_ai_is_502(client, monkeypatch):
    async def fake_vision(*_, **__):
        raise httpx.ConnectError("weg")

    monkeypatch.setattr(ai, "_vision", fake_vision)
    r = client.post("/api/ai/import-photo", json=ONE_PHOTO, headers=KEY)
    assert r.status_code == 502 and r.json()["detail"] == "KI nicht erreichbar"


def test_photo_import_needs_the_api_key(client):
    assert client.post("/api/ai/import-photo", json=ONE_PHOTO).status_code == 401
```

- [ ] **Step 2: Tests laufen lassen**

Run: `cd server && python -m pytest tests/test_import_photo.py -q`
Expected: FAIL — `AttributeError: module 'app.ai' has no attribute 'parse_recipe_photo_json'`, die Route antwortet 404.

- [ ] **Step 3: Implementieren**

Prompt (deutsch, Wortlaut frei), was er festlegen muss:
- System: liest Rezepte von Fotos (Kochbuchseite, Zeitschrift, handgeschriebene Karte, Bildschirmfoto); die 1–3 Fotos gehören zu **einem** Rezept, in dieser Reihenfolge; Antwort NUR als JSON-Objekt, ohne Markdown.
- User: Felder `name`, `description`, `recipe_yield`, `prep_time_minutes`, `cook_time_minutes`, `total_time_minutes`, `ingredients` (eine Zeile je Zutat wie gedruckt, mit Menge und Einheit; Zwischenüberschriften als eigene Zeile mit „:“ am Ende), `instructions` (ein Schritt je Eintrag), `tags` (bis zu 5 kurze Stichwörter) und die fünf Einordnungsfelder mit den erlaubten Werten aus `CLASSIFY_VALUES` (Aufbau wie in `classify()`, Zeile 162–171). Nichts erfinden, was nicht auf den Fotos steht — ausgenommen Einordnung und Tags. Ist kein Rezept zu sehen: `{}`.

`parse_recipe_photo_json`: Codezaun und JSON-Suche wie in `classify()` (Zeile 184–188); kein Objekt
oder ungültiges JSON → `None`. Zutaten über `parse_ingredient_line`; Zwischenüberschriften
(`is_header_line`) und leere Zeilen fallen weg, wie in `import_url`. Schritte ohne leere Einträge,
Zeiten über `_mins_to_iso`, Tags getrimmt und auf 5 gekürzt. Einordnungswerte nur aus
`CLASSIFY_VALUES`, sonst `""`; `meal_slot` sonst `"other"`. Ohne Namen, Zutaten und Schritte →
`None`; nur ohne Namen → „Rezept vom Foto“.

- [ ] **Step 4: Tests laufen lassen**

Run: `cd server && python -m pytest -q`
Expected: PASS — auch alle übrigen Server-Tests.

- [ ] **Step 5: Committen**

Commit: `Rezepte A14: Server liest ein Rezept aus bis zu drei Fotos (POST /api/ai/import-photo)`.

---

### Task 4: Gemeinsamer Speicherweg, Einordnung im Hintergrund (rezepte A14, Teil 2)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/repository/ImportedRecipeSaver.kt`
- Create: `app/src/main/kotlin/com/helga/android/data/repository/RecipeClassifier.kt` (gibt es sie schon aus A15 Task 3 mit `withClassification`, dort ergänzen)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/UrlImportViewModel.kt` (Konstruktor Zeile 40–44, `save` Zeile 84–138; `classifyRecipeAsync` Zeile 140–170 entfällt)
- Test: Create `app/src/test/kotlin/com/helga/android/ImportedRecipeSaverTest.kt`

**Interfaces:**
- Produces (`ImportedRecipeSaver.kt`):
  - `data class NewRecipe(val recipe: RecipeEntity, val ingredients: List<IngredientEntity>, val instructions: List<InstructionEntity>, val tags: List<TagEntity>)`
  - `fun ImportedRecipeDto.toNewRecipe(now: Long = System.currentTimeMillis(), newId: () -> String = { UUID.randomUUID().toString() }): NewRecipe` — Felder wie bisher in `UrlImportViewModel.save` (Zeile 87–128: `slug = id`, `localImageUri = ""`, Zutaten ab Position 0, Schritte ab Position 1), aber `mealSlot = mealSlot.ifBlank { "other" }` statt fest `"other"`. Die erste `newId()` ist die Rezept-ID.
  - `fun ImportedRecipeDto.needsClassification(): Boolean` — `true`, wenn eines der fünf Einordnungsfelder leer ist (`mealSlot` gilt bei `""` und `"other"` als leer).
  - `@Singleton class ImportedRecipeSaver @Inject constructor(repository: RecipeRepository, classifier: RecipeClassifier, syncScheduler: SyncScheduler)` mit `suspend fun save(dto: ImportedRecipeDto): String` — speichert über `repository.saveRecipe`, ruft `syncScheduler.triggerOneShot()`, startet `classifier.classifyInBackground(…)` nur bei `dto.needsClassification()`, liefert die neue Rezept-ID.
- Produces (`RecipeClassifier.kt`):
  - `fun RecipeEntity.withClassification(result: AiClassifyResponse): RecipeEntity` — füllt nur **leere** Felder (`mealSlot` leer bei `""`/`"other"`); ein leeres Ergebnisfeld (bei `mealSlot` auch `"other"`) ändert nichts.
  - `@Singleton class RecipeClassifier internal constructor(apiFactory: SyncApiFactory, repository: RecipeRepository, syncScheduler: SyncScheduler, scope: CoroutineScope)` mit `@Inject constructor(apiFactory, repository, syncScheduler)`, das `CoroutineScope(SupervisorJob() + Dispatchers.IO)` übergibt (wie `WidgetUpdater`). Kein eigenes `withContext` innen — der Bereich bestimmt den Dispatcher.
  - `fun classifyInBackground(recipe: RecipeEntity, ingredients: List<String>, tags: List<String>)` — startet im eigenen Bereich `classifyRecipe(AiClassifyRequest(recipe.name, recipe.description, tags, ingredients))`, liest das Rezept **nach** der Antwort neu (`repository.findById`), schreibt `withClassification` per `upsertLocal` nur bei einer Änderung und ruft dann `syncScheduler.triggerOneShot()`. Fehler bleiben still: Das Rezept ist schon gespeichert.
- Produces: `UrlImportViewModel(apiFactory: SyncApiFactory, saver: ImportedRecipeSaver)`; `save(recipe, onSuccess)` ruft `saver.save(recipe)` und danach `onSuccess()`.

- [ ] **Step 1: Failing Tests**

```kotlin
@Test fun `meal slot from the import is kept`() {
    assertEquals("dinner", ImportedRecipeDto(name = "A", mealSlot = "dinner").toNewRecipe().recipe.mealSlot)
    assertEquals("other", ImportedRecipeDto(name = "A", mealSlot = "").toNewRecipe().recipe.mealSlot)
}

@Test fun `ingredients from 0, steps from 1, all linked to the recipe`() {
    val ids = generateSequence(1) { it + 1 }.map { "id$it" }.iterator()
    val new = ImportedRecipeDto(
        name = "A",
        ingredients = listOf(ImportedIngredientDto(food = "Mehl"), ImportedIngredientDto(food = "Ei")),
        instructions = listOf(ImportedInstructionDto(text = "Rühren")),
        tags = listOf("Kuchen"),
    ).toNewRecipe(now = 5L, newId = { ids.next() })
    assertEquals(Triple("id1", "id1", 5L), Triple(new.recipe.id, new.recipe.slug, new.recipe.createdAt))
    assertEquals(listOf(0, 1), new.ingredients.map { it.position })
    assertEquals(listOf(1), new.instructions.map { it.position })
    val links = new.ingredients.map { it.recipeId } + new.instructions.map { it.recipeId } + new.tags.map { it.recipeId }
    assertEquals(setOf("id1"), links.toSet())
}

@Test fun `classification fills only empty fields`() {
    val merged = RecipeEntity(id = "r1", proteinType = "fisch", mealSlot = "other")
        .withClassification(AiClassifyResponse(proteinType = "vegan", mealSlot = "dinner", effort = "schnell", seasonFit = "winter"))
    assertEquals(listOf("fisch", "dinner", "schnell", "", "winter"),
        listOf(merged.proteinType, merged.mealSlot, merged.effort, merged.cuisine, merged.seasonFit))
}

@Test fun `fully classified imports skip the extra request`() = runTest {
    saver.save(ImportedRecipeDto(name = "A", proteinType = "fisch", effort = "schnell", cuisine = "deutsch", mealSlot = "dinner", seasonFit = "winter"))
    coVerify { repository.saveRecipe(any(), any(), any(), any()) }
    verify { syncScheduler.triggerOneShot() }
    verify(exactly = 0) { classifier.classifyInBackground(any(), any(), any()) }
}

@Test fun `classification survives leaving the screen`() = runTest {
    val classifier = RecipeClassifier(apiFactory, repository, syncScheduler, CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)))
    coEvery { api.classifyRecipe(any()) } coAnswers { delay(5_000); AiClassifyResponse(proteinType = "vegan") }
    coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", name = "Suppe")
    val screen = CoroutineScope(StandardTestDispatcher(testScheduler))
    screen.launch { classifier.classifyInBackground(RecipeEntity(id = "r1", name = "Suppe"), emptyList(), emptyList()) }
    runCurrent()
    screen.cancel()
    advanceUntilIdle()
    coVerify { repository.upsertLocal(match { it.id == "r1" && it.proteinType == "vegan" }) }
}

@Test fun `late classification keeps edits made in the meantime`() = runTest {
    val classifier = RecipeClassifier(apiFactory, repository, syncScheduler, CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)))
    coEvery { api.classifyRecipe(any()) } returns AiClassifyResponse(proteinType = "vegan", effort = "schnell")
    coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", name = "Neuer Name", proteinType = "fisch")
    classifier.classifyInBackground(RecipeEntity(id = "r1", name = "Suppe"), emptyList(), emptyList())
    advanceUntilIdle()
    coVerify { repository.upsertLocal(match { it.name == "Neuer Name" && it.proteinType == "fisch" && it.effort == "schnell" }) }
}

@Test fun `url import saves through the shared saver and then closes`() = runTest {
    val saver = mockk<ImportedRecipeSaver> { coEvery { save(any()) } returns "r1" }
    var closed = false
    UrlImportViewModel(apiFactory, saver).save(ImportedRecipeDto(name = "A")) { closed = true }
    coVerify { saver.save(ImportedRecipeDto(name = "A")) }
    assertTrue(closed)
}
```

Aufbau: `apiFactory` liefert per `coEvery { api() }` einen `mockk<SyncApi>()`; `repository` und
`syncScheduler` relaxed; `saver = ImportedRecipeSaver(repository, classifier = mockk(relaxed = true), syncScheduler)`;
`Dispatchers.setMain(UnconfinedTestDispatcher())` für den ViewModel-Test.

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.ImportedRecipeSaverTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: toNewRecipe` / `RecipeClassifier`.

- [ ] **Step 3: Implementieren**

Wie unter Interfaces. `UrlImportViewModel` verliert `repository` und `syncScheduler`; Hilt braucht
kein Modul (`@Singleton` + `@Inject constructor`).

- [ ] **Step 4: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest`. Expected: PASS.

- [ ] **Step 5: Plan pflegen und committen**

In `plan.md` beim Befund „Die Einordnung nach dem Import geht vermutlich verloren“ „behoben“
vermerken. Commit: `Rezepte A14: gemeinsamer Speicherweg für Importe, Einordnung läuft unabhängig vom Bildschirm`.

---

### Task 5: Rezept abfotografieren in der App (rezepte A14, Teil 3)

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` (nach `ImportedRecipeDto`, Zeile 607)
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/SyncApi.kt` (neben `importFromUrl`, Zeile 43–44)
- Create: `app/src/main/kotlin/com/helga/android/data/remote/AiTimeouts.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/remote/SyncApiFactory.kt` (Interceptor in `api()`, Zeile 34–40)
- Create: `app/src/main/kotlin/com/helga/android/data/remote/HttpErrorDetail.kt` (aus `UrlImportViewModel.extractErrorDetail`, Zeile 77–82; `UrlImportViewModel` nutzt es mit)
- Create: `app/src/main/kotlin/com/helga/android/data/util/AiImageEncoder.kt` (aus `ReceiptRepository.encodeJpegBase64`/`downscale`, Zeile 181–199; `ReceiptRepository` ruft es mit `MAX_AI_IMAGE_DIM` und `AI_JPEG_QUALITY`)
- Create: `app/src/main/kotlin/com/helga/android/data/util/RecipePhotoEncoder.kt`
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/ImportPreview.kt` (`ImportPreview` und `MetaChip` aus `UrlImportScreen.kt`, Zeile 135–200, als `internal`)
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/PhotoImportViewModel.kt`, `app/src/main/kotlin/com/helga/android/ui/recipes/PhotoImportScreen.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/components/CreateFab.kt`, `ui/recipes/RecipeListScreen.kt` (Zeile 172), `ui/recipes/RecipeDetailScreen.kt` (Zeile 329), `app/src/main/kotlin/com/helga/android/HelgaNavGraph.kt` (Routen Zeile 50–73, Rezeptliste Zeile 200–208, Detail Zeile 322–333)
- Modify: `app/src/main/res/xml/file_paths.xml`, `app/src/main/res/values/strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/PhotoImportViewModelTest.kt`, `app/src/test/kotlin/com/helga/android/AiTimeoutsTest.kt`

**Interfaces:**
- Consumes: `ImportedRecipeSaver.save(dto): String` (Task 4); Endpunkt `POST /api/ai/import-photo` (Task 3).
- Produces:
  - DTOs (`@JsonClass(generateAdapter = true)`): `PhotoImportImage(@Json(name = "image_base64") val imageBase64: String, @Json(name = "mime_type") val mimeType: String = "image/jpeg")`, `PhotoImportRequest(val images: List<PhotoImportImage>)`.
  - `@POST("api/ai/import-photo") suspend fun importFromPhotos(@Body req: PhotoImportRequest): ImportedRecipeDto` in `SyncApi`.
  - `fun aiReadTimeoutSeconds(path: String): Int?` — 150 für Pfade, die auf `api/ai/import-photo` enden, sonst `null`. Der Interceptor in `SyncApiFactory.api()` setzt damit `chain.withReadTimeout(it, TimeUnit.SECONDS)`.
  - `fun httpErrorDetail(e: HttpException): String?` — `detail` aus der FastAPI-Fehlerantwort, sonst `null`.
  - `object AiImageEncoder { fun encodeJpegBase64(bitmap: Bitmap, maxDim: Int, quality: Int): String }`
  - `@Singleton class RecipePhotoEncoder @Inject constructor(@ApplicationContext context: Context)` mit `suspend fun encode(uri: String): String?` — auf `Dispatchers.IO`: `ReceiptImagePreprocessor.loadUprightBitmap(context, Uri.parse(uri), maxDim = 1600)` → `AiImageEncoder.encodeJpegBase64(bitmap, 1600, 85)`; `null`, wenn das Bild fehlt oder nicht lesbar ist (auch bei `SecurityException`/`IOException`).
  - `sealed interface PhotoImportStatus` mit `data object Idle`, `data object Reading`, `data class Success(val recipe: ImportedRecipeDto)`, `data class Failed(@StringRes val message: Int, val detail: String? = null)` — der Bildschirm zeigt `detail ?: stringResource(message)`.
  - `data class PhotoImportState(val photos: List<String> = emptyList(), val status: PhotoImportStatus = PhotoImportStatus.Idle, val isSaving: Boolean = false)`
  - `@HiltViewModel class PhotoImportViewModel @Inject constructor(savedStateHandle: SavedStateHandle, apiFactory: SyncApiFactory, encoder: RecipePhotoEncoder, saver: ImportedRecipeSaver)` mit `val state: StateFlow<PhotoImportState>`, `fun addPhotos(uris: List<String>)` (bis insgesamt 3, Doppelte zählen nicht, Status zurück auf `Idle`), `fun removePhoto(uri: String)`, `fun recognize()`, `fun save(recipe: ImportedRecipeDto, onSaved: (String) -> Unit)`. Die Fotos liegen im `SavedStateHandle` unter `"photos"` (`ArrayList<String>`).
  - Fehlerzuordnung in `recognize()`: ein Foto nicht lesbar → `Failed(R.string.photo_import_unreadable)` ohne Server-Aufruf · HTTP 404 → `Failed(R.string.photo_import_server_too_old)` · andere HTTP-Fehler → `Failed(R.string.photo_import_failed, httpErrorDetail(e))` · `IOException` → `Failed(R.string.photo_import_unreachable)`.
  - `CreateFab(onNewRecipe, onAiGenerate, onUrlImport, onPhotoImport: () -> Unit, onRemix = null, modifier)` — neuer Eintrag „Rezept abfotografieren“ (`Icons.Filled.PhotoCamera`) direkt über „URL importieren“. `RecipeListScreen` bekommt `onPhotoImportClick`, `RecipeDetailScreen` `onPhotoImport`.
  - `internal const val ROUTE_RECIPE_PHOTO_IMPORT = "recipe/photo-import"`; nach dem Speichern `navController.navigate(recipeDetailRoute(id)) { popUpTo(ROUTE_RECIPES) }`, wie bei `ROUTE_AI_GENERATE` (Zeile 244 ff.).
  - `file_paths.xml`: `<cache-path name="recipe_photos" path="recipe_photos/" />`
  - Strings: `fab_photo_import` und `photo_import_title` „Rezept abfotografieren“ · `photo_import_hint` „Bis zu 3 Fotos eines Rezepts – zum Beispiel Zutaten und Zubereitung.“ · `photo_import_camera` „Foto aufnehmen“ · `photo_import_gallery` „Aus der Galerie“ · `photo_import_remove` „Foto %d entfernen“ · `photo_import_recognize` „Rezept erkennen“ · `photo_import_reading` „Rezept wird gelesen – das kann eine Minute dauern …“ · `photo_import_unreadable` „Ein Foto ließ sich nicht öffnen. Bitte entfernen und neu aufnehmen.“ · `photo_import_unreachable` „Server nicht erreichbar“ · `photo_import_server_too_old` „Der Server kennt das Abfotografieren noch nicht – bitte den Helga-Server aktualisieren.“ · `photo_import_failed` „Erkennen fehlgeschlagen“

- [ ] **Step 1: Failing Tests**

`PhotoImportViewModelTest.kt` (`Dispatchers.setMain(UnconfinedTestDispatcher())`; `encoder` liefert
für `"a"` → `"A"`, `"b"` → `"B"`; `apiFactory.api()` → `api`; `handle = SavedStateHandle()`;
`vm()` baut `PhotoImportViewModel(handle, apiFactory, encoder, saver)`):

```kotlin
@Test fun `at most three photos are kept`() {
    val vm = vm()
    vm.addPhotos(listOf("a", "b"))
    vm.addPhotos(listOf("b", "c", "d"))
    assertEquals(listOf("a", "b", "c"), vm.state.value.photos)
}

@Test fun `photos survive a restart of the screen`() {
    vm().addPhotos(listOf("a", "b"))
    assertEquals(listOf("a", "b"), vm().state.value.photos)
}

@Test fun `all photos go to the server in one request`() = runTest {
    val dto = ImportedRecipeDto(name = "Suppe")
    coEvery { api.importFromPhotos(any()) } returns dto
    val vm = vm().apply { addPhotos(listOf("a", "b")); recognize() }
    coVerify(exactly = 1) { api.importFromPhotos(PhotoImportRequest(listOf(PhotoImportImage("A"), PhotoImportImage("B")))) }
    assertEquals(PhotoImportStatus.Success(dto), vm.state.value.status)
}

@Test fun `unreadable photo stops before calling the server`() = runTest {
    coEvery { encoder.encode("b") } returns null
    val vm = vm().apply { addPhotos(listOf("a", "b")); recognize() }
    assertEquals(PhotoImportStatus.Failed(R.string.photo_import_unreadable), vm.state.value.status)
    coVerify(exactly = 0) { api.importFromPhotos(any()) }
}

@Test fun `server without photo endpoint shows update hint`() = runTest {
    coEvery { api.importFromPhotos(any()) } throws HttpException(Response.error<Any>(404, "".toResponseBody(null)))
    val vm = vm().apply { addPhotos(listOf("a")); recognize() }
    assertEquals(PhotoImportStatus.Failed(R.string.photo_import_server_too_old), vm.state.value.status)
}

@Test fun `server message is shown as it is`() = runTest {
    val body = """{"detail":"Auf den Fotos wurde kein Rezept erkannt"}""".toResponseBody(null)
    coEvery { api.importFromPhotos(any()) } throws HttpException(Response.error<Any>(422, body))
    val vm = vm().apply { addPhotos(listOf("a")); recognize() }
    assertEquals(PhotoImportStatus.Failed(R.string.photo_import_failed, "Auf den Fotos wurde kein Rezept erkannt"), vm.state.value.status)
}

@Test fun `offline says server unreachable`() = runTest {
    coEvery { api.importFromPhotos(any()) } throws IOException("offline")
    val vm = vm().apply { addPhotos(listOf("a")); recognize() }
    assertEquals(PhotoImportStatus.Failed(R.string.photo_import_unreachable), vm.state.value.status)
}

@Test fun `saving opens the new recipe`() = runTest {
    val dto = ImportedRecipeDto(name = "Suppe")
    coEvery { saver.save(dto) } returns "r9"
    var opened: String? = null
    vm().save(dto) { opened = it }
    assertEquals("r9", opened)
}
```

`AiTimeoutsTest.kt`:

```kotlin
@Test fun `photo import waits longer than the server`() {
    assertEquals(150, aiReadTimeoutSeconds("/api/ai/import-photo"))
    assertEquals(150, aiReadTimeoutSeconds("/helga/api/ai/import-photo"))
    assertNull(aiReadTimeoutSeconds("/api/ai/import-url"))
    assertNull(aiReadTimeoutSeconds("/api/sync"))
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.PhotoImportViewModelTest" --tests "com.helga.android.AiTimeoutsTest"`
Expected: FAIL — Kompilierfehler (`PhotoImportViewModel`, `aiReadTimeoutSeconds` fehlen).

- [ ] **Step 3: Implementieren**

Bildschirm `PhotoImportScreen(onBack: () -> Unit, onSaved: (String) -> Unit, viewModel = hiltViewModel())`,
von oben: Hinweis · bis zu 3 Vorschaubilder (Coil, 96 dp, Nummer, ✕ mit `photo_import_remove`) ·
„Foto aufnehmen“ und „Aus der Galerie“ (bei 3 Fotos gesperrt) · „Rezept erkennen“ (ab 1 Foto, nicht
während `Reading`) · bei `Reading` Ladekreis und `photo_import_reading` · bei `Failed` Text in
Fehlerfarbe · bei `Success` `ImportPreview(recipe, isSaving) { viewModel.save(recipe, onSaved) }`.
Kamera: `TakePicture` in `cacheDir/recipe_photos/<UUID>.jpg` über den FileProvider
`${packageName}.fileprovider`; die wartende Adresse in `rememberSaveable` (als String), damit sie
einen Prozess-Neustart übersteht; Kamera-Erlaubnis wie `ReceiptScanScreen.kt:113-122`. Galerie:
`PickMultipleVisualMedia(maxItems = 3)` mit `ImageOnly`. Aufnahmen bleiben wie beim Bon-Scan im
Cache; kein eigenes Aufräumen.

- [ ] **Step 4: Tests und Lint laufen lassen**

Run: `./gradlew :app:lintDebug :app:testDebugUnitTest`. Expected: PASS, kein neuer Lint-Fehler.

- [ ] **Step 5: Plan pflegen und committen**

`plan.md` A14 abhaken. Commit: `Rezepte A14: Rezept abfotografieren — bis zu drei Fotos, Vorschau, danach öffnet sich das Rezept`.

---

### Task 6: Rückgängig beim Löschen in der Einkaufsliste, Anleitung (einkaufsliste A9)

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/ShoppingRepository.kt` (`deleteCheckedItems` Zeile 180–186; neue `restoreItems` nach `softDeleteItemsById`, Zeile 154–161)
- Modify: `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListViewModel.kt` (`ShoppingMessage` Zeile 53–56, `deleteItem` Zeile 476, `deleteCheckedItems` Zeile 490)
- Modify: `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListScreen.kt` (Meldungen Zeile 187–206)
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `doku/installation-handy-und-uhr.md` (neue Testliste 6.11 nach 6.10, Zeile 241)
- Modify: `../einkaufsliste/plan.md`, `plan.md`, `../README.md`, `../ROADMAP.md`
- Test: Create `app/src/test/kotlin/com/helga/android/ShoppingRepositoryUndoDeleteTest.kt`, `app/src/test/kotlin/com/helga/android/ShoppingUndoDeleteViewModelTest.kt`

**Interfaces:**
- Produces:
  - `ShoppingRepository.deleteCheckedItems(listId: String): List<String>` — IDs der eben gelöschten Artikel, leer, wenn nichts erledigt war.
  - `ShoppingRepository.restoreItems(ids: List<String>): Int` — nur Artikel mit `deleted = 1` zurück auf `deleted = 0` (`updatedAt = now`, `dirty = 1`); Haken, Menge und Gang bleiben; liefert die Anzahl.
  - `ShoppingMessage.ItemsDeleted(val count: Int, val name: String?, val ids: List<String>)` — `name` bei einem einzeln gelöschten Artikel.
  - `ShoppingListViewModel.undoDelete(ids: List<String>)` — `restoreItems`, dann `syncScheduler.triggerOneShot()`.
  - Strings: `shopping_item_deleted` „„%s“ gelöscht“ · Plurals `items_deleted` („%d Artikel gelöscht“ für one und other). Aktion: vorhandenes `shopping_undo`, Dauer `SnackbarDuration.Long`.

- [ ] **Step 1: Failing Tests**

`ShoppingRepositoryUndoDeleteTest.kt` (Aufbau wie `ShoppingRepositoryQuickCaptureTest`;
`item(id, deleted = 0, checked = 0, updatedAt = 1L, dirty = 0)` baut ein `ShoppingItemEntity` in Liste `"l1"`):

```kotlin
@Test fun `deleting checked items returns their ids`() = runTest {
    coEvery { dao.checkedItems("l1") } returns listOf(item("a", checked = 1), item("b", checked = 1))
    assertEquals(listOf("a", "b"), repository.deleteCheckedItems("l1"))
    coVerify { dao.upsertItems(match { list -> list.all { it.deleted == 1 && it.dirty == 1 } }) }
}

@Test fun `restore revives exactly the given ids`() = runTest {
    coEvery { dao.findItemById("a") } returns item("a", deleted = 1)
    coEvery { dao.findItemById("b") } returns item("b", deleted = 0)
    coEvery { dao.findItemById("x") } returns null
    assertEquals(1, repository.restoreItems(listOf("a", "b", "x")))
    coVerify(exactly = 1) { dao.upsertItem(any()) }
}

@Test fun `restored items keep their check mark and sync again`() = runTest {
    coEvery { dao.findItemById("a") } returns item("a", deleted = 1, checked = 1, updatedAt = 10L, dirty = 0)
    repository.restoreItems(listOf("a"))
    coVerify { dao.upsertItem(match { it.deleted == 0 && it.isChecked == 1 && it.dirty == 1 && it.updatedAt > 10L }) }
}
```

`ShoppingUndoDeleteViewModelTest.kt` (`Dispatchers.setMain(UnconfinedTestDispatcher())`, relaxed
Mocks für alle elf Abhängigkeiten; `repository.observeLists()` → `flowOf(listOf(ShoppingListEntity(id = "l1")))`,
`preferences.lastShoppingListId` und `preferences.defaultShoppingListId` → `flowOf("")` (beide `Flow<String>`), `SavedStateHandle()`):

```kotlin
@Test fun `deleting one item offers undo with its name`() = runTest {
    viewModel.deleteItem(ShoppingItemEntity(id = "a", listId = "l1", name = "Milch"))
    assertEquals(ShoppingMessage.ItemsDeleted(1, "Milch", listOf("a")), viewModel.messages.first())
}

@Test fun `deleting checked items offers undo for exactly those`() = runTest {
    coEvery { repository.deleteCheckedItems("l1") } returns listOf("a", "b")
    viewModel.deleteCheckedItems()
    assertEquals(ShoppingMessage.ItemsDeleted(2, null, listOf("a", "b")), viewModel.messages.first())
}

@Test fun `undo restores and syncs`() = runTest {
    viewModel.undoDelete(listOf("a", "b"))
    coVerify { repository.restoreItems(listOf("a", "b")) }
    verify { syncScheduler.triggerOneShot() }
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.ShoppingRepositoryUndoDeleteTest" --tests "com.helga.android.ShoppingUndoDeleteViewModelTest"`
Expected: FAIL — Kompilierfehler (`restoreItems`, `ItemsDeleted`, `undoDelete` fehlen).

- [ ] **Step 3: Implementieren**

Neuer Zweig im `when (message)` (Zeile 189) nach dem Muster von `ItemsAdded`: vorherige Meldung
schließen, Text `shopping_item_deleted` mit Name bzw. `items_deleted`, Aktion `shopping_undo`,
`SnackbarDuration.Long`, bei `ActionPerformed` → `viewModel.undoDelete(message.ids)`. Das gilt für
Wischen (Zeile 629, 654, 674), „Erledigte löschen“ (Zeile 375) und „Fertig“ im Verschieben-Modus
(Zeile 357). `deleteCheckedItems` schickt keine Meldung, wenn nichts gelöscht wurde.

- [ ] **Step 4: Volle Prüfung**

Run: `./gradlew :app:lintDebug :app:testDebugUnitTest` und `cd server && python -m pytest -q`
Expected: alles grün.

- [ ] **Step 5: Anleitung**

In `doku/installation-handy-und-uhr.md` neue Testliste „6.11 Zuletzt gekocht, Rezept abfotografieren,
Rückgängig“ mit den Punkten aus „Abnahme auf dem Gerät“ unten. Dazu der Hinweis: Fürs Abfotografieren
muss zuerst der Server aktualisiert werden (Version taggen und im Homelab ausrollen, `server/CLAUDE.md`
„Deployment“). Die Reihenfolge ist egal: Mit altem Server läuft die App weiter und zeigt beim
Abfotografieren den Hinweis.

- [ ] **Step 6: Pläne pflegen und committen**

`../einkaufsliste/plan.md` A9 abhaken; Statuszeilen und `../README.md` nachziehen; in `../ROADMAP.md`
(Nachtrag 2026-12-11) die Punkte 1–3 auf ✅. Commit: `Einkaufsliste A9: Rückgängig nach dem Löschen und nach „Erledigte löschen“; Anleitung`.

---

## Abnahme auf dem Gerät (durch den Nutzer)

Hier gibt es weder Handy noch Emulator — diese Punkte sind nur kompiliert und per Unit-Test geprüft.

1. Ein Rezept, das letzte Woche im Wochenplan stand: Das Detail zeigt „Zuletzt gekocht vor … · insgesamt …×“; ein nie geplantes Rezept „Noch nie gekocht“.
2. Rezeptauswahl im Wochenplan: Bei schon gekochten Rezepten steht „Zuletzt vor …“, bei den anderen nichts. Ein Rezept, das nur heute im Plan steht, zählt erst ab morgen.
3. Kochansicht → „Fertig“ bei einem nie geplanten Rezept → Detail „Zuletzt gekocht heute · insgesamt 1×“.
4. Server aktualisiert: „+“ → „Rezept abfotografieren“ → ein Foto mit der Kamera, eines aus der Galerie → „Rezept erkennen“ → Vorschau → „Speichern“ → das neue Rezept öffnet sich und hat kurz darauf eine Kategorie.
5. In den Entwickleroptionen „Aktivitäten nicht speichern“ einschalten, dann ein Foto aufnehmen: Nach der Rückkehr sind alle Fotos noch da. Danach die Option wieder ausschalten.
6. Server noch alt: Beim Erkennen erscheint „bitte den Helga-Server aktualisieren“.
7. Import per Adresse: Nach dem Speichern geht es sofort zurück — das Rezept bekommt trotzdem eine Kategorie (vorher meist nicht).
8. Einkaufsliste: Artikel wegwischen → „„Milch“ gelöscht · Rückgängig“ → Artikel ist wieder da, auch auf der Uhr. Drei Artikel abhaken → „Erledigte löschen“ → „3 Artikel gelöscht · Rückgängig“ → alle drei sind zurück, mit Haken.
