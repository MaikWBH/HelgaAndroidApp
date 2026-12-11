# Rezepte einfacher finden: Kategorien oben, weniger Tags — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Über der Rezeptliste stehen nur noch die Suche, Fleisch · Fisch · Vegetarisch · Vegan und
ein Filter-Knopf. Favoriten, Sortierung und Tags liegen im Filter-Blatt, das höchstens 15 Tags
zeigt; alle übrigen sind über „Alle Tags (n)“ mit Suche erreichbar und lassen sich anheften. Gleiche
Tags in anderer Schreibweise sind einer, im Rezept stehen höchstens 5. Die Rezeptauswahl im
Wochenplan filtert genauso.

**Architecture:** Die Filterlogik wird rein und testbar: `RecipeCategory.kt` ordnet `proteinType`
einer der vier Kategorien zu (auch für den Planer), `RecipeFilter.kt` fasst Tags ohne Rücksicht auf
Schreibweise zusammen, wählt die sichtbaren Tags aus und filtert. Ein Zustandshalter
(`RecipeFilterState`) verbindet das mit Room und den angehefteten Tags (DataStore); Rezeptliste und
Rezeptauswahl benutzen ihn gleich, ebenso eine gemeinsame Oberfläche (`RecipeSearchAndFilter`).
Gespeicherte Tags bleiben unverändert — zusammengefasst wird nur beim Anzeigen und Filtern. Die
alten Tag-Abfragen und -Dialoge entfallen.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3: `FilterChip`, `InputChip`,
`ModalBottomSheet`), Hilt 2.56, Room 2.7.1 (DB v38), DataStore Preferences. Tests: JUnit4, MockK,
kotlinx-coroutines-test, Turbine.

**Spec:**
- [plan.md](plan.md): „Befunde 2026-12-11“ (Zu viele Tags, Kategorie, Rezeptauswahl), Fragerunde 2026-12-11 (Fragen 17–19 und „Ohne Rückfrage entschieden“), Backlog **A15–A17**, Entscheidungen vom 2026-12-11.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Kotlin-Code; nicht mehr benutzte Strings entfernen.
- Kein `!!`; `MutableStateFlow` bleibt privat (der neue Zustandshalter gibt nur `StateFlow` heraus) — `.claude/guidelines/kotlin-quality.md`.
- Chips, Knöpfe und Anheft-Symbole mit `contentDescription` bzw. sichtbarer Beschriftung, Touch-Ziele ≥ 48 dp — `.claude/guidelines/ux-accessibility.md`; Listen mit `key` — `.claude/guidelines/compose-performance.md`.
- Keine Room-Migration (DB bleibt 38), keine Änderung an gespeicherten Tags, kein Sync-Eingriff. Angeheftete Tags liegen nur in DataStore (`pinned_recipe_tags`, als Tag-Schlüssel) und gelten nur auf dem jeweiligen Handy.
- Kategorien, in dieser Reihenfolge: Fleisch · Fisch · Vegetarisch · Vegan; gespeicherte Werte `fleisch`, `fisch`, `vegetarisch`, `vegan` (wie `CLASSIFY_VALUES` auf dem Server). Gleichwertig gelesen (wie bisher im Planer): `fleisch, meat, geflügel, poultry, rind, schwein` → Fleisch · `fisch, fish, meeresfrüchte, seafood` → Fisch · `vegetarisch, vegetarian` → Vegetarisch · `vegan` → Vegan; alles andere = ohne Kategorie.
- Filterregeln: Vegetarisch zeigt auch vegane Rezepte · mehrere Kategorien = ODER · mehrere Tags = ODER (wie bisher) · Kategorie, Tags, Favoriten und Suche gelten zusammen (UND) · Suche wie bisher in Name, Beschreibung, Tags und Zutaten (Frage 19).
- Tag-Schlüssel: getrimmt, Leerräume zu einem Leerzeichen, klein (`lowercase()`); angezeigt wird die häufigste Schreibweise, bei Gleichstand die alphabetisch erste (`String.compareTo`). Gezählt werden Rezepte, nicht Tag-Zeilen; gelöschte Rezepte zählen nicht.
- Filter-Blatt: alle angehefteten Tags zuerst, dann die häufigsten bis zusammen 15; dort ausgeblendet werden Tags, die eine Kategorie doppeln: `fleisch, fisch, vegetarisch, vegan, veggie, vegetarian, meat, fish` (angeheftet erscheinen sie trotzdem). Gewählte Tags bleiben immer sichtbar.
- Rezeptdetail: höchstens 5 Tags — angeheftete zuerst, dann nach Häufigkeit; der Rest hinter „+n“.
- Aktive Filter aus dem Blatt (Favoriten, Tags) stehen als Zeile mit ✕ unter den Kategorien, nur solange sie aktiv sind. Die Sortierung ist kein Filter: Sie zählt nicht im Knopf-Zähler und bleibt bei „Filter zurücksetzen“ erhalten.
- Tests: `./gradlew :app:testDebugUnitTest`; vor dem letzten Commit zusätzlich `./gradlew :app:lintDebug`.
- Nach jedem Task: Punkt im `plan.md` abhaken (mit „umgesetzt“-Vermerk und Abweichungen), Statuszeile und `../README.md` nachziehen, committen. Kein Pull Request ohne ausdrücklichen Auftrag.
- Zusammenspiel mit [A13-zuletzt-gekocht-foto-import-rueckgaengig.md](A13-zuletzt-gekocht-foto-import-rueckgaengig.md) (ändert dieselben Bildschirme): nicht gleichzeitig umsetzen. Ist A13 schon umgesetzt, bleiben dessen Teile erhalten (`cookedStatsRepository`/`lastCooked` in der Rezeptauswahl, `CookedSection` im Detail, `onPhotoImportClick` an der Rezeptliste). Gemeinsam genutzt: `querySource` aus `app/src/test/kotlin/com/helga/android/SourceText.kt` und `RecipeEntity.withClassification` aus `data/repository/RecipeClassifier.kt` — wer zuerst kommt, legt sie an (Signaturen und Tests wie in A13 Task 1 bzw. Task 4).

