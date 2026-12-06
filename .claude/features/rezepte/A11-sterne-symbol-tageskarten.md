# Sterne, Heute-kochen-Karte, Tage aufklappen, App-Symbol Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rezepte werden nur noch über von Hand gesetzte Sterne bewertet (Rezeptdetail und
„Wie war's?" nach dem Kochen), die Daumen verschwinden. Die „Heute kochen"-Karte über der
Rezeptliste fällt weg. Wochenplan-Tage klappen einzeln auf und zu. Handy und Uhr bekommen das
App-Symbol „Kochtopf mit Dampf".

**Architecture:** `RecipeEntity.rating` (0 = unbewertet, 1–5) ist wieder ein Eingabefeld:
`RecipeRepository.setRating` schreibt es über das vorhandene `RecipeDao.updateRating` (setzt
`dirty = 1`), die Tipp-Regel liegt als reine Funktion `nextRating` in `ui/recipes/RecipeRating.kt`
neben der gemeinsamen Sternezeile `StarRatingRow`. Der Planer rankt nach `recipe.rating` statt
nach Daumen-Summen; `recipe_feedback` bleibt in Room, Sync und Server unverändert, wird aber
nicht mehr beschrieben, also keine Migration (DB bleibt v38). Statt eines ausgewählten Tages
hält das `WeekplanViewModel` eine Menge offener Tage, und jede Tageskarte liest aus den
Wochen-Listen, die es schon gibt. Das Symbol besteht nur aus Vektoren: Verlauf, Vordergrund und
eine einfarbige Ebene, identisch in `app/` und `wear/`.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.10.01, Material 3, material-icons-extended),
Hilt, Room; Tests JUnit4 + MockK + kotlinx-coroutines-test + Turbine.

**Spec:** [plan.md](plan.md) — „Sterne-Interview (2026-12-06)" (Fragen 9–13 und „Ohne Rückfrage
entschieden"), Ziele, Entscheidungen vom 2026-12-06, Backlog **A11** und **A12**;
[../wochenplan/plan.md](../wochenplan/plan.md) — „Interview Tage aufklappen (2026-12-06)"
(Fragen 32–34), Entscheidungen vom 2026-12-06, Backlog **A20**;
[../plattform/plan.md](../plattform/plan.md) — „Frage App-Symbol (2026-12-06)" (Frage 18),
Entscheidung vom 2026-12-06, Backlog **A6**.

## Global Constraints

- UI-Texte nur deutsch in `app/src/main/res/values/strings.xml`, nie fest im Compose-Code.
- Jede lokale Änderung setzt `updatedAt = System.currentTimeMillis()` und `dirty = 1` — `.claude/guidelines/sync-patterns.md`. Jede ViewModel-Methode, die schreibt, ruft danach `syncScheduler.triggerOneShot()`.
- Kein `!!`; `MutableStateFlow` privat — `.claude/guidelines/kotlin-quality.md`.
- Jedes Icon mit `contentDescription` (rein dekorativ: `null`), Touch-Ziele ≥ 48 dp — `.claude/guidelines/ux-accessibility.md`.
- Keine Room-Migration: DB bleibt Version 38. `RecipeFeedbackEntity`, `RecipeFeedbackDao`, Sync-DTO und Server bleiben unverändert; neue Daumen-Daten entstehen nicht mehr.
- Bewertung = `RecipeEntity.rating`: 0 = unbewertet, 1–5 Sterne. Vorhandene Werte bleiben unverändert („die aktuellen Bewertungen sollen stehen bleiben").
- Rezeptdetail: Tipp auf Stern *n* setzt *n*; ein Tipp auf den bereits gesetzten Stern setzt 0 (Frage 12). Dialog „Wie war's?": ein Tipp setzt immer *n*, auch wenn *n* schon gesetzt ist; „Überspringen" und Wegtippen ändern nichts (Entscheidung 2026-12-06).
- Planer-Rangwert je Rezept: Sterne − 3, unbewertet zählt wie 3 Sterne (−2 … +2); Favorit +2 und Bio-Tag +1 bleiben (Frage 11).
- Push-Erinnerung „Heute kochen 🍳", ihr Schalter und `TodayRecipeWidget` bleiben (Frage 13).
- Wochenplan: beliebig viele Tage offen; ein Tipp auf die Kopfzeile klappt auf/zu; Start und Wochenwechsel = alle zu; der Zustand lebt im ViewModel (Fragen 33–34).
- App-Symbol: weißer Topf mit orangem Streifen `#FF8F00` und drei Dampffäden auf Verlauf `#43A047` → `#1B5E20`, einfarbige Ebene, Handy und Uhr gleich; keine PNG-Mipmaps (`minSdk 26`) (Frage 18).
- Nach jedem Task committen; kein Pull Request ohne ausdrücklichen Auftrag.

## Review Focus

- **Rezept mit altem Wert (z. B. 4 Sterne, früher aus Daumen errechnet):** das Detail zeigt 4, ein Tipp auf 4 macht es unbewertet, ein Tipp auf 2 setzt 2. Tests `tapping the set star clears the rating` und `tapping another star replaces the rating` (Task 1).
- **„Wie war's?" bei einem schon bewerteten Rezept, Tipp auf dieselbe Zahl:** die Bewertung bleibt gesetzt und wird nicht gelöscht. Test `cook dialog stars set the rating even when it is already set` (Task 1).
- **„Überspringen" oder Dialog wegtippen:** die Sterne bleiben, das Kochen wird trotzdem im Verlauf eingetragen. Test `skipping the rating keeps the stars and still records cooking` (Task 1).
- **Unbewertete Rezepte im Planer:** sie liegen vor schlecht bewerteten (1–2 Sterne) und hinter gut bewerteten (4–5 Sterne). Tests `more stars rank first` und `unrated recipes count as three stars` (Task 2).
- **Offener Tag, danach „Tag abhängen", Löschen oder Wochenwechsel:** kein Tag bleibt als „offen" hängen, und die neue Woche startet zugeklappt. Tests `days open and close independently and a week change closes all` und `detaching or deleting an open day closes it` (Task 3).

---

### Task 1: Sterne setzen — Rezeptdetail und „Wie war's?"

**Files:**
- Create: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeRating.kt`
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/RecipeRepository.kt` (neue Methode; `recalculateRating` bleibt bis Task 2, weil `WeekplanViewModel` es noch aufruft)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeCookViewModel.kt` (Konstruktor ohne `recipeFeedbackDao`, `confirmCooked`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailViewModel.kt` (neue Methode `rate`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeDetailScreen.kt:359-361` (Aufruf), `:460-490` (`RatingSection`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeCookScreen.kt:164-175` (`finish`, Dialogaufruf), `:720-745` (`CookRatingDialog`)
- Modify: `app/src/main/res/values/strings.xml`
- Test: Create `app/src/test/kotlin/com/helga/android/RecipeRatingTest.kt`, `RecipeRepositoryRatingTest.kt`, `RecipeCookViewModelTest.kt`

**Interfaces:**
- Consumes: `RecipeDao.updateRating(id: String, rating: Int, updatedAt: Long)` (vorhanden, setzt `dirty = 1`).
- Produces:
  - `fun nextRating(current: Int, tapped: Int): Int` — `tapped == current` → 0, sonst `tapped`.
  - `@Composable fun StarRatingRow(rating: Int, onRate: (Int) -> Unit, modifier: Modifier = Modifier)` in `RecipeRating.kt`: fünf `IconButton` (48 dp), je ein 32-dp-Icon. Gesetzt: `Icons.Filled.Star` in `primary`; leer: `Icons.Outlined.StarBorder` in `onSurfaceVariant`. `contentDescription = pluralStringResource(R.plurals.recipe_rating_stars, i, i)`, `Modifier.semantics { selected = i == rating }`, `onClick = { onRate(i) }`.
  - `suspend fun RecipeRepository.setRating(recipeId: String, rating: Int)` → `recipeDao.updateRating(recipeId, rating.coerceIn(0, 5), System.currentTimeMillis())`.
  - `RecipeCookViewModel(savedStateHandle, repository, recipeHistoryDao, syncScheduler, timerManager)` mit `fun confirmCooked(stars: Int = 0)`: trägt wie bisher das Kochen in `recipe_history` ein; bei `stars in 1..5` danach `repository.setRating(recipeId, stars)`; schreibt kein `RecipeFeedbackEntity` mehr; zum Schluss `syncScheduler.triggerOneShot()`.
  - `RecipeDetailViewModel.rate(star: Int)`: liest `uiState.value.recipe`, schreibt `repository.setRating(recipe.id, nextRating(recipe.rating, star))`, danach Sync wie `toggleFavorite`.

- [ ] **Step 1: Failing Tests**

`RecipeRatingTest.kt`:

```kotlin
class RecipeRatingTest {
    @Test
    fun `tapping another star replaces the rating`() {
        assertEquals(3, nextRating(current = 0, tapped = 3))
        assertEquals(2, nextRating(current = 4, tapped = 2))
        assertEquals(5, nextRating(current = 1, tapped = 5))
    }

    @Test
    fun `tapping the set star clears the rating`() {
        assertEquals(0, nextRating(current = 4, tapped = 4))
        assertEquals(0, nextRating(current = 1, tapped = 1))
    }
}
```

`RecipeRepositoryRatingTest.kt`. `recipeDao = mockk<RecipeDao>(relaxed = true)`; das Repository wird mit benannten Argumenten gebaut: `RecipeRepository(recipeDao = recipeDao, recipeFeedbackDao = mockk(relaxed = true), shoppingRepository = mockk(relaxed = true))`:

```kotlin
@Test
fun `setRating stores the stars as a local change`() = runTest {
    repository.setRating("r1", 4)
    coVerify { recipeDao.updateRating("r1", 4, any()) }
}

@Test
fun `setRating keeps the value between zero and five`() = runTest {
    repository.setRating("r1", 9)
    repository.setRating("r2", -1)
    coVerify { recipeDao.updateRating("r1", 5, any()) }
    coVerify { recipeDao.updateRating("r2", 0, any()) }
}
```

`RecipeCookViewModelTest.kt`. Setup wie `WeekplanViewModelWeekTest`: `Dispatchers.setMain(UnconfinedTestDispatcher())` in `@Before`, `resetMain` in `@After`. Dazu:
- `repository = mockk<RecipeRepository>(relaxed = true)` mit `observeById("r1")`, das `flowOf(RecipeEntity(id = "r1", rating = 4))` liefert, und `observeInstructions`/`observeIngredients`, die `flowOf(emptyList())` liefern;
- `recipeHistoryDao = mockk(relaxed = true)` mit `coEvery { markCooked(any(), any(), any()) } returns 1`;
- `timerManager = mockk<CookingTimerManager>(relaxed = true)` mit `every { activeTimers } returns MutableStateFlow(emptyList())`;
- `syncScheduler = mockk(relaxed = true)`;
- `viewModel = RecipeCookViewModel(SavedStateHandle(mapOf("recipeId" to "r1")), repository, recipeHistoryDao, syncScheduler, timerManager)`.

```kotlin
@Test
fun `cooking with stars sets the rating and records cooking`() = runTest {
    viewModel.confirmCooked(stars = 2)
    coVerify { recipeHistoryDao.markCooked("r1", any(), any()) }
    coVerify { repository.setRating("r1", 2) }
    verify { syncScheduler.triggerOneShot() }
}

@Test
fun `cook dialog stars set the rating even when it is already set`() = runTest {
    viewModel.confirmCooked(stars = 4)
    coVerify { repository.setRating("r1", 4) }
}

@Test
fun `skipping the rating keeps the stars and still records cooking`() = runTest {
    viewModel.confirmCooked(stars = 0)
    coVerify { recipeHistoryDao.markCooked("r1", any(), any()) }
    coVerify(exactly = 0) { repository.setRating(any(), any()) }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.RecipeRatingTest" --tests "com.helga.android.RecipeRepositoryRatingTest" --tests "com.helga.android.RecipeCookViewModelTest"`
Expected: Kompilierfehler, u. a. `Unresolved reference 'nextRating'.` und `Unresolved reference 'setRating'.`

- [ ] **Step 3: `nextRating`, `setRating`, `confirmCooked(stars)`, `rate` schreiben** wie im Interfaces-Block. Mit dem `recipeFeedbackDao`-Parameter des `RecipeCookViewModel` gehen auch die Imports `RecipeFeedbackDao` und `RecipeFeedbackEntity` weg (Hilt löst den Konstruktor selbst auf). KDoc an `confirmCooked`: „[stars]: 1–5 setzt die Bewertung (rezepte A11), 0 = übersprungen, die Bewertung bleibt."

- [ ] **Step 4: Grün sehen**

Run: der Befehl aus Step 2
Expected: `BUILD SUCCESSFUL`, 7 Tests

- [ ] **Step 5: Strings** — `recipe_rating_derived_hint` löschen; neu: `recipe_rating_none` = „Noch nicht bewertet" und

```xml
<plurals name="recipe_rating_stars">
    <item quantity="one">%d Stern</item>
    <item quantity="other">%d Sterne</item>
</plurals>
```

- [ ] **Step 6: Sternezeile und Rezeptdetail** — `StarRatingRow` wie im Interfaces-Block in `RecipeRating.kt`. Im Detail ist `RatingSection(rating: Int, onRate: (Int) -> Unit)` **immer** zu sehen, die Bedingung `if (recipe.rating > 0)` fällt weg. Aufruf: `RatingSection(rating = recipe.rating, onRate = viewModel::rate)`. Inhalt: `StarRatingRow`, darunter nur bei `rating == 0` der Text `recipe_rating_none` (`bodySmall`, `onSurfaceVariant`). Der KDoc zu A6 („Rein lesend …") wird ersetzt durch „Sterne von Hand setzen (rezepte A11); ein Tipp auf den gesetzten Stern nimmt die Bewertung zurück." Nicht mehr gebrauchte Imports entfernen.

- [ ] **Step 7: Dialog „Wie war's?"** — Signatur `CookRatingDialog(currentRating: Int, onRate: (Int) -> Unit, onSkip: () -> Unit)`. Der `text`-Bereich wird `StarRatingRow(rating = currentRating, onRate = onRate)`, zentriert in einer `Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center)`. „Überspringen" und `onDismissRequest = onSkip` bleiben. Im Screen wird `finish` zu `fun finish(stars: Int) { viewModel.confirmCooked(stars); onBack() }` und der Aufruf zu `CookRatingDialog(currentRating = uiState.recipe?.rating ?: 0, onRate = { finish(it) }, onSkip = { finish(0) })`. Den KDoc des Dialogs auf A11 umschreiben, die Daumen-Imports entfernen.

- [ ] **Step 8: Ganze Testsuite und Lint**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug`
Expected: `BUILD SUCCESSFUL`, 182 Tests (175 + 7); `grep -c "RecipeRating.kt\|RecipeCookScreen.kt\|recipe_rating" app/build/reports/lint-results-debug.txt` → `0`; `grep -c "RecipeDetailScreen.kt" app/build/reports/lint-results-debug.txt` → `4` (die vorhandenen `DefaultLocale`-Warnungen der Nährwerte)

- [ ] **Step 9: Commit**

```bash
git add app/src/main app/src/test
git commit -m "Rezepte A11: Sterne von Hand im Rezeptdetail und nach dem Kochen"
```

---

### Task 2: Wochenplan ohne Daumen — der Planer rankt nach Sternen

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanPlanner.kt:134-138` (`PlanScoring`), `:227-230` (`score`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt` (Konstruktor, `feedbackForSelectedDay`, `setFeedback`, `planScoring`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt` (`feedbackMap` sammeln und weiterreichen, `DayCard`-Parameter `feedbackMap`/`onFeedback`, `RecipeItemRow`-Parameter `liked`/`onThumbUp`/`onThumbDown` und die zwei Daumen-Knöpfe)
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/RecipeRepository.kt` (`recalculateRating`, Parameter `recipeFeedbackDao`, Import `roundToInt`)
- Test: `app/src/test/kotlin/com/helga/android/WeekplanPlannerTest.kt`; anpassen: `WeekplanViewModelWeekTest.kt`, `WeekplanViewModelBalanceTest.kt`, `RecipeRepositoryRatingTest.kt`

**Interfaces:**
- Consumes: `RecipeEntity.rating` (wie Task 1 es setzt).
- Produces:
  - `data class PlanScoring(val organicIds: Set<String> = emptySet())`. `score(recipe, scoring)` = `(recipe.rating.takeIf { it in 1..5 } ?: 3) - 3`, dazu +2 für Favoriten und +1 für Bio. KDoc: „Vorlieben fürs Ranking: Sterne (unbewertet = 3, also −2 … +2), Favorit (+2), Bio-Tag (+1)."
  - `WeekplanViewModel` ohne die Konstruktor-Parameter `recipeRepository` und `recipeFeedbackDao`, ohne `feedbackForSelectedDay` und ohne `setFeedback`.
  - `RecipeRepository(recipeDao, shoppingRepository)` ohne `recalculateRating`.

- [ ] **Step 1: Failing Tests** — in `WeekplanPlannerTest` bekommt der Helfer einen Parameter: `recipe(id, protein = "", effort = "", favorite = 0, rating = 0)`, der `rating = rating` an `RecipeEntity` weiterreicht. Der Test `feedback and organic scoring rank recipes before the random pick` wird ersetzt durch:

```kotlin
@Test
fun `stars and organic scoring rank recipes before the random pick`() {
    val pool = pool("o", "", 5).map { if (it.id == "o4") it.copy(rating = 5) else it }
    val scoring = PlanScoring(organicIds = setOf("o5"))
    repeat(10) { seed ->
        val plan = planWeek(week.take(1), pool, emptyList(), openRules, scoring, Random(seed))
        assertTrue(plan.single().recipeId in setOf("o4", "o5"))
    }
}

@Test
fun `more stars rank first`() {
    val pool = listOf(recipe("five", rating = 5), recipe("four", rating = 4), recipe("u"),
        recipe("two", rating = 2), recipe("one", rating = 1))
    repeat(20) { seed ->
        val plan = planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed))
        assertTrue(plan.single().recipeId in setOf("five", "four"))
    }
}

@Test
fun `unrated recipes count as three stars`() {
    val pool = listOf(recipe("two", rating = 2), recipe("u"), recipe("one", rating = 1))
    repeat(20) { seed ->
        val plan = planWeek(week.take(1), pool, emptyList(), openRules, PlanScoring(), Random(seed))
        assertEquals("u", plan.single().recipeId)
    }
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanPlannerTest"`
Expected: `FAILED` bei den drei Tests oben (`AssertionError`), die übrigen 20 bestehen

- [ ] **Step 3: Planer umstellen** — `PlanScoring` und `score` wie im Interfaces-Block. `planScoring(c)` im ViewModel liefert nur noch `PlanScoring(organicIds = …)` wie bisher.

- [ ] **Step 4: Daumen ausbauen** — im ViewModel `setFeedback`, `feedbackForSelectedDay` und die zwei Konstruktor-Parameter entfernen, dazu die Imports `RecipeFeedbackDao`, `RecipeFeedbackEntity` und `RecipeRepository`. In `WeekplanScreen` die Daumen-Knöpfe und ihre Parameter entfernen (Liste unter **Files**); das `FlowRow` in `RecipeItemRow` enthält danach nur noch `RecipePlanActions`. Im Repository `recalculateRating` und `recipeFeedbackDao` entfernen. In den drei Testdateien die Argumente `recipeRepository = …`, `recipeFeedbackDao = …` (ViewModel) und `recipeFeedbackDao = …` (Repository) streichen.

- [ ] **Step 5: Grün sehen, keine Reste**

Run: `./gradlew :app:testDebugUnitTest` und `grep -rn "recalculateRating\|feedbackScores\|feedbackForSelectedDay\|onThumb" app/src`
Expected: `BUILD SUCCESSFUL`, 184 Tests; `grep` findet nichts

- [ ] **Step 6: Commit**

```bash
git add app/src/main app/src/test
git commit -m "Rezepte A11: Daumen im Wochenplan entfernt, Planer rankt nach Sternen"
```

---

### Task 3: Wochenplan — Tage einzeln auf- und zuklappen

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanViewModel.kt` (`_selectedDayId`, `selectedDayId`, `selectDay`, `weekplanRecipes`, `weekplanExtras`, `nextWeek`/`prevWeek`/`goToCurrentWeek`, `detachDay`, `deleteDay`)
- Modify: `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt` (Sammeln der Zustände ab `:135`, Aufruf `DayCard` `:376-420`, `DayCard` `:460-800`, `DayPreviewRecipeRow` löschen)
- Modify: `app/src/main/kotlin/com/helga/android/data/repository/WeekplanRepository.kt:33-37`, `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt:25-26,31-32` (Einzeltag-Abfragen, die nach diesem Task niemand mehr aufruft)
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/kotlin/com/helga/android/WeekplanViewModelWeekTest.kt`

**Interfaces:**
- Consumes: `WeekplanViewModel.weekRecipes: StateFlow<Map<String, List<WeekplanRecipeEntity>>>` und `weekExtras: StateFlow<Map<String, List<WeekplanExtraEntity>>>` (vorhanden, live aus Room, je Tag nach `position` sortiert).
- Produces:
  - `val expandedDayIds: StateFlow<Set<String>>` (privat `MutableStateFlow(emptySet())`).
  - `fun toggleDay(id: String)`: fügt die Id hinzu oder entfernt sie.
  - `nextWeek`, `prevWeek` und `goToCurrentWeek` setzen die Menge auf `emptySet()`. `detachDay(day)` und `deleteDay(dayId)` entfernen die Id aus der Menge.
  - `selectedDayId`, `selectDay`, `weekplanRecipes` und `weekplanExtras` entfallen, ebenso `WeekplanRepository.observeRecipesForDay`/`observeExtrasForDay` und die gleichnamigen DAO-Abfragen, falls `grep` danach keinen Aufrufer mehr findet.

- [ ] **Step 1: Failing Tests** — in `WeekplanViewModelWeekTest` ans Ende:

```kotlin
@Test
fun `days open and close independently and a week change closes all`() = runTest {
    viewModel.expandedDayIds.test {
        assertEquals(emptySet<String>(), awaitItem())
        viewModel.toggleDay("o1")
        assertEquals(setOf("o1"), awaitItem())
        viewModel.toggleDay("o3")
        assertEquals(setOf("o1", "o3"), awaitItem())
        viewModel.toggleDay("o1")
        assertEquals(setOf("o3"), awaitItem())
        viewModel.nextWeek()
        assertEquals(emptySet<String>(), awaitItem())
    }
}

@Test
fun `detaching or deleting an open day closes it`() = runTest {
    viewModel.toggleDay("o5")
    viewModel.toggleDay("o6")
    viewModel.detachDay(own[5])
    viewModel.deleteDay("o6")
    assertEquals(emptySet<String>(), viewModel.expandedDayIds.value)
}
```

- [ ] **Step 2: Scheitern sehen**

Run: `./gradlew :app:testDebugUnitTest --tests "com.helga.android.WeekplanViewModelWeekTest"`
Expected: Kompilierfehler `Unresolved reference 'expandedDayIds'.`

- [ ] **Step 3: ViewModel umstellen** wie im Interfaces-Block. KDoc an `expandedDayIds`: „Aufgeklappte Tage (wochenplan A20): beliebig viele; Start und Wochenwechsel = alle zu." Der Screen kompiliert erst nach Step 5 wieder; der Testlauf baut ihn mit, darum kommt „Grün sehen" erst in Step 6.

- [ ] **Step 4: Strings** — `weekplan_day_expand` = „Tag aufklappen", `weekplan_day_collapse` = „Tag zuklappen", `weekplan_day_nothing_planned` = „Noch nichts geplant".

- [ ] **Step 5: Tageskarte** — im Screen: `val expandedDayIds by viewModel.expandedDayIds.collectAsStateWithLifecycle()`; die Zustände `weekplanRecipes`, `weekplanExtras` und `selectedDayId` werden nicht mehr gesammelt. `DayCard` bekommt `isExpanded = day.id in expandedDayIds`, `weekplanRecipes = weekRecipes[day.id] ?: emptyList()`, `weekplanExtras = weekExtras[day.id] ?: emptyList()` und `onToggle = { viewModel.toggleDay(day.id) }` statt `isSelected`/`onSelect`. In `DayCard`:
  - Die `Card` ist nicht mehr klickbar (kein `onClick`). Die Farbe `secondaryContainer` gilt jetzt für `isExpanded`.
  - Die Kopfzeile (äußere `Row`) bekommt `Modifier.clickable(onClickLabel = stringResource(if (isExpanded) R.string.weekplan_day_collapse else R.string.weekplan_day_expand), onClick = onToggle)`. Ganz rechts steht `Icon(if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)` — dekorativ, weil die Zeile das Klick-Label trägt. Die Knöpfe ⚡ 👥 🚫 🛒 erscheinen wie bisher nur im offenen Zustand.
  - Offen: der bisherige `isSelected`-Zweig unverändert (Rezepte mit Schloss/Tausch/Verschieben/Entfernen, Extras, Notiz, Marken, „+ Rezept"). Die Notiz speichert weiter beim Zuklappen über das vorhandene `DisposableEffect`.
  - Zugeklappt: statt der Vorschau mit Bildern höchstens eine Textzeile mit 6 dp Abstand nach oben. Bei Rezepten sind das die Namen (`recipe?.name?.ifBlank { recipe.slug } ?: entry.recipeId`), verbunden mit `" · "`, `bodyMedium`, `maxLines = 2`, `overflow = TextOverflow.Ellipsis`. Ohne Rezepte und mit `day.isSkipped == 0` steht dort `weekplan_day_nothing_planned` (`bodySmall`, `onSurfaceVariant`). An einem „Kein Kochen"-Tag ohne Rezepte bleibt die Zeile leer. Extras und Notiz erscheinen nur im offenen Tag.
  - `DayPreviewRecipeRow` löschen. `RecipePlanActions` bleibt in `RecipeItemRow`.

- [ ] **Step 6: Grün sehen**

Run: der Befehl aus Step 2
Expected: `BUILD SUCCESSFUL`, 5 Tests

- [ ] **Step 7: Ganze Suite, Lint, keine Reste**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug` und `grep -rn "selectDay\|selectedDayId\|DayPreviewRecipeRow\|viewModel.weekplanRecipes\|viewModel.weekplanExtras\|observeRecipesForDay(\|observeExtrasForDay(" app/src/main`
Expected: `BUILD SUCCESSFUL`, 186 Tests; `grep -c "ui/weekplan/" app/build/reports/lint-results-debug.txt` → `0`; der zweite `grep` findet nichts

- [ ] **Step 8: Commit**

```bash
git add app/src/main app/src/test
git commit -m "Wochenplan A20: Tage einzeln auf- und zuklappen, zugeklappt nur Kopfzeile und Rezeptnamen"
```

---

### Task 4: „Heute kochen"-Karte über der Rezeptliste entfernen

**Files:**
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeListScreen.kt:87` (Parameter `onCookClick`), `:99` (`todayRecipe`), `:217-246` (Karte)
- Modify: `app/src/main/kotlin/com/helga/android/ui/recipes/RecipeListViewModel.kt:37` (Parameter `weekplanDao`), `:91-100` (`todayDate`, `TodayRecipe`, `todayRecipe`) samt Imports, die danach niemand mehr braucht (`WeekplanDao`, `java.time.*`)
- Modify: `app/src/main/kotlin/com/helga/android/HelgaNavGraph.kt:169` (Argument `onCookClick`)
- Modify: `app/src/main/res/values/strings.xml:36` (`recipes_today_cook`)

**Interfaces:**
- Consumes: —
- Produces: `RecipeListScreen` ohne `onCookClick`; `RecipeListViewModel` ohne `todayRecipe` und ohne den Konstruktor-Parameter `weekplanDao`. `WeekplanDao.observeTodayRecipeId` bleibt, weil `TodayRecipeWidget` es nutzt.

- [ ] **Step 1: Ausbauen** — die Stellen unter **Files** entfernen. Es gibt keinen Test, der „nicht mehr da" sinnvoll prüft: das Wegnehmen belegen der Bau und der `grep` in Step 2.

- [ ] **Step 2: Bauen, Suite, keine Reste**

Run: `./gradlew :app:testDebugUnitTest :app:lintDebug` und `grep -rn "todayRecipe\|TodayRecipe(\|recipes_today_cook\|onCookClick" app/src/main`
Expected: `BUILD SUCCESSFUL`, 186 Tests; `grep -c "ui/recipes/RecipeList" app/build/reports/lint-results-debug.txt` → `0`; der zweite `grep` findet nichts (`TodayRecipeWidget` und `observeTodayRecipeId` passen nicht auf das Muster)

- [ ] **Step 3: Commit**

```bash
git add app/src/main
git commit -m "Rezepte A12: Karte „Heute kochen\" über der Rezeptliste entfernt"
```

---

### Task 5: App-Symbol „Kochtopf mit Dampf" (Handy + Uhr), Gerätetest, Doku

Die drei Vektor-Dateien wurden vorab im Probebau geprüft (`:app:assembleDebug`, `:wear:assembleDebug`, Lint ohne Symbol-Warnung). Außerdem wurden sie als Bild gerendert und mit dem gewählten Entwurf verglichen. Hier also genau so übernehmen.

**Files:**
- Modify (Inhalt ersetzen): `app/src/main/res/drawable/ic_launcher_background.xml`, `app/src/main/res/drawable/ic_launcher_foreground.xml`
- Create: `app/src/main/res/drawable/ic_launcher_monochrome.xml`
- Modify: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml`
- Modify: `app/src/main/AndroidManifest.xml:20`
- Dieselben sechs Dateien unter `wear/src/main/…` (Manifest-Zeile `:12`)
- Modify: `.claude/features/rezepte/plan.md`, `.claude/features/wochenplan/plan.md`, `.claude/features/plattform/plan.md`, `.claude/features/README.md`, `.claude/features/ROADMAP.md`

**Interfaces:**
- Consumes: —
- Produces: `@drawable/ic_launcher_monochrome`; `android:roundIcon="@mipmap/ic_launcher_round"` in beiden Manifesten, direkt unter `android:icon`. Das behebt die Lint-Warnung `UnusedResources` für `ic_launcher_round`.

- [ ] **Step 1: Hintergrund** — `ic_launcher_background.xml` (die alte `<shape>` fliegt raus):

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- App-Symbol (plattform A6): grüner Verlauf von oben links nach unten rechts -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="0"
                android:startY="0"
                android:endX="108"
                android:endY="108">
                <item android:offset="0" android:color="#FF43A047" />
                <item android:offset="1" android:color="#FF1B5E20" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
```

- [ ] **Step 2: Vordergrund** — `ic_launcher_foreground.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- App-Symbol (plattform A6): Kochtopf mit Dampf, auf 88 % verkleinert, damit Griffe und Dampf in der 66-dp-Schutzzone liegen -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:pivotX="54"
        android:pivotY="54"
        android:scaleX="0.88"
        android:scaleY="0.88">
        <!-- Schatten -->
        <path
            android:fillColor="#590E3B12"
            android:pathData="M30,80 a24,2.6 0 1,0 48,0 a24,2.6 0 1,0 -48,0 Z" />
        <!-- Dampf -->
        <path
            android:pathData="M44,42 C40,37 48,34 44,29 M54,42 C50,36 58,33 54,26 M64,42 C60,37 68,34 64,29"
            android:strokeColor="#EBFFFFFF"
            android:strokeLineCap="round"
            android:strokeWidth="3.4" />
        <!-- Topf, Deckel, Griffe -->
        <path
            android:fillColor="#FFFFFFFF"
            android:pathData="M31,52 H77 V68 A10,10 0 0 1 67,78 H41 A10,10 0 0 1 31,68 Z M30,47 H78 A3,3 0 0 1 78,53 H30 A3,3 0 0 1 30,47 Z M24,56 H31 V61 H24 A2.5,2.5 0 0 1 24,56 Z M77,56 H84 A2.5,2.5 0 0 1 84,61 H77 Z" />
        <!-- Streifen -->
        <path
            android:fillColor="#FFFF8F00"
            android:pathData="M31,58 H77 V63 H31 Z" />
    </group>
</vector>
```

- [ ] **Step 3: Einfarbige Ebene** — `ic_launcher_monochrome.xml`; derselbe Topf, der Streifen ist hier eine Lücke:

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- App-Symbol (plattform A6): einfarbige Ebene für Themen-Symbole (Android 13+); der Streifen ist eine Lücke -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:pivotX="54"
        android:pivotY="54"
        android:scaleX="0.88"
        android:scaleY="0.88">
        <path
            android:pathData="M44,42 C40,37 48,34 44,29 M54,42 C50,36 58,33 54,26 M64,42 C60,37 68,34 64,29"
            android:strokeColor="#FF000000"
            android:strokeLineCap="round"
            android:strokeWidth="3.4" />
        <path
            android:fillColor="#FF000000"
            android:pathData="M31,52 H77 V57 H31 Z M31,64 H77 V68 A10,10 0 0 1 67,78 H41 A10,10 0 0 1 31,68 Z M30,47 H78 A3,3 0 0 1 78,53 H30 A3,3 0 0 1 30,47 Z M24,56 H31 V61 H24 A2.5,2.5 0 0 1 24,56 Z M77,56 H84 A2.5,2.5 0 0 1 84,61 H77 Z" />
    </group>
</vector>
```

- [ ] **Step 4: Adaptive Symbole und Manifeste** — `ic_launcher.xml` und `ic_launcher_round.xml` bekommen nach `<foreground …/>` die Zeile `<monochrome android:drawable="@drawable/ic_launcher_monochrome" />`; `roundIcon` wie im Interfaces-Block. Danach die sechs Dateien (drei Drawables, zwei Mipmaps, Manifest-Zeile) für `wear/` genauso.

- [ ] **Step 5: Bauen, Tests, Lint**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug :wear:assembleDebug :app:lintDebug :wear:lintDebug`
Expected: `BUILD SUCCESSFUL`, 186 Tests; `grep -c "MonochromeLauncherIcon\|ic_launcher" app/build/reports/lint-results-debug.txt wear/build/reports/lint-results-debug.txt` → je `0`

- [ ] **Step 6: Auf dem Gerät prüfen** (Emulator oder Handy, Server-URL eingerichtet)
  1. Startbildschirm: Topf mit Dampf auf Grün. Mit „Designfarben"/Themen-Symbolen (Android 13+) erscheint die einfarbige Variante, der Streifen als Lücke.
  2. Rezeptdetail eines Rezepts mit alten 4 Sternen: 4 Sterne sind gefüllt. Tipp auf 2 → 2; Tipp auf 2 → „Noch nicht bewertet"; Tipp auf 5 → 5. In der Rezeptliste stehen die kleinen Sterne entsprechend, die Sortierung „Bewertung" folgt. TalkBack liest „5 Sterne, ausgewählt".
  3. Kochansicht → „Fertig": „Wie war's?" zeigt die aktuellen Sterne. Tipp auf 3 schließt und setzt 3. Ein zweiter Durchlauf mit Tipp auf 3 lässt 3 stehen. „Überspringen" ändert nichts.
  4. Rezepte-Reiter: über der Liste steht keine „Heute kochen"-Karte mehr, auch wenn heute ein Rezept geplant ist. Die tägliche Push-Erinnerung kommt weiter, sofern sie eingeschaltet ist.
  5. Wochenplan: alle Tage sind zu und zeigen Kopfzeile + Rezeptnamen, ein leerer Tag „Noch nichts geplant". Zwei Tage aufklappen: beide offen, ohne 👍/👎, mit Schloss/Tausch/Verschieben. Kopfzeile erneut antippen: der Tag geht zu. Ein Tipp in das Notizfeld schließt nicht. Notiz tippen, dann zuklappen: die Notiz bleibt gespeichert. In die nächste Woche blättern und zurück: alles zu.
  6. Uhr (falls zur Hand): dasselbe Symbol in der App-Liste.

- [ ] **Step 7: Doku** — die Status-Köpfe und Index-Zeilen unten erhalten jeweils das Tagesdatum.
  - `rezepte/plan.md`: A11 und A12 auf `- [x]` mit einer „**umgesetzt:**"-Zusammenfassung (Dateien je Task, Testnamen); Status-Kopf auf „**Aufgaben:** 0 offen (12 erledigt)".
  - `wochenplan/plan.md`: A20 auf `- [x]`; Status-Kopf auf „**Aufgaben:** 0 offen (18 erledigt; …)". Beim A19-Eintrag vermerken, dass der Verschiebe-Knopf seit A20 nur noch im offenen Tag steht.
  - `plattform/plan.md`: A6 auf `- [x]`, „0 offen (6 erledigt)". In der Ist-Analyse den Absatz „App-Symbol" auf den neuen Stand bringen.
  - `README.md`: Zeilen Rezepte „0 offen (12 erledigt)", Wochenplan „0 offen (18 erledigt)", Plattform „0 offen (6 erledigt)".
  - `ROADMAP.md`: die vier Punkte des Nachtrags 2026-12-06 von ⬜ auf ✅.

- [ ] **Step 8: Commit**

```bash
git add app/src/main wear/src/main .claude/features
git commit -m "Plattform A6: App-Symbol Kochtopf mit Dampf für Handy und Uhr; Doku A11, A12, A20, A6"
```