## Review Focus

- **Derselbe Tag in anderer Schreibweise („Pasta“, „pasta “, „PASTA“):** ein Chip, und der Filter findet alle drei Rezepte. Test `tags differing in case or spaces are one tag` (Task 1).
- **Ein gewählter Tag fällt aus den 15 (andere Tags wurden häufiger):** Er bleibt im Blatt sichtbar und abwählbar. Test `a selected tag stays visible outside the top list` (Task 1).
- **Tags gelöschter Rezepte:** zählen nicht mit und erscheinen nicht. Test `tags of deleted recipes are not counted` (Task 1).
- **Angehefteter Tag, den kein Rezept mehr trägt:** kein leerer Chip. Test `pinned tags without recipes are not shown` (Task 1).
- **Sammel-Einordnung erfasst jetzt auch Rezepte, die schon eine Mahlzeit, aber keine Kategorie haben:** Von Hand gesetzte Felder (z. B. Küche) bleiben, nur Leeres wird gefüllt. Test `batch classification fills only empty fields` (Task 3).

---

### Task 1: Kategorien und Filterlogik (rezepte A15–A17, Grundlage)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/data/model/RecipeCategory.kt`
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeFilter.kt` (dorthin wandert `enum class SortOrder` aus `RecipeListViewModel.kt`, Zeile 29; gleiches Paket, Importe bleiben)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt` (Zeile 21–35: Synonym-Mengen wandern nach `RecipeCategory.kt`, `proteinCategory` delegiert)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/RecipeDao.kt` (neben `observeAllTagNames`, Zeile 30), `app/src/main/kotlin/com/helga/android/data/repository/RecipeRepository.kt` (Zeile 25–27)
- Test: Create `app/src/test/kotlin/com/helga/android/RecipeFilterTest.kt`

**Interfaces:**
- Produces (`data/model/RecipeCategory.kt`):
  - `enum class RecipeCategory(val storedValue: String) { MEAT("fleisch"), FISH("fisch"), VEGETARIAN("vegetarisch"), VEGAN("vegan") }`
  - `fun recipeCategoryOf(proteinType: String): RecipeCategory?` — Synonyme aus Global Constraints, `trim().lowercase()`.
  - `proteinCategory()` im Planer: MEAT → `MEAT`, FISH → `FISH`, VEGETARIAN und VEGAN → `VEG`, `null` → `OTHER` (Verhalten unverändert).
- Produces (`RecipeDao.kt`, Zeilen-Klasse neben dem DAO wie `TodayRecipeRow` in `WeekplanDao.kt`):
  - `data class TagRow(val recipeId: String, val name: String)`
  - `fun observeTagRows(): Flow<List<TagRow>>` mit `SELECT t.recipeId AS recipeId, t.name AS name FROM recipe_tags t INNER JOIN recipes r ON r.id = t.recipeId WHERE t.deleted = 0 AND r.deleted = 0`; `RecipeRepository.observeTagRows()` reicht durch.
- Produces (`ui/recipes/RecipeFilter.kt`):
  - `data class RecipeFilterSelection(val query: String = "", val categories: Set<RecipeCategory> = emptySet(), val tagKeys: Set<String> = emptySet(), val favoritesOnly: Boolean = false, val sort: SortOrder = SortOrder.NAME)` mit `val sheetFilterCount: Int` (= Anzahl Tags + 1 bei Favoriten).
  - `data class TagCount(val key: String, val label: String, val count: Int)`
  - `data class DetailTags(val visible: List<String>, val hidden: List<String>)`
  - `val CATEGORY_TAG_KEYS: Set<String>` (Liste aus Global Constraints)
  - `fun tagKey(name: String): String`
  - `fun tagOverview(rows: List<TagRow>): List<TagCount>` — je Schlüssel einmal, `count` = verschiedene Rezepte; `label` = häufigste Schreibweise nach Trimmen und Zusammenfassen der Leerräume (Groß-/Kleinschreibung bleibt), bei Gleichstand die alphabetisch erste; sortiert nach `count` absteigend, dann `label`.
  - `fun tagKeysByRecipe(rows: List<TagRow>): Map<String, Set<String>>`
  - `fun quickTags(overview: List<TagCount>, pinned: Set<String>, selected: Set<String>, limit: Int = 15): List<TagCount>` — angeheftete (nur vorhandene, in Übersichts-Reihenfolge), dann die häufigsten ohne `CATEGORY_TAG_KEYS` bis zusammen `limit`, dann gewählte, die sonst fehlen würden.
  - `fun detailTags(names: List<String>, overview: List<TagCount>, pinned: Set<String>, limit: Int = 5): DetailTags` — je Schlüssel einmal, Beschriftung aus der Übersicht (sonst der getrimmte Name); angeheftete zuerst, dann nach Platz in der Übersicht, Unbekannte zuletzt alphabetisch.
  - `fun filterRecipes(recipes: List<RecipeEntity>, tagKeys: Map<String, Set<String>>, selection: RecipeFilterSelection, searchMatchIds: Set<String>): List<RecipeEntity>` — Regeln aus Global Constraints; `NAME` behält die Eingabe-Reihenfolge (Room sortiert nach Name), `RATING`/`UPDATED` absteigend und stabil.

- [ ] **Step 1: Failing Tests**

`RecipeFilterTest.kt` (Hilfen: `recipe(id, protein = "", fav = 0, rating = 0, updatedAt = 0L)` mit `name = id`;
`rows(vararg pairs)` baut `TagRow`s; `querySource` aus `SourceText.kt`, siehe Global Constraints):

```kotlin
@Test fun `protein types map to the four categories`() {
    mapOf("Fleisch" to MEAT, " geflügel " to MEAT, "fish" to FISH, "Meeresfrüchte" to FISH,
        "vegetarisch" to VEGETARIAN, "vegetarian" to VEGETARIAN, "Vegan" to VEGAN,
    ).forEach { (value, category) -> assertEquals(value, category, recipeCategoryOf(value)) }
    listOf("", "süß", "other").forEach { assertNull(it, recipeCategoryOf(it)) }
    assertEquals(listOf("fleisch", "fisch", "vegetarisch", "vegan"), RecipeCategory.entries.map { it.storedValue })
}

@Test fun `planner keeps its three groups`() {
    assertEquals(ProteinCategory.VEG, proteinCategory("vegan"))
    assertEquals(ProteinCategory.VEG, proteinCategory("Vegetarisch"))
    assertEquals(ProteinCategory.MEAT, proteinCategory("Rind"))
    assertEquals(ProteinCategory.OTHER, proteinCategory("süß"))
}

@Test fun `vegetarian includes vegan`() {
    val all = listOf(recipe("veg", "vegetarisch"), recipe("vegan", "vegan"), recipe("fish", "fisch"))
    val shown = filterRecipes(all, emptyMap(), RecipeFilterSelection(categories = setOf(VEGETARIAN)), emptySet())
    assertEquals(listOf("veg", "vegan"), shown.map { it.id })
}

@Test fun `categories add up, the other groups narrow down`() {
    val all = listOf(recipe("meat", "fleisch", fav = 1), recipe("fish", "fisch"), recipe("pasta", "vegetarisch", fav = 1))
    val tags = mapOf("meat" to setOf("grill"), "fish" to setOf("grill"))
    val both = RecipeFilterSelection(categories = setOf(MEAT, FISH))
    assertEquals(listOf("meat", "fish"), filterRecipes(all, tags, both, emptySet()).map { it.id })
    assertEquals(listOf("meat"), filterRecipes(all, tags, both.copy(favoritesOnly = true), emptySet()).map { it.id })
    assertEquals(listOf("fish"), filterRecipes(all, tags, both.copy(tagKeys = setOf("grill"), query = "fi"), emptySet()).map { it.id })
}

@Test fun `search also takes the tag and ingredient matches from Room`() {
    val shown = filterRecipes(listOf(recipe("Suppe"), recipe("Kuchen")), emptyMap(), RecipeFilterSelection(query = "linsen"), setOf("Suppe"))
    assertEquals(listOf("Suppe"), shown.map { it.id })
}

@Test fun `sorting by rating and by last change`() {
    val all = listOf(recipe("a", rating = 3, updatedAt = 1), recipe("b", rating = 5, updatedAt = 3), recipe("c", rating = 3, updatedAt = 2))
    fun sorted(sort: SortOrder) = filterRecipes(all, emptyMap(), RecipeFilterSelection(sort = sort), emptySet()).map { it.id }
    assertEquals(listOf("a", "b", "c"), sorted(SortOrder.NAME))
    assertEquals(listOf("b", "a", "c"), sorted(SortOrder.RATING))
    assertEquals(listOf("b", "c", "a"), sorted(SortOrder.UPDATED))
}

@Test fun `tags differing in case or spaces are one tag`() {
    val rows = rows("r1" to "Pasta", "r2" to "pasta ", "r3" to "PASTA", "r3" to "Pasta", "r4" to "Schnelle  Küche", "r5" to "schnelle Küche")
    assertEquals(listOf(TagCount("pasta", "Pasta", 3), TagCount("schnelle küche", "Schnelle Küche", 2)), tagOverview(rows))
    val shown = filterRecipes((1..5).map { recipe("r$it") }, tagKeysByRecipe(rows), RecipeFilterSelection(tagKeys = setOf("pasta")), emptySet())
    assertEquals(listOf("r1", "r2", "r3"), shown.map { it.id })
}

@Test fun `overview counts recipes and sorts by count, then label`() {
    val overview = tagOverview(rows("r1" to "Suppe", "r2" to "Auflauf", "r3" to "Auflauf", "r1" to "Zucchini", "r4" to "suppe"))
    assertEquals(listOf("Auflauf" to 2, "Suppe" to 2, "Zucchini" to 1), overview.map { it.label to it.count })
}

private val overview = listOf(TagCount("vegan", "Vegan", 50)) +
    (1..20).map { TagCount("t$it", "T$it", 40 - it) } + TagCount("zucchini", "Zucchini", 1)

@Test fun `quick tags - pinned first, then the most frequent, no category duplicates, at most 15`() {
    val shown = quickTags(overview, pinned = setOf("zucchini"), selected = emptySet())
    assertEquals(listOf("zucchini") + (1..14).map { "t$it" }, shown.map { it.key })
}

@Test fun `a selected tag stays visible outside the top list`() {
    assertEquals((1..15).map { "t$it" } + "t20", quickTags(overview, pinned = emptySet(), selected = setOf("t20")).map { it.key })
}

@Test fun `pinned tags without recipes are not shown`() {
    assertFalse("weg" in quickTags(overview, pinned = setOf("weg"), selected = emptySet()).map { it.key })
}

@Test fun `detail shows at most five tags, pinned first, then the most frequent`() {
    val counts = tagOverview(rows("x" to "Pasta", "y" to "Pasta", "z" to "Pasta", "x" to "Schnell", "y" to "Schnell", "x" to "Italienisch"))
    val names = listOf("Omas Liebling", "Italienisch", "pasta", "Pasta", "Schnell", "Sommer", "Abendessen")
    val tags = detailTags(names, counts, pinned = setOf("sommer"))
    assertEquals(listOf("Sommer", "Pasta", "Schnell", "Italienisch", "Abendessen"), tags.visible)
    assertEquals(listOf("Omas Liebling"), tags.hidden)
}

@Test fun `tags of deleted recipes are not counted`() {
    val sql = querySource("data/local/dao/RecipeDao.kt", "observeTagRows")
    listOf("INNER JOIN recipes", "t.deleted = 0", "r.deleted = 0").forEach { assertTrue(it, it in sql) }
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.RecipeFilterTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: recipeCategoryOf` / `filterRecipes` / `TagRow`.

- [ ] **Step 3: Implementieren**

Wie unter Interfaces. `WeekplanPlannerTest` muss unverändert grün bleiben.

- [ ] **Step 4: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest`. Expected: PASS, auch `WeekplanPlannerTest` und `StatsAggregationTest` (die Statistik bleibt bei ihrer eigenen Zuordnung).

- [ ] **Step 5: Committen**

Commit: `Rezepte A15–A17: Kategorien aus dem Protein-Typ, Tags ohne Rücksicht auf Schreibweise, Filterlogik`.

---

### Task 2: Gemeinsamer Filter-Zustand, angeheftete Tags (rezepte A15/A16)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeFilterState.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/preferences/AppPreferences.kt` (Flow neben `lastShoppingListId`, Zeile 56; Schlüssel im `companion object`, Zeile 225–243)
- Test: Create `app/src/test/kotlin/com/helga/android/RecipeFilterStateTest.kt`

**Interfaces:**
- Consumes: alles aus Task 1; `RecipeRepository.observeAll()`, `observeTagRows()`, `observeRecipeIdsByTagOrIngredientSearch(query)`.
- Produces:
  - `AppPreferences.pinnedRecipeTags: Flow<Set<String>>`, `suspend fun setRecipeTagPinned(key: String, pinned: Boolean)`, `KEY_PINNED_RECIPE_TAGS = stringSetPreferencesKey("pinned_recipe_tags")`.
  - `class RecipeFilterState(scope: CoroutineScope, repository: RecipeRepository, preferences: AppPreferences)` mit
    `selection: StateFlow<RecipeFilterSelection>`, `tagOverview: StateFlow<List<TagCount>>`, `pinnedTags: StateFlow<Set<String>>`,
    `quickTags: StateFlow<List<TagCount>>`, `recipes: StateFlow<List<RecipeEntity>>`, `hasRecipes: StateFlow<Boolean>` (es gibt überhaupt Rezepte)
    sowie `setQuery(query: String)`, `toggleCategory(category: RecipeCategory)`, `toggleTag(key: String)`, `toggleFavorites()`,
    `setSort(sort: SortOrder)`, `reset()` (alles außer der Sortierung), `setPinned(key: String, pinned: Boolean)` (startet im `scope`).
    Alle Flows über `stateIn(scope, SharingStarted.WhileSubscribed(5_000), …)`; die Suche über Tags und Zutaten wie bisher in
    `RecipeListViewModel` (Zeile 50–53, nur bei nicht leerer Suche).

- [ ] **Step 1: Failing Tests**

`RecipeFilterStateTest.kt`: `repository` relaxed mit `observeAll()` → `flowOf(listOf(RecipeEntity(id = "lachs", name = "Lachs", proteinType = "fisch"), RecipeEntity(id = "suppe", name = "Suppe", proteinType = "vegan")))`,
`observeTagRows()` → `flowOf(listOf(TagRow("suppe", "Zucchini"), TagRow("lachs", "Pasta")))`,
`observeRecipeIdsByTagOrIngredientSearch("linsen")` → `flowOf(listOf("suppe"))`; `preferences.pinnedRecipeTags` → `flowOf(setOf("zucchini"))`.
Der Zustand läuft in `backgroundScope`.

```kotlin
@Test fun `choosing Fisch shows only fish recipes`() = runTest {
    val state = RecipeFilterState(backgroundScope, repository, preferences)
    state.toggleCategory(RecipeCategory.FISH)
    assertEquals(listOf("lachs"), state.recipes.first { it.size == 1 }.map { it.id })
}

@Test fun `search still finds ingredients and tags`() = runTest {
    val state = RecipeFilterState(backgroundScope, repository, preferences)
    state.setQuery("linsen")
    assertEquals(listOf("suppe"), state.recipes.first { it.size == 1 }.map { it.id })
}

@Test fun `pinned tags of this phone come first`() = runTest {
    val state = RecipeFilterState(backgroundScope, repository, preferences)
    assertEquals(listOf("zucchini", "pasta"), state.quickTags.first { it.size == 2 }.map { it.key })
}

@Test fun `pinning is stored on this phone`() = runTest {
    RecipeFilterState(backgroundScope, repository, preferences).setPinned("pasta", true)
    runCurrent()
    coVerify { preferences.setRecipeTagPinned("pasta", true) }
}

@Test fun `reset clears everything but the sort order`() = runTest {
    val state = RecipeFilterState(backgroundScope, repository, preferences)
    state.setSort(SortOrder.RATING); state.toggleCategory(RecipeCategory.FISH); state.toggleTag("pasta")
    state.toggleFavorites(); state.setQuery("x")
    state.reset()
    assertEquals(RecipeFilterSelection(sort = SortOrder.RATING), state.selection.value)
}

@Test fun `an empty filter result is not an empty recipe book`() = runTest {
    val state = RecipeFilterState(backgroundScope, repository, preferences)
    state.recipes.first { it.isNotEmpty() }
    state.toggleCategory(RecipeCategory.MEAT)
    state.recipes.first { it.isEmpty() }
    assertTrue(state.hasRecipes.first { it })
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.RecipeFilterStateTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: RecipeFilterState` / `pinnedRecipeTags`.

- [ ] **Step 3: Implementieren**

Wie unter Interfaces; `recipes` kombiniert `observeAll()`, `observeTagRows()` (→ `tagKeysByRecipe`), `selection` und die Suchtreffer zu `filterRecipes`.

- [ ] **Step 4: Tests laufen lassen**

Run: wie Step 2. Expected: PASS.

- [ ] **Step 5: Committen**

Commit: `Rezepte A15/A16: gemeinsamer Filter-Zustand, Tags anheften (nur auf diesem Handy)`.

---

### Task 3: Rezeptliste — Kategorien oben, Filter-Blatt, Hinweis „ohne Kategorie“ (rezepte A15–A17)

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeFilterBar.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeListViewModel.kt` (Filter-Zustand Zeile 40–53 und 59–83 sowie die Setter Zeile 87–98 ersetzen — `serverUrl`, `syncStatus` und `refresh` bleiben; `unclassifiedRecipes` Zeile 105–110; `classifyBatch` Zeile 116–150)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeListScreen.kt` (Suche und `FilterBar` Zeile 183–215, Liste Zeile 216–233, Dialoge Zeile 100–134; `FilterBar`, `SortButton`, `TagFilterDialog` entfallen, Zeile 238–335 und 458–509)
- Modify (nur falls A13 noch nicht umgesetzt): Create `app/src/main/kotlin/com/helga/android/data/repository/RecipeClassifier.kt` mit `withClassification` (siehe Global Constraints)
- Modify: `app/src/main/res/values/strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/RecipeListViewModelTest.kt`

**Interfaces:**
- Consumes: `RecipeFilterState` (Task 2), `recipeCategoryOf` (Task 1), `RecipeEntity.withClassification(result)` (A13 Task 4).
- Produces:
  - `RecipeListViewModel.filter: RecipeFilterState` (ersetzt `selectedTags`, `sortOrder`, `searchQuery`, `showFavoritesOnly`, `allTagNames`, `recipes` und deren Setter).
  - `RecipeListViewModel.uncategorizedRecipes: StateFlow<List<UnclassifiedRecipe>>` — Rezepte ohne Kategorie.
  - `unclassifiedRecipes` = `mealSlot == "other"` **oder** ohne Kategorie (bisher nur Ersteres).
  - `classifyBatch` schreibt `recipe.withClassification(result)` statt die Felder zu überschreiben.
  - `@Composable fun RecipeSearchAndFilter(filter: RecipeFilterState, modifier: Modifier = Modifier)` — Suchfeld (wie bisher), darunter eine waagerecht scrollbare Reihe mit vier `FilterChip`s und rechts daneben, fest, ein Filter-Knopf (`Icons.Filled.Tune`) mit Zähler `sheetFilterCount`; darunter nur bei aktiven Blatt-Filtern eine Zeile `InputChip`s mit ✕ (Favoriten, gewählte Tags). Das Filter-Blatt (`ModalBottomSheet`): Favoriten, Sortierung (drei Chips), `quickTags` als Chips, „Alle Tags (n)“, „Filter zurücksetzen“, „Fertig“. „Alle Tags (n)“ schließt es und öffnet das Tag-Blatt: Suchfeld, alle Tags mit Häkchen, Anzahl und Anheft-Knopf (`Icons.Filled.PushPin` / `Icons.Outlined.PushPin`); „Fertig“ führt zurück ins Filter-Blatt. Welches Blatt offen ist, steht in `rememberSaveable`.
  - `@Composable fun NoMatchingRecipes(onReset: () -> Unit, modifier: Modifier = Modifier)` — „Keine Rezepte für diese Auswahl“ und „Filter zurücksetzen“.
  - Strings: `recipes_category_meat` „Fleisch“ · `recipes_category_fish` „Fisch“ · `recipes_category_vegetarian` „Vegetarisch“ · `recipes_category_vegan` „Vegan“ · `recipes_filter_open` „Filter“ · `recipes_filter_open_active` „Filter, %d aktiv“ · `recipes_filter_all_tags` „Alle Tags (%d)“ · `recipes_filter_tag_search` „Tag suchen…“ · `recipes_filter_pin` „„%s“ anheften“ · `recipes_filter_unpin` „„%s“ lösen“ · `recipes_filter_remove` „„%s“ entfernen“ · `recipes_filter_reset` „Filter zurücksetzen“ · `recipes_no_matches` „Keine Rezepte für diese Auswahl“ · Plurals `recipes_uncategorized_hint` („%d Rezept ohne Kategorie – einordnen“ / „%d Rezepte ohne Kategorie – einordnen“). Weiterverwendet: `recipes_filter_favorites`, `recipes_filter_tags`, `recipes_filter_no_tags`, `recipes_filter_done`, `recipes_sort`, `recipes_sort_name`, `recipes_sort_rating`, `recipes_sort_updated`. Entfallen: `recipes_filter_tags_title`, `recipes_filter_clear` (und `recipes_filter_all`, sobald Task 4 die Rezeptauswahl umgestellt hat).

- [ ] **Step 1: Failing Tests**

`RecipeListViewModelTest.kt` (`Dispatchers.setMain(UnconfinedTestDispatcher())`, relaxed Mocks;
`repository.observeAll()` → `flowOf(listOf(RecipeEntity(id = "r1", mealSlot = "dinner"), RecipeEntity(id = "r2", proteinType = "fisch", mealSlot = "dinner"), RecipeEntity(id = "r3", proteinType = "süß", mealSlot = "dinner"), RecipeEntity(id = "r4", proteinType = "fisch", mealSlot = "other")))`,
`observeTagRows()` → `flowOf(emptyList())`, `preferences.pinnedRecipeTags` → `flowOf(emptySet())`, `apiFactory.api()` → `api`):

```kotlin
@Test fun `recipes without category are offered for classification`() = runTest {
    assertEquals(listOf("r1", "r3"), viewModel.uncategorizedRecipes.first { it.isNotEmpty() }.map { it.id })
}

@Test fun `unclassified now also means without category`() = runTest {
    assertEquals(listOf("r1", "r3", "r4"), viewModel.unclassifiedRecipes.first { it.isNotEmpty() }.map { it.id })
}

@Test fun `batch classification fills only empty fields`() = runTest {
    coEvery { repository.findById("r1") } returns RecipeEntity(id = "r1", mealSlot = "dinner", cuisine = "italienisch")
    coEvery { api.classifyRecipe(any()) } returns AiClassifyResponse(proteinType = "vegan", cuisine = "mediterran", mealSlot = "lunch")
    viewModel.classifyBatch(listOf("r1"))
    advanceUntilIdle()
    coVerify { repository.upsertLocal(match { it.proteinType == "vegan" && it.cuisine == "italienisch" && it.mealSlot == "dinner" }) }
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.RecipeListViewModelTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: uncategorizedRecipes`.

- [ ] **Step 3: Implementieren**

Bildschirm: `RecipeSearchAndFilter(viewModel.filter)` ersetzt Suchfeld und `FilterBar`. Ist die Liste
leer: ohne Rezepte überhaupt (`hasRecipes == false`) der bisherige `EmptyState`, sonst
`NoMatchingRecipes { viewModel.filter.reset() }`. Ist eine Kategorie gewählt und
`uncategorizedRecipes` nicht leer, steht als letzter Eintrag der Liste (bei leerer Liste unter
`NoMatchingRecipes`) ein `TextButton` mit `recipes_uncategorized_hint`; er öffnet
`BulkClassifyDialog` mit genau diesen Rezepten. Das Menü oben öffnet ihn wie bisher mit
`unclassifiedRecipes` — der Bildschirm merkt sich dafür, welche Liste der Dialog zeigt.

- [ ] **Step 4: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest`. Expected: PASS.

- [ ] **Step 5: Plan pflegen und committen**

`plan.md` A15 und A17 als „Rezeptliste umgesetzt, Rezeptauswahl folgt“ vermerken (abgehakt wird nach
Task 4 bzw. 5). Commit: `Rezepte A15–A17: Rezeptliste mit Kategorien oben, Filter-Blatt und Hinweis auf Rezepte ohne Kategorie`.

---

### Task 4: Rezeptauswahl im Wochenplan filtert genauso; alte Tag-Abfragen weg (rezepte A15)

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanRecipePickerViewModel.kt` (Filter-Zustand Zeile 37–42 und 48–68, Setter Zeile 77–79)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanRecipePickerScreen.kt` (Suche und `PickerFilterBar` Zeile 100–127, leere Liste Zeile 128–139; `PickerFilterBar`, `PickerSortButton`, `sortLabel` entfallen, Zeile 170–238)
- Modify: `app/src/main/kotlin/com/helga/android/data/local/dao/RecipeDao.kt` (`observeAllTagNames`, `observeRecipeIdsByTag`, `observeRecipeIdsByTags`, Zeile 30–37, entfallen), `app/src/main/kotlin/com/helga/android/data/repository/RecipeRepository.kt` (Zeile 25–27 entfallen)
- Modify: `app/src/main/res/values/strings.xml` (`recipes_filter_all` entfällt)
- Test: Create `app/src/test/kotlin/com/helga/android/WeekplanRecipePickerFilterTest.kt`

**Interfaces:**
- Consumes: `RecipeFilterState`, `RecipeSearchAndFilter`, `NoMatchingRecipes` (Task 2–3).
- Produces: `WeekplanRecipePickerViewModel.filter: RecipeFilterState` (ersetzt `selectedTag`, `sortOrder`, `searchQuery`, `allTagNames`, `recipes` und deren Setter). `dayId`, `serverUrl`, `addRecipe` bleiben — ebenso `cookedStatsRepository`/`lastCooked`, falls A13 schon umgesetzt ist.

- [ ] **Step 1: Failing Test**

`WeekplanRecipePickerFilterTest.kt` (`Dispatchers.setMain(UnconfinedTestDispatcher())`, relaxed Mocks,
`SavedStateHandle(mapOf("dayId" to "d1"))`; `recipeRepository` wie in `RecipeFilterStateTest`):

```kotlin
@Test fun `picker search also finds ingredients`() = runTest {
    viewModel.filter.setQuery("linsen")
    assertEquals(listOf("suppe"), viewModel.filter.recipes.first { it.size == 1 }.map { it.id })
}
```

- [ ] **Step 2: Test laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanRecipePickerFilterTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: filter`.

- [ ] **Step 3: Implementieren**

Bildschirm: `RecipeSearchAndFilter(viewModel.filter)` statt Suchfeld und `PickerFilterBar`; leere
Liste wie in Task 3 (`EmptyState`-Text bzw. `NoMatchingRecipes`), ohne Hinweis „ohne Kategorie“.
Danach die drei alten DAO-Abfragen samt Repository-Durchreichern und die alten Composables löschen;
`grep -rn "observeAllTagNames\|observeRecipeIdsByTag" app/src` findet nichts mehr.

- [ ] **Step 4: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest`. Expected: PASS.

- [ ] **Step 5: Plan pflegen und committen**

`plan.md` A15 abhaken. Commit: `Rezepte A15: Rezeptauswahl im Wochenplan filtert wie die Rezeptliste, alte Tag-Abfragen entfernt`.

---

### Task 5: Höchstens 5 Tags im Rezept, Kategorie im Formular, Anleitung (rezepte A16/A17)

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailViewModel.kt` (neuer Flow neben `uiState`, Zeile 97–110)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailScreen.kt` (`TagsSection` Zeile 360–362 und 480–497)
- Modify: `app/src/main/kotlin/com/helga/android/data/model/RecipeCategory.kt`
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeFormScreen.kt` (Zeile 182–195: Protein-Typ-Feld)
- Modify: `app/src/main/res/values/strings.xml`, `doku/installation-handy-und-uhr.md` (neue Testliste nach der letzten unter „6. Testliste“)
- Modify: `plan.md`, `../README.md`, `../ROADMAP.md`
- Test: Modify `app/src/test/kotlin/com/helga/android/RecipeFilterTest.kt`; Create `app/src/test/kotlin/com/helga/android/RecipeDetailTagsTest.kt`

**Interfaces:**
- Consumes: `detailTags`, `tagOverview`, `TagRow`, `DetailTags` (Task 1), `AppPreferences.pinnedRecipeTags` (Task 2).
- Produces:
  - `RecipeDetailViewModel.shownTags: StateFlow<DetailTags>` — aus `repository.observeTags(recipeId)`, `repository.observeTagRows()` (→ `tagOverview`) und `preferences.pinnedRecipeTags`; Startwert `DetailTags(emptyList(), emptyList())`.
  - `TagsSection(tags: DetailTags)` — sichtbare Tags als Chips, dahinter ein Chip „+n“ (`recipe_tags_more` „+%d“), der die übrigen aufklappt (`rememberSaveable`).
  - `fun nextProteinType(current: String, tapped: RecipeCategory): String` in `RecipeCategory.kt` — Tipp auf die schon gewählte Kategorie → `""`, sonst `tapped.storedValue`.
  - Formular: eigene Zeile „Kategorie“ (`recipe_form_category`) mit vier `FilterChip`s in `FlowRow`; gewählt ist `recipeCategoryOf(state.proteinType)`; Tipp → `viewModel.setProteinType(nextProteinType(state.proteinType, category))`. Ein unbekannter alter Wert bleibt gespeichert, bis eine Kategorie getippt wird. `seasonFit` steht danach allein in seiner Zeile; `recipe_form_protein_type` entfällt.

- [ ] **Step 1: Failing Tests**

In `RecipeFilterTest.kt`:

```kotlin
@Test fun `tapping the chosen category again clears it`() =
    assertEquals("", nextProteinType("fisch", RecipeCategory.FISH))

@Test fun `tapping a category replaces an old value`() {
    assertEquals("vegan", nextProteinType("süß", RecipeCategory.VEGAN))
    assertEquals("", nextProteinType("meat", RecipeCategory.MEAT))
}
```

`RecipeDetailTagsTest.kt` (Aufbau wie `CookedDisplayTest` aus A13 bzw. `RecipeCookViewModelTest`;
`observeTags("r1")` liefert sieben `TagEntity`s „T1“ … „T7“, `observeTagRows()` → `flowOf(emptyList())`,
`preferences.pinnedRecipeTags` → `flowOf(setOf("t7"))`):

```kotlin
@Test fun `detail shows at most five tags`() = runTest {
    val tags = viewModel.shownTags.first { it.visible.isNotEmpty() }
    assertEquals(listOf("T7", "T1", "T2", "T3", "T4"), tags.visible)
    assertEquals(listOf("T5", "T6"), tags.hidden)
}
```

- [ ] **Step 2: Tests laufen lassen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.RecipeFilterTest" --tests "com.helga.android.RecipeDetailTagsTest"`
Expected: FAIL — Kompilierfehler `Unresolved reference: nextProteinType` / `shownTags`.

- [ ] **Step 3: Implementieren**

Wie unter Interfaces.

- [ ] **Step 4: Volle Prüfung**

Run: `./gradlew :app:lintDebug :app:testDebugUnitTest`. Expected: PASS, kein neuer Lint-Fehler.

- [ ] **Step 5: Anleitung**

In `doku/installation-handy-und-uhr.md` eine neue Testliste „Rezepte einfacher finden“ mit den
Punkten aus „Abnahme auf dem Gerät“ unten.

- [ ] **Step 6: Pläne pflegen und committen**

`plan.md` A16 und A17 abhaken; Statuszeilen und `../README.md` nachziehen; in `../ROADMAP.md`
(Nachtrag 2026-12-11) die Punkte 4–6 auf ✅. Commit: `Rezepte A16/A17: höchstens fünf Tags im Rezept, Kategorie im Formular per Chips; Anleitung`.

---

## Abnahme auf dem Gerät (durch den Nutzer)

Hier gibt es weder Handy noch Emulator — diese Punkte sind nur kompiliert und per Unit-Test geprüft.

1. Rezeptliste: Oben stehen nur die Suche, Fleisch · Fisch · Vegetarisch · Vegan und der Filter-Knopf — keine Tags.
2. „Vegetarisch“ antippen: Auch vegane Rezepte erscheinen. Dazu „Fisch“: beide Gruppen.
3. Unter der gefilterten Liste: „… Rezepte ohne Kategorie – einordnen“ → Dialog → nach dem Einordnen erscheinen sie im passenden Filter.
4. Filter-Knopf: Favoriten, Sortierung und höchstens 15 Tags. „Alle Tags (n)“ → „pas“ suchen → „Pasta“ anheften → im Filter-Blatt steht „Pasta“ jetzt vorne.
5. Einen Tag und Favoriten wählen: Unter den Kategorien steht eine Zeile mit ✕; der Knopf zeigt „2“. ✕ entfernt den Filter.
6. Eine Auswahl ohne Treffer: „Keine Rezepte für diese Auswahl“ → „Filter zurücksetzen“ → alle Rezepte, Sortierung unverändert.
7. Ein Rezept mit vielen Tags (z. B. per Adresse importiert): höchstens 5 Tags, „+n“ klappt den Rest auf.
8. Rezept bearbeiten: „Kategorie“ mit vier Chips; ein zweiter Tipp auf den gewählten hebt die Wahl auf.
9. Wochenplan → „+“ an einem Tag: dieselbe Filterzeile; die Suche „Linsen“ findet auch Rezepte mit Linsen als Zutat.
