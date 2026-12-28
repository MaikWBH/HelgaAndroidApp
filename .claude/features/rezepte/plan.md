# Feature: Rezepte

> **Status:** Interview erledigt · Sterne-Interview erledigt (5/5) · Fragerunde 2026-12-11 erledigt (6/6) · **Aufgaben:** 0 offen (17 erledigt) · **Stand:** 2026-12-11 · **Priorität:** ⭐⭐⭐

Zweiter Bottom-Nav-Tab. Datenbasis für Wochenplan und Einkaufsliste.

## Umfang

| Ebene | Dateien |
|-------|---------|
| UI | `app/src/main/kotlin/com/helga/android/ui/recipes/` — `RecipeListScreen.kt`, `RecipeDetailScreen.kt`, `RecipeFormScreen.kt`, `RecipeCookScreen.kt`, `UrlImportScreen.kt` je mit ViewModel |
| Room | `app/src/main/kotlin/com/helga/android/data/local/entity/RecipeEntity.kt`, `IngredientEntity.kt`, `InstructionEntity.kt`, `TagEntity.kt`, `CategoryEntity.kt`, `RecipeHistoryEntity.kt`, `RecipeFeedbackEntity.kt` |
| DAO | `app/src/main/kotlin/com/helga/android/data/local/dao/RecipeDao.kt`, `RecipeHistoryDao.kt`, `RecipeFeedbackDao.kt` |
| Repository | `app/src/main/kotlin/com/helga/android/data/repository/RecipeRepository.kt` |
| Hilfsklassen | `app/src/main/kotlin/com/helga/android/data/util/IngredientLineParser.kt`, `app/src/main/kotlin/com/helga/android/data/model/RecipeNutrition.kt` |
| Server | `/api/ai/import-url` in `server/app/main.py`, Parsing in `server/app/ingredient_parser.py` |

## Ist-Analyse

- **Liste** (`RecipeListViewModel`): Freitextsuche (`setSearchQuery`), Favoritenfilter
  (`toggleFavoritesFilter`), Tag-Filter (`selectTag`, `toggleTag`, `clearTags`,
  `TagFilterDialog`), Sortierung (`setSortOrder`), KI-Massenklassifikation (`classifyBatch`,
  `BulkClassifyDialog`). Die frühere Karte „Heute kochen" über der Liste ist seit A12
  entfernt.
  Das Suchfeld ist ein sichtbares `OutlinedTextField` über der `FilterBar`
  (`RecipeListScreen.kt:189`) — nicht versteckt. Gefiltert wird allerdings **im Speicher** über
  die bereits geladene Gesamtliste und nur auf `name` und `description`
  (`RecipeListViewModel.kt:69-74`), nicht per Room-Query und ohne Zutaten oder Tags.
- **Detail** (`RecipeDetailViewModel`, 382 Zeilen): Portionsskalierung (`setServings`,
  `parseServings`), Favoriten-Toggle, Bewertung (`setRating`), persönliche Notizen
  (`savePersonalNotes`), Teilen (`shareRecipe`), Löschen, KI-Klassifikation (`classify`),
  Nährwerte per KI oder manuell (`calculateNutritionWithAi`, `saveManualNutrition`),
  Ein-Tipp-Export zur Standardliste (`addToDefaultShoppingList`) und gezielter Export
  (`exportToShoppingList`), Eintragen in einen Wochenplantag inklusive Wochennavigation
  (`addToWeekplanDay`, `nextWeek`, `prevWeek`, `goToCurrentWeek`).
- **Formular** (`RecipeFormScreen`): Anlegen und Bearbeiten, dynamische Zutaten- und
  Schrittlisten, Bildauswahl, clientseitige UUID.
- **Kochansicht** (`RecipeCookViewModel`): Zutaten und Schritte abhakbar (`toggleIngredient`,
  `toggleStep`), Portionsskalierung, Kochbestätigung schreibt in die Historie (`confirmCooked`),
  Fokusansicht mit Wischnavigation. Der Bildschirm bleibt beim Kochen an
  (`RecipeCookScreen.kt:178-179`, `view.keepScreenOn = true` mit Rücksetzung in `onDispose`).
  Timer werden per `TIMER_REGEX` aus dem Schritttext erkannt (`RecipeCookScreen.kt:77-79`,
  erfasst Stunden/Std/Minuten/Min/min/Sekunden/Sek). **Es läuft genau ein Timer gleichzeitig**
  (`activeTimer` ist ein einzelner nullable State, Zeile 150) und er ist an die Kochansicht
  gebunden: die Zähllogik steckt in einem `LaunchedEffect` (Zeile 155-160), das beim Verlassen
  des Screens abgebrochen wird. Keine Benachrichtigung, kein Weiterlaufen im Hintergrund.
- **Portionsskalierung** ist reiner UI-Zustand in `RecipeDetailViewModel`/`RecipeCookViewModel`
  und wird nicht persistiert — beim erneuten Öffnen stehen wieder die Originalportionen.
- **URL-Import** (`UrlImportScreen`): Import über den Server, dazu lokaler JSON-LD-Parser
  (`app/src/main/kotlin/com/helga/android/ui/ai/RecipeJsonLdParser.kt`); Android-Share-Target
  nimmt URLs aus dem Browser entgegen.
- **Historie und Feedback:** `RecipeHistoryEntity` protokolliert, was wann gekocht wurde;
  `RecipeFeedbackEntity` hielt die Daumen je Kochvorgang; seit A11 (2026-12-07) wird sie nicht
  mehr beschrieben, bleibt aber in Room und Sync. Die Bewertung ist `RecipeEntity.rating`
  (Sterne von Hand), sie speist Sortierung und Wochenplaner.

Damit ist der gesamte Umfang der archivierten Phasen 15, 16 und 19 aus
[`improvement_plan.md`](../../archiv/improvement_plan.md) umgesetzt.

## Bekannte Lücken

### Bugs

**URL-Import scheitert an einem Default-Parameter.** `server/app/ai.py:270` ruft
`scrape_html(resp.text, org_url=req.url)`. Die Signatur der Bibliothek lautet
`scrape_html(html, org_url, *, online=False, supported_only=None, wild_mode=None, best_image=None)`
— `supported_only` ist per Default aktiv. Für jede Seite, die nicht in der gepflegten Liste von
`recipe-scrapers` steht, fliegt damit `WebsiteNotImplementedError`, obwohl die Bibliothek mit
`supported_only=False` auf generisches schema.org-/JSON-LD-Parsing zurückfallen könnte (dann
`NoSchemaFoundInWildMode`, falls wirklich nichts vorhanden ist). Das erklärt „scheitert häufig"
unabhängig von der konkreten Seite. `wild_mode` ist der veraltete Aliasname und soll nicht
verwendet werden. Verstärkend: `resp.raise_for_status()` (`ai.py:269`) lässt jede 403 aus
Bot-Schutz hart durchschlagen, und clientseitig zeigt `UrlImportViewModel.kt:61-62` rohes
`e.message` — bei einem Server-500 also „HTTP 500" ohne Handlungshinweis. Siehe Backlog A10.

**Benachrichtigungen kommen auf keinem modernen Gerät an.** `POST_NOTIFICATIONS` fehlt im
Manifest (`app/src/main/AndroidManifest.xml:5-8` listet nur `INTERNET`, `ACCESS_NETWORK_STATE`,
`WAKE_LOCK`, `CAMERA`) und wird nirgends zur Laufzeit angefragt. Bei `targetSdk = 35` verwirft
Android 13+ jede Zustellung still. Das blockiert den gewünschten Timer mit Benachrichtigung
(A8). Aufgabe und volle Analyse in [plattform/plan.md](../plattform/plan.md) A4.

**Rotationsbug betrifft auch die Kochansicht.** Aus dem Einkaufslisten-Interview: Eine
Bildschirmdrehung während des Kochens (`RecipeCookScreen`) wirft unvermittelt zurück in die
Einkaufsliste. Behoben in [einkaufsliste/plan.md](../einkaufsliste/plan.md) A4 (Commit
`f223441`) — beim nächsten Gerätetest mitprüfen.

### Funktion & UX
- Suche greift nur auf Name und Beschreibung, nicht auf Zutaten und Tags — der im Interview
  genannte Hauptzugriff („Reis, Nudeln, vegetarisch"). Siehe A5.
- Bewertung existiert an zwei Orten (Sterne am Rezept, Daumen je Kochtermin) ohne erkennbare
  Rollenteilung — laut Interview verwirrend. Siehe A6, seit 2026-12-06 neu entschieden in A11:
  Sterne werden von Hand gesetzt, die Daumen entfallen.
- Über der Rezeptliste steht eine Karte „🍳 Heute kochen: …" (`RecipeListScreen.kt:217-246`,
  `RecipeListViewModel.todayRecipe`) — laut Sterne-Interview unerwünscht. Siehe A12.
- Kochansicht zwingt zum Wechsel zwischen Zutaten- und Schritt-Tab. Siehe A7.
- Portionsskalierung wird nicht gemerkt. Siehe A9.

### Code-Qualität
- `!!`-Zugriffe: `RecipeCookScreen.kt:165,166,170` auf `activeTimer`,
  `RecipeListScreen.kt:220,240` auf `todayRecipe` — fünf der zehn Projektfälle liegen hier.
- `items()` ohne `key`: `RecipeListScreen.kt:504` (allTags), `:569` (unclassifiedRecipes).
- `RecipeDetailViewModel.kt` bündelt mit 382 Zeilen Rezeptdetails, Nährwerte, Einkaufsliste und
  Wochenplannavigation. Kandidat für Aufteilung.

### Tests
Keine. `IngredientLineParser` und `RecipeJsonLdParser` sind reine Logik und ohne Emulator
testbar — die Schrittparsing-Regeln des Timers ebenso.

### Sync
`recipes`, `ingredients`, `instructions`, `tags`, `recipeTags`, `recipeCategories`,
`availableTags` laufen über `SyncDao`. `recipeHistory` und `recipeFeedback` werden in
`SyncEngine` abweichend über die eigenen DAOs (`RecipeHistoryDao`, `RecipeFeedbackDao`)
behandelt statt über `SyncDao` — funktioniert, bricht aber das Muster aus
[sync-patterns](../../guidelines/sync-patterns.md). Vereinheitlichen oder bewusst dokumentieren.

**Gefunden am 2026-12-09:** Favorit (`isFavorite`) und persönliche Notizen (`personalNotes`)
werden nicht gesynct und gehen auf einem Gerät verloren, sobald dort eine neuere Server-Version
des Rezepts ankommt (z. B. nach einer Bewertung auf dem anderen Handy). Behebung und Sync beider
Felder in [sync](../sync/plan.md) A9.
**Behoben am 2026-12-09** ([sync](../sync/plan.md) A9): Beide Felder werden gesynct, ein Abgleich
überschreibt sie nicht mehr. Beim ersten Sync nach dem Update werden die Werte beider Geräte
zusammengeführt.

### Befunde 2026-12-11 (Ideen 22, 23 und Rezeptsuche)

- **„Gekocht“ kennt die App nur aus der Kochansicht.** `recipe_history.cooked = 1` entsteht nur mit
  „Fertig“ (`RecipeCookViewModel.confirmCooked`). Der Wochenplan schreibt beim Planen zusätzlich
  Einträge mit `cooked = 0` (`WeekplanViewModel.recordHistory`), die nach Tauschen oder „Rückgängig“
  stehen bleiben (offen aus dem A17-Review in [wochenplan](../wochenplan/plan.md)). Für „Zuletzt
  gekocht“ taugen sie deshalb nicht; verlässlich ist der Wochenplan selbst (`weekplan_days` +
  `weekplan_recipes`, beide mit `deleted`, Tage mit `isSkipped`).
- **Die Einordnung nach dem Import geht vermutlich verloren** (behoben 2026-12-11: `RecipeClassifier` läuft in eigenem Coroutine-Bereich). `UrlImportViewModel.save()` startet
  `classifyRecipeAsync()` im `viewModelScope` und schließt direkt danach den Bildschirm (`onSuccess` →
  `popBackStack`). Die Anfrage an `/api/ai/classify` wird damit in der Regel abgebrochen, bevor sie
  zurückkommt; das Rezept bleibt ohne Kategorie. Aus dem Code gelesen, nicht am Gerät gemessen.
  Außerdem setzt `save()` `mealSlot = "other"` fest und ignoriert `ImportedRecipeDto.mealSlot`.
- **Bilder für die KI** baut nur `ReceiptRepository.encodeJpegBase64` (privat, 2000 px, Qualität 90).
  Das Vision-Modell bekommt pro Aufruf genau ein Bild (`server/app/ai.py`, `_vision_once`).
- **Lesezeit der App** für jede Server-Antwort: 60 s (`di/NetworkModule.kt`); der Server wartet bis zu
  120 s auf das Vision-Modell.
- **Zu viele Tags.** Der Import per Adresse übernimmt bis zu 20 Stichwörter der Webseite als Tags
  (`server/app/ai.py`, `tags=raw_tags[:20]`). Der Tag-Dialog der Rezeptliste listet alle Tags
  (`TagFilterDialog`), die Rezeptauswahl im Wochenplan zeigt alle als Chip-Zeile (`PickerFilterBar`),
  das Rezeptdetail alle als Chips (`TagsSection`). `SELECT DISTINCT name` und `name IN (:tags)`
  unterscheiden Groß- und Kleinschreibung: „Pasta“ und „pasta“ erscheinen zweimal.
- **Die Kategorie liegt schon am Rezept:** `RecipeEntity.proteinType` mit `fleisch`, `fisch`,
  `vegetarisch`, `vegan` (`server/app/ai.py`, `CLASSIFY_VALUES`), gesetzt von der KI-Einordnung oder im
  Formular — dort als Freitextfeld „Protein-Typ“. Der Planer ordnet mit eigenen Synonymen
  (`WeekplanPlanner.proteinCategory`), die Statistik mit einem eigenen `when` (`StatsViewModel`).
- **Die Rezeptauswahl im Wochenplan** sucht nur in Name und Beschreibung, die Rezeptliste zusätzlich in
  Tags und Zutaten (A5).

## Offene Fragen

1. ~~Findest du ein Rezept über die Suche schnell genug, oder ist das Suchfeld zu versteckt?~~
   *Frage beim Stellen korrigiert: Das Suchfeld ist sichtbar (`RecipeListScreen.kt:189`), die
   Prämisse war falsch. Gefragt wurde stattdessen nach dem Suchumfang — siehe Frage 2.*

2. Wonach suchst du in der Praxis — Name, Zutat, Tag? Aktuell greift die Suche nur auf Name und
   Beschreibung.

   **Antwort:** Nach **Tag und Zutat**. Typischer Einstieg: „Rezepte aus Reis, Nudeln,
   vegetarisch oder ähnliches". Zusätzlich die Idee, so etwas mit der automatisierten
   Wochenplan-Erstellung zu verbinden — als Querverweis in
   [wochenplan/plan.md](../wochenplan/plan.md) vermerkt, dort zu entscheiden.

3. Die Bewertung existiert doppelt: Sterne am Rezept und Feedback je Kochvorgang. Ist das
   gewollt oder verwirrend?

   **Antwort:** Verwirrend — zusammenlegen. Auf Nachfrage präzisiert: **nur noch beim Kochen
   bewerten**, die Sterne am Rezept werden daraus automatisch berechnet und sind nur noch
   Anzeige, kein Eingabefeld. Ein Eingabeort, Bewertung bleibt aktuell.

4. ~~Kochansicht: Reicht die Fokusansicht, oder fehlt etwas (Bildschirm anlassen, …)?~~
   *„Bildschirm anlassen" existiert bereits (`RecipeCookScreen.kt:178-179`) — die Frage wurde
   ohne diese Option gestellt.*

   **Antwort:** **Zutaten und Schritt gleichzeitig** sehen; das ständige Wechseln zwischen den
   Tabs nervt. Konkreter Vorschlag: ein **zweigeteilter Landscape-Modus**.

5. Timer werden aus dem Schritttext erkannt. Wie zuverlässig trifft das, und sollen mehrere
   Timer parallel laufen können?

   **Antwort:** **Mehrere Timer parallel und mit Benachrichtigung**, die auch im Hintergrund
   weiterlaufen. Beim Kochen laufen mehrere Dinge gleichzeitig.

6. Beim URL-Import: Welche Seiten scheitern regelmäßig?

   **Antwort:** Scheitert häufig; konkrete Seiten wurden nicht genannt. Die Ursache ist aber
   generisch und im Code belegt (siehe „Bekannte Lücken → Bugs"): der Default
   `supported_only=True` in `scrape_html`. Für die Abnahme nach dem Fix wären zwei bis drei
   deiner Seiten hilfreich.

7. Sollen Rezepte in Sammlungen oder Kochbücher gruppierbar sein, oder reichen Tags?

   **Antwort:** **Tags reichen** — mit der verbesserten Tag-Suche aus Frage 2 braucht es keine
   zweite Gruppierungsebene.

8. Die Skalierung ist reiner UI-Zustand und wird nicht gespeichert. Soll eine geänderte
   Portionszahl beim nächsten Öffnen erhalten bleiben?

   **Antwort:** **Merken pro Rezept.** Wenn ein Rezept immer für 2 statt 4 gekocht wird, soll das
   dauerhaft so bleiben. (Keine globale Haushaltsgröße.)

### Sterne-Interview (2026-12-06)

**Ausgangswunsch:** „Das Bewertungs-Feature vereinfachen: jedes Rezept über Sterne manuell
bewerten können; die aktuellen Bewertungen bleiben stehen." Dazu: die „Heute kochen"-Hinweise
in der Rezeptauswahl entfernen. Zwei Runden per `AskUserQuestion`; App-Symbol und
Wochenplan-Tage aus demselben Wunsch stehen in [plattform](../plattform/plan.md) (Frage 18)
und [wochenplan](../wochenplan/plan.md) (Fragen 32–34).

9. Wo gibst du einem Rezept Sterne?

   **Antwort:** Im **Rezeptdetail** (fünf Sterne zum Antippen unter dem Bild) und **nach dem
   Kochen** (der Dialog „Wie war's?" zeigt Sterne statt Daumen). Nicht im Wochenplan.

10. Was passiert mit den Daumen (👍/👎) im Wochenplan und beim Kochen?

    **Antwort:** **Entfallen** — es gibt nur noch Sterne, und sie ändern sich nur, wenn du sie
    selbst setzt. Hebt Frage 3 und A6 auf.

11. Wie nutzt der Wochenplaner die Sterne?

    **Antwort:** **Mehr Sterne bevorzugen**; unbewertete Rezepte zählen wie 3 Sterne. Ersetzt
    die Bevorzugung über die Daumen-Summe.

12. Wie nimmst du eine Bewertung wieder weg?

    **Antwort:** **Denselben Stern erneut antippen** — das Rezept ist dann wieder unbewertet.
    Kein eigener Löschen-Knopf.

13. Welche „Heute kochen"-Hinweise fallen weg?

    **Antwort:** **Nur die Karte über der Rezeptliste.** Die tägliche Push-Erinnerung „Heute
    kochen 🍳" und ihr Schalter in den Einstellungen bleiben.

**Ohne Rückfrage entschieden** (Begründung unter „Entscheidungen"): vorhandene Sterne bleiben
unverändert, auch wenn sie aus Daumen errechnet wurden; die Tabelle `recipe_feedback` bleibt
samt Sync bestehen, wird aber nicht mehr beschrieben; im Dialog „Wie war's?" setzt ein Tipp
immer (kein Zurücksetzen), die bisherigen Sterne sind vorausgefüllt; der Hinweis „Ergibt sich
aus deiner Bewertung beim Kochen" entfällt; Sterne in Rezeptliste und Rezeptauswahl bleiben
reine Anzeige.

### Fragerunde 2026-12-11 (Ideen 22, 23 und Rezeptsuche)

**Ausgangswunsch:** Ideen 22 („Zuletzt gekocht“), 23 („Rezept abfotografieren“) und 12 („Rückgängig in
der Einkaufsliste“, geführt in [einkaufsliste](../einkaufsliste/plan.md) A9) umsetzen. Dazu ein zweiter
Plan: „Die Suche bzw. das Filtern von Rezepten soll optimiert und vereinfacht werden. Ich will weniger
Tags stehen haben und so etwas wie Gemüse, Fleisch, Fisch oder auch Vegan immer oben stehen haben.“
Zwei Runden per `AskUserQuestion`.

14. Was zählt für „Zuletzt gekocht“ als gekocht?

    **Antwort:** **Geplant oder bestätigt** — ein vergangener Tag im Wochenplan mit dem Rezept oder
    „Fertig“ in der Kochansicht.

15. Wo steht „Zuletzt gekocht“?

    **Antwort:** Im **Rezeptdetail und in der Rezeptauswahl des Wochenplans** (klein bei jedem
    Rezept). Keine neue Sortierung.

16. Wie viele Fotos gehören zu einem abfotografierten Rezept?

    **Antwort:** **Bis zu 3** (Kamera oder Galerie), dann „Erkennen“ und eine Vorschau wie beim
    Import per Adresse.

17. Wie sieht es über der Rezeptliste aus?

    **Antwort:** **Eine Zeile mit Fleisch, Fisch, Vegetarisch, Vegan und ein Filter-Knopf**;
    Favoriten, Tags und Sortierung liegen dahinter. Zusatz: „Bedenke aber, dass zu viele Tags so eine
    Übersicht unübersichtlich machen. Vielleicht hast du eine Idee, wie man dieses Problem umgehen
    kann.“ → Vorschlag unter „Ohne Rückfrage entschieden“.

18. Wie sollen weniger Tags erscheinen?

    **Antwort:** **Nur die häufigsten Tags** im Filter, **eigene Tags anheften**, **Rezeptansicht
    höchstens 5 Tags**. Der Import übernimmt die Stichwörter der Webseite weiterhin.

19. Was durchsucht das Suchfeld?

    **Antwort:** **Wie heute** — Name, Beschreibung, Zutaten und Tags (Idee 25 wird nicht umgesetzt).

**Ohne Rückfrage entschieden** (Begründung unter „Entscheidungen“):
- **Gegen die Tag-Flut** (Zusatz zu Frage 17): Auf dem Hauptbildschirm stehen nie Tags, nur die vier
  Kategorien. Was im Filter gewählt ist, erscheint als kleine Zeile mit ✕, nur solange es aktiv ist.
  Im Filter-Blatt stehen höchstens 15 Tags — erst die angehefteten, dann die häufigsten; Tags, die eine
  Kategorie doppeln („Vegetarisch“), fallen dort weg; gleiche Tags in anderer Schreibweise sind einer.
  Alle übrigen liegen hinter „Alle Tags (n)“ in einer Liste mit Suchfeld und Anzahl; dort wird
  angeheftet.
- „Gemüse“ heißt „Vegetarisch“ und zeigt auch vegane Rezepte. Mehrere Kategorien = alle davon;
  Kategorie, Tags, Favoriten und Suche gelten zusammen.
- Angeheftete Tags gelten nur auf dem jeweiligen Handy (kein Sync).
- Die Rezeptauswahl im Wochenplan bekommt dieselbe Filterzeile und dieselbe Suche wie die Rezeptliste
  statt ihrer Zeile mit allen Tags.
- Rezepte ohne Kategorie: Hinweis „n Rezepte ohne Kategorie – einordnen“ unter der gefilterten Liste,
  öffnet die vorhandene KI-Einordnung; im Formular wird die Kategorie aus vier Chips gewählt statt frei
  getippt.
- „Gekocht“ liest geplante Tage aus dem Wochenplan selbst, nicht aus den `cooked = 0`-Einträgen des
  Verlaufs; übersprungene Tage („Kein Kochen“) zählen nicht, heute Geplantes erst ab morgen, ein Tag je
  Rezept einmal. Im Detail steht sonst „Noch nie gekocht“, in der Auswahl dann nichts.
- Das Foto wird nicht zum Rezeptbild. Nach dem Speichern öffnet sich das neue Rezept, Bearbeiten ist
  einen Tipp entfernt. Die KI ordnet das Rezept im selben Aufruf ein (Kategorie, Aufwand, Küche,
  Mahlzeit, Saison).
- Die Einordnung nach einem Import läuft künftig unabhängig vom Bildschirm weiter (behebt den Befund
  oben, auch für den Import per Adresse).

## Ziele

- Die Suche findet Rezepte über **Tag und Zutat**, nicht nur über den Namen.
- ~~Bewertung hat **genau einen Eingabeort** (beim Kochen); die Sterne am Rezept sind abgeleitete
  Anzeige.~~ *Ersetzt 2026-12-06:* Bewertung sind **nur Sterne, von Hand gesetzt** — im
  Rezeptdetail und nach dem Kochen; ein zweiter Tipp auf denselben Stern nimmt sie zurück.
- Die Rezeptliste beginnt direkt mit den Rezepten — keine „Heute kochen"-Karte darüber.
- Kochen ist **ohne Tab-Wechsel** möglich — Zutaten und aktueller Schritt gleichzeitig sichtbar.
- Timer überleben Screen- und App-Wechsel, laufen **mehrfach parallel** und melden sich.
- Eine geänderte Portionszahl **bleibt je Rezept erhalten**.
- Der URL-Import bricht **nicht mehr an unbekannten Seiten** ab und erklärt Fehler verständlich.
- Rezept und Rezeptauswahl zeigen, **wann ein Gericht zuletzt dran war** und wie oft.
- Ein Rezept aus Kochbuch oder Rezeptkarte kommt mit **bis zu drei Fotos** in die App.
- Über der Rezeptliste stehen nur Suche, **Fleisch · Fisch · Vegetarisch · Vegan** und ein
  Filter-Knopf; nie mehr als 15 Tags auf einmal, im Rezept höchstens 5.

## Backlog

Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

- [x] **A1** — Fünf `!!`-Zugriffe in `RecipeCookScreen.kt` und `RecipeListScreen.kt` auflösen ·
      S · Impact mittel — **umgesetzt:** lokale `val`s statt wiederholtem `!!`
- [x] **A2** — `key`-Parameter in `RecipeListScreen.kt` ergänzen · S · Impact mittel —
      **umgesetzt:** `allTags` (key = it) und `unclassifiedRecipes` (key = it.id)
- [x] **A3** — Unit-Tests für die **Timer-Erkennung** · S · Impact mittel — der
      `RecipeJsonLdParser`-Teil war deckungsgleich mit [ki](../ki/plan.md) A1 und wird dort
      geführt (Parser liegt in `ui/ai/`) — **umgesetzt (2026-09-01):** `TimerDetectionTest.kt`,
      10 Tests gegen `extractTimers()`/`DetectedTimer` aus `RecipeCookScreen.kt` — Minuten,
      Stunden, Abkürzungen „Sek."/„Min"/„Std" mit und ohne Punkt, Groß-/Kleinschreibung,
      Deduplizierung wenn zwei Formulierungen auf dieselbe Sekundenzahl führen („5 Minuten" /
      „300 Sekunden"), Null-Dauer wird nicht als Timer zurückgegeben, Text ganz ohne
      Zeitangabe, mehrere unterschiedliche Dauern in einem Schritt in Reihenfolge.
- [x] **A4** — `recipeHistory`/`recipeFeedback` im Sync auf das `SyncDao`-Muster vereinheitlichen oder Abweichung dokumentieren · M · Impact niedrig
      — **umgesetzt (2026-09-01), vereinheitlicht statt nur dokumentiert:** War tatsächlich ein
      Bug, kein bewusster Kompromiss — `SyncEngine.applyServerChanges()` filterte für diese
      beiden Tabellen nur `dto.updatedAt > 0L` statt wie jede andere der jetzt 25 synchronisierten
      Tabellen echtes LWW über `syncDao.xTimestamps()` gegen den lokalen Stand zu prüfen. Fehlten
      dafür schlicht `historyTimestamps()`/`feedbackTimestamps()` in `SyncDao.kt`. Auswirkung: ein
      älterer Server-Datensatz (Bewertung/Kochhistorie von einem anderen, noch nicht
      nachgezogenen Gerät) hätte eine bereits neuere, lokal noch nicht gepushte Änderung
      stillschweigend überschrieben — inklusive Verlust des `dirty`-Flags, die lokale Änderung
      wäre nie beim Server angekommen. Serverseitig war das nicht betroffen (`push_records()` in
      `sync.py` ist generisch über `SYNC_TABLES` und behandelte beide Tabellen schon korrekt).
      Fix: `historyTimestamps()`/`feedbackTimestamps()` in `SyncDao.kt` ergänzt, die beiden
      Sonderfälle in `SyncEngine.applyServerChanges()` durch das Standard-`filterServerWins()`-
      Muster ersetzt. `clearDirtyFlagsExcept()` folgte für beide Tabellen bereits dem Standard-
      Diffing, dort war nichts zu ändern. Regressionsgesichert über zwei Tests in
      [sync](../sync/plan.md) A2s `SyncEngineTest.kt`.
- [x] **A5** — Suche auf **Tags und Zutaten** erweitern und dabei vom In-Memory-Filter
      (`RecipeListViewModel.kt:69-74`) auf eine Room-Query umstellen; Muster liegen mit
      `RecipeDao.observeRecipeIdsByTag(s)` (Zeile 33-36) und `searchIngredientNames` bereit · M ·
      Impact hoch — **umgesetzt:** neue `RecipeDao.observeRecipeIdsByTagOrIngredientSearch()`
      (`UNION` über `recipe_tags`/`recipe_ingredients`, `LIKE ... COLLATE NOCASE`) statt eines
      In-Memory-Joins, da Tags/Zutaten in Nebentabellen liegen. Name/Beschreibung bleiben
      bewusst als In-Memory-Filter (die Rezeptliste ist ohnehin schon vollständig geladen,
      dafür lohnt sich keine eigene Query). `RecipeListViewModel.recipes` kombiniert beide
      Ergebnisse per OR — ein Treffer in Name, Beschreibung, Tag ODER Zutat reicht.
- [x] **A6** — Bewertung zusammenlegen: `RecipeFeedbackEntity` wird alleinige Eingabequelle,
      `RecipeEntity.rating` daraus abgeleitet und im Detail nur noch angezeigt; Room-Migration
      und Sync-Anpassung nötig · L · Impact hoch — **umgesetzt:** entgegen der ursprünglichen
      Einschätzung **ohne** Room-Migration/Sync-Anpassung — beide Entities (`RecipeEntity.rating`,
      `RecipeFeedbackEntity.liked`) existierten bereits, nur die Verdrahtung fehlte. Neues
      `RecipeRepository.recalculateRating(recipeId)`: Durchschnitt aller `liked`-Werte (-1..1)
      auf 1–5 Sterne gemappt (`3 + avg*2`, gerundet); bleibt ein Rezept ganz ohne Feedback,
      **bleibt ein alter manueller Wert unangetastet** statt auf „unbewertet" zurückgesetzt zu
      werden (kein rückwirkender Datenverlust). Aufgerufen nach jedem Feedback-Eintrag — sowohl
      vom bestehenden Wochenplan-Tageskärtchen (`WeekplanViewModel.setFeedback`) als auch von
      einem neuen zweiten Eingang: einem "Wie war's?"-Dialog (👍/👎/Überspringen) beim Abschluss
      der Kochansicht (`RecipeCookScreen.kt`, `RecipeCookViewModel.confirmCooked(liked)`) — beide
      schreiben denselben `RecipeFeedbackEntity`-Datensatz, keine zwei getrennten Mechanismen
      mehr. Die freie Sterne-Eingabe im Rezeptdetail (`RatingSection`) ist entfernt,
      `RecipeDetailViewModel.setRating()` gelöscht; die Sektion ist jetzt reine Anzeige und
      blendet sich aus, solange kein Feedback vorliegt.
      **Revidiert 2026-12-06** (Sterne-Interview Fragen 9–12): Sterne werden wieder von Hand
      gesetzt, die Daumen entfallen — siehe A11.
- [x] **A7** — Kochansicht: geteilter Landscape-Modus mit Zutaten und aktuellem Schritt
      nebeneinander · M · Impact hoch — **umgesetzt:** neue `CookSplitView` in
      `RecipeCookScreen.kt`, automatisch aktiv sobald `LocalConfiguration.current.orientation ==
      Configuration.ORIENTATION_LANDSCAPE` — kein manueller Umschalter, ersetzt im Querformat
      sowohl die Listen- als auch die bisherige Fokusansicht. Links eine eigene Spalte mit
      Portionssteuerung + Zutaten-Checkliste (hier immer ausgeklappt, kein Auf-/Zuklappen wie im
      Hochformat), rechts unverändert `CookFocusView` (Schritt-Pager mit Timer-Chips), nur
      schmaler gerendert statt vollflächig — kein Duplikat, dieselbe Komponente. Der
      Fokus-Umschalter im TopAppBar wird im Querformat ausgeblendet, da die Split-Ansicht ihn
      ersetzt. Persönliche Notizen bleiben im Split bewusst außen vor (nicht Teil des Auftrags,
      im Hochformat weiterhin sichtbar). Reine UI-Änderung, keine Datenmodell-Anpassung. **Nicht
      visuell auf Emulator getestet** — diese Umgebung hat keinen laufenden Android-Emulator
      (Standard-Vorgehen dieser Session: nur Compile + Unit-Tests als Verifikation), Rotation
      und Split-Layout sollten vor dem nächsten Release einmal auf einem echten Gerät/Emulator
      geprüft werden.
- [x] **A8** — Timer: mehrere parallel, laufen im Hintergrund weiter, melden sich per
      Benachrichtigung; Kanal `helga_reminders` aus `NotificationScheduler.kt` wiederverwendbar,
      aber mit `IMPORTANCE_HIGH`. **Setzt [plattform](../plattform/plan.md) A4 voraus** · L · Impact hoch —
      **umgesetzt:** Korrektur der ursprünglichen Annahme — `helga_reminders` ließ sich nicht
      wiederverwenden, weil Android die Priorität eines Kanals nach dem Erstanlegen nicht mehr
      ändern lässt und `helga_reminders` bereits mit `IMPORTANCE_DEFAULT` existiert; stattdessen
      neuer eigener Kanal `helga_timers` mit `IMPORTANCE_HIGH`. Neuer `CookingTimerManager`
      (Singleton, `data/cooking/`) hält eine geteilte `StateFlow<List<ActiveCookingTimer>>` und
      plant pro Timer einen `WorkManager`-Einmaljob (`CookingTimerWorker`, `@HiltWorker`,
      eindeutiger Work-Name je Timer-ID) mit `setInitialDelay()` — das eigentliche "Klingeln"
      hängt damit nicht am App-Prozess oder Compose-Lifecycle wie vorher (ein einzelner lokaler
      `activeTimer`-State im Bildschirm, verschwand beim Verlassen), sondern lebt in WorkManagers
      eigener DB und feuert auch nach Backgrounding/Prozessende pünktlich die Benachrichtigung.
      `RecipeCookScreen.kt` komplett auf Mehrfach-Timer umgebaut: neue `ActiveTimersRow`
      (Chip-Leiste mit Live-Countdown) sichtbar in Listen-, Fokus- und Split-Ansicht gleichermaßen
      statt eines einzelnen blockierenden Dialogs; Tippen auf einen Chip öffnet `TimerDialog` für
      Details. Bewusste Vereinfachung dabei: kein Pause/Fortsetzen mehr (ergab bei
      Hintergrund-Timern keinen Sinn mehr — die ganze Idee ist ja, dass er weiterläuft), nur noch
      Zurücksetzen und Abbrechen. Voraussetzung [plattform](../plattform/plan.md) A4
      (POST_NOTIFICATIONS) war bereits erledigt. **Nicht auf echtem Gerät/Emulator getestet**
      (keine laufende Android-Umgebung in dieser Session) — insbesondere das tatsächliche
      Hintergrund-Verhalten (App komplett schließen, Timer läuft trotzdem ab und benachrichtigt)
      sollte vor dem nächsten Release einmal manuell verifiziert werden.
- [x] **A9** — Portionsskalierung je Rezept persistieren (neues Feld in `RecipeEntity` +
      Room-Migration v31 + Sync-Anbindung) · M · Impact mittel — **umgesetzt:** neues Feld
      `RecipeEntity.lastServings` (0 = noch nie geändert, dann gilt weiterhin der aus
      `recipeYield` geparste Standardwert), Room-Migration 32→33 (nicht v31 — DB war durch
      zwischenzeitliche Arbeit inzwischen bei v32). `RecipeDetailViewModel.setServings()`
      schreibt bei jeder Änderung über `RecipeRepository.updateLastServings()` und triggert
      Sync, `init` liest `lastServings` statt immer auf den Rezept-Standard zurückzufallen.
      Serverseitig `last_servings`-Spalte non-destruktiv ergänzt (`db.py` CREATE TABLE +
      `TABLE_COLUMNS`, `models.py`, `sync.py`).
- [x] **A10** — URL-Import reparieren: `supported_only=False` in `server/app/ai.py:270`,
      `WebsiteNotImplementedError` / `NoSchemaFoundInWildMode` / HTTP-Fehler getrennt behandeln
      und als verständliche deutsche Meldung ausgeben statt rohem `e.message`
      (`UrlImportViewModel.kt:61-62`); `RecipeJsonLdParser` als Client-Fallback prüfen · M ·
      Impact hoch — **umgesetzt:** `import_url()` in `server/app/ai.py` fängt jetzt
      `httpx.HTTPStatusError`/`httpx.RequestError` beim Abruf und
      `WebsiteNotImplementedError`/`NoSchemaFoundInWildMode`/generische Scraper-Fehler getrennt
      ab, jeweils als `HTTPException(422, detail="...")` mit verständlichem deutschen Text.
      `scrape_html()` läuft jetzt mit `supported_only=False` — Seiten ohne dediziertem Scraper
      werden per generischem schema.org-Parser versucht statt sofort abgelehnt zu werden, der
      Haupt-Fehlerfall überhaupt. `UrlImportViewModel.kt` liest bei `HttpException` das
      `detail`-Feld aus dem Fehlerbody (`org.json.JSONObject`, gleiches Muster wie
      `SettingsViewModel.kt`) statt `e.message` zu zeigen; `IOException` (offline) und
      unbekannte Fehler bleiben als Fallback. **Bewusst nicht umgesetzt:** clientseitiger
      `RecipeJsonLdParser`-Fallback bei komplettem Scraper-Fehlschlag — eigenständige neue
      Fähigkeit (Client müsste die Seite selbst laden), durch den serverseitigen Wild-Mode-Fix
      deckt der Server jetzt bereits den weit überwiegenden Fehlerfall ab; als Folgeaufgabe
      vermerkt statt in dieser Runde mit umgesetzt.
- [x] **A11** — Sterne von Hand setzen (Sterne-Interview Fragen 9–12, löst A6 ab): fünf
      antippbare Sterne im Rezeptdetail unter dem Bild, immer sichtbar (auch unbewertet); erneuter
      Tipp auf den gesetzten Stern nimmt die Bewertung zurück. Der Dialog „Wie war's?" am Ende der
      Kochansicht zeigt fünf Sterne plus „Überspringen" statt 👍/👎. Daumen im Wochenplan
      (`RecipeItemRow`, `WeekplanViewModel.setFeedback`/`feedbackForSelectedDay`) entfallen,
      `RecipeRepository.recalculateRating` entfällt. Der Wochenplaner rankt nach Sternen
      (unbewertet = 3) statt nach Daumen-Summe (`PlanScoring.feedbackScores`). Vorhandene
      `rating`-Werte bleiben, `recipe_feedback` bleibt in Room und Sync, wird aber nicht mehr
      beschrieben — keine Room-Migration · M · Impact hoch
      **umgesetzt (2026-12-07):** neue Datei `ui/recipes/RecipeRating.kt` mit der reinen Tipp-Regel
      `nextRating(current, tapped)` und der gemeinsamen Sternezeile `StarRatingRow` (fünf
      48-dp-Knöpfe, `contentDescription` über `R.plurals.recipe_rating_stars`, `selected`-Semantik);
      `RecipeRepository.setRating` (0–5, `dirty = 1`) ersetzt `recalculateRating` (entfernt, samt
      `recipeFeedbackDao` im Konstruktor); `RecipeDetailViewModel.rate` + `RatingSection` immer
      sichtbar mit Hinweis „Noch nicht bewertet"; `RecipeCookViewModel.confirmCooked(stars)` und
      `CookRatingDialog` mit vorausgefüllten Sternen (ein Tipp setzt immer, „Überspringen" lässt die
      Bewertung); Daumen im Wochenplan samt `WeekplanViewModel.setFeedback`/`feedbackForSelectedDay`
      entfernt; `PlanScoring` ohne `feedbackScores`, `score` = Sterne − 3 (unbewertet = 3) + Favorit
      + Bio. Tests: `RecipeRatingTest`, `RecipeRepositoryRatingTest`, `RecipeCookViewModelTest`,
      drei neue in `WeekplanPlannerTest`. **Gerätetest steht aus** (Plan A11, Task 5, Step 6).
      Offen aus dem Review (klein): `RecipeDetailViewModel.rate` liest die Sterne aus dem
      UI-Zustand — zwei sehr schnelle Tipps rechnen beide mit dem alten Wert (4, 4 statt 4, 0);
      `rate` und die Dialog-Regel „Tipp setzt immer" (Screen) haben keinen eigenen Test; ungenutzter
      Import `layout.width` in `RecipeListScreen`.
- [x] **A12** — Karte „Heute kochen" über der Rezeptliste entfernen (Sterne-Interview Frage 13):
      Karte in `RecipeListScreen.kt`, `RecipeListViewModel.todayRecipe`/`TodayRecipe` und den
      String `recipes_today_cook`. Push-Erinnerung und Widget (`TodayRecipeWidget`, nutzt
      `WeekplanDao.observeTodayRecipeId`) bleiben · S · Impact mittel
      **umgesetzt (2026-12-07):** Karte, `todayRecipe`/`TodayRecipe`, der Konstruktor-Parameter
      `weekplanDao` im `RecipeListViewModel`, `onCookClick` an `RecipeListScreen`/`HelgaNavGraph` und
      der String `recipes_today_cook` entfernt.

- [x] **A13** — „Zuletzt gekocht“ (umgesetzt 2026-12-11, ohne Abweichung) (Idee 22, Fragen 14–15): im Rezeptdetail „Zuletzt gekocht vor 3
      Wochen · insgesamt 7×“ bzw. „Noch nie gekocht“, in der Rezeptauswahl des Wochenplans „Zuletzt
      vor 3 Wochen“. Gezählt: vergangene, nicht übersprungene Plantage und Bestätigungen in der
      Kochansicht, je Rezept und Tag einmal. Keine Migration · M · Impact mittel
- [x] **A14** — Rezept abfotografieren (umgesetzt 2026-12-11; Server muss aktualisiert werden) (Idee 23, Frage 16): bis zu 3 Fotos (Kamera oder Galerie), neuer
      Server-Endpunkt `POST /api/ai/import-photo` (Vision-Modell, alle Fotos in einem Aufruf, Antwort im
      Format von `import-url` samt Einordnung), Vorschau wie beim Import per Adresse, danach öffnet sich
      das Rezept. Gemeinsamer Speicherweg für beide Importe; die Einordnung läuft unabhängig vom
      Bildschirm · L · Impact hoch
- [x] **A15** — (umgesetzt 2026-12-11) Filterzeile vereinfachen (Fragen 17, 19): Suche wie heute, darunter Fleisch · Fisch ·
      Vegetarisch · Vegan (aus `proteinType`, Vegetarisch schließt vegan ein) und ein Filter-Knopf mit
      Zähler; Favoriten, Sortierung und Tags im Filter-Blatt; aktive Blatt-Filter als Zeile mit ✕;
      „Keine Rezepte für diese Auswahl“ mit „Filter zurücksetzen“. Gilt für die Rezeptliste **und** die
      Rezeptauswahl im Wochenplan · M · Impact hoch
- [x] **A16** — Weniger Tags (Frage 18): Tags ohne Rücksicht auf Groß-/Kleinschreibung zusammenfassen;
      im Filter-Blatt höchstens 15 (angeheftete zuerst, dann die häufigsten, ohne Kategorie-Doppel);
      „Alle Tags (n)“ mit Suchfeld, Anzahl und Anheften (nur auf diesem Handy); Rezeptdetail höchstens
      5 Tags, Rest hinter „+n“ · M · Impact hoch
- [x] **A17** (umgesetzt 2026-12-11) — Rezepte ohne Kategorie: Hinweis „n Rezepte ohne Kategorie – einordnen“ bei aktivem
      Kategorie-Filter (öffnet die vorhandene KI-Einordnung, die jetzt auch Rezepte ohne Kategorie
      erfasst); im Formular Kategorie per vier Chips statt Freitext; Planer und Filter nutzen dieselbe
      Zuordnung · S · Impact mittel

Umsetzungsplan für A11 und A12 (zusammen mit wochenplan A20 und plattform A6):
[A11-sterne-symbol-tageskarten.md](A11-sterne-symbol-tageskarten.md).

Umsetzungsplan für A13 und A14 (zusammen mit einkaufsliste A9):
[A13-zuletzt-gekocht-foto-import-rueckgaengig.md](A13-zuletzt-gekocht-foto-import-rueckgaengig.md).
Umsetzungsplan für A15–A17: [A15-rezeptsuche-filter-vereinfachen.md](A15-rezeptsuche-filter-vereinfachen.md).
- [x] **A18** — Markdown-Rezept-Import (Phase 7, dort als A11 geführt) · M · Impact hoch — **umgesetzt:** FAB-Eintrag „Markdown importieren",
      KI-Vorlage (`res/raw/recipe_md_prompt.txt`) wird in die Zwischenablage kopiert, Antwort einfügen → Vorschau mit
      Auswahl, Warnungen und Dubletten-Hinweis → Speichern mehrerer Rezepte auf einmal. Parser und Mapper laufen offline
      (`RecipeMarkdownParser`, `RecipeMarkdownMapper`); Format und Grenzen: [markdown-format.md](markdown-format.md).

## Entscheidungen

| Datum | Entscheidung | Begründung |
|-------|--------------|------------|
| 2026-08-22 | Keine Sammlungen/Kochbücher — Tags bleiben die einzige Gruppierungsebene | Interview: mit besserer Tag-Suche (A5) keine zweite Ebene nötig |
| 2026-08-22 | Bewertung wird auf „nur beim Kochen bewerten" vereinheitlicht, Sterne am Rezept werden aus den Kochbewertungen abgeleitet | Interview: doppelte Bewertung war verwirrend; ein Eingabeort, Wert bleibt automatisch aktuell |
| 2026-08-22 | Portionsskalierung wird je Rezept gemerkt, keine globale Haushaltsgröße | Interview: Skalierung ist rezeptspezifisch, nicht haushaltsweit |
| 2026-08-22 | Timer bekommen Hintergrundlauf und Benachrichtigung statt nur Screen-Bindung | Interview: beim Kochen laufen mehrere Dinge parallel |
| 2026-12-06 | Bewertung = nur Sterne, von Hand gesetzt (Rezeptdetail + „Wie war's?" nach dem Kochen); Daumen entfallen, A6 ist abgelöst | Sterne-Interview Fragen 9–10: der Nutzer will jedes Rezept direkt bewerten; zwei Wege (Daumen rechnen Sterne um) waren erneut zu verwickelt |
| 2026-12-06 | Ein zweiter Tipp auf den gesetzten Stern nimmt die Bewertung zurück; im Dialog „Wie war's?" setzt ein Tipp immer | Frage 12; im Dialog ohne Rückfrage: dort heißt ein Tipp „so war es" — wer die alte Zahl bestätigt, soll sie nicht löschen |
| 2026-12-06 | Vorhandene Sterne bleiben unverändert; `recipe_feedback` bleibt in Room und Sync, wird aber nicht mehr beschrieben; keine Migration | Ohne Rückfrage: „die aktuellen Bewertungen sollen stehen bleiben"; Tabelle löschen hieße Room-Migration + Server-Änderung für null Nutzen |
| 2026-12-06 | Nur die „Heute kochen"-Karte über der Rezeptliste fällt weg; Push-Erinnerung und Widget bleiben | Frage 13 |
| 2026-12-11 | „Gekocht“ = vergangener, nicht übersprungener Wochenplantag mit dem Rezept oder Bestätigung in der Kochansicht; je Rezept und Tag einmal | Frage 14; die Planungseinträge im Verlauf (`cooked = 0`) bleiben nach Tauschen und „Rückgängig“ stehen und würden falsch zählen |
| 2026-12-11 | „Zuletzt gekocht“ im Rezeptdetail und in der Rezeptauswahl, keine neue Sortierung | Frage 15 |
| 2026-12-11 | Foto-Import mit bis zu 3 Fotos über einen eigenen Endpunkt; das Foto wird nicht Rezeptbild; nach dem Speichern öffnet sich das Rezept | Frage 16; ohne Rückfrage: eine Buchseite ist kein Gerichtsfoto, Lesefehler korrigiert man am schnellsten direkt im Rezept |
| 2026-12-11 | Die Einordnung nach einem Import läuft in einem eigenen Coroutine-Bereich, nicht im ViewModel | Befund 2026-12-11: im `viewModelScope` bricht sie beim Schließen des Bildschirms ab |
| 2026-12-11 | Über der Liste: Suche, vier Kategorien, Filter-Knopf; Favoriten, Sortierung und Tags im Filter-Blatt; dieselbe Zeile in der Rezeptauswahl | Frage 17; Rezeptauswahl ohne Rückfrage, damit Filtern überall gleich funktioniert |
| 2026-12-11 | Tags: höchstens 15 im Filter-Blatt (angeheftete zuerst, dann die häufigsten), alle übrigen in einer durchsuchbaren Liste; Rezeptdetail höchstens 5; Groß-/Kleinschreibung egal; Anheften nur auf dem Handy | Frage 18 und der Zusatz zu Frage 17 („zu viele Tags machen so eine Übersicht unübersichtlich“) |
| 2026-12-11 | Vegetarisch zeigt auch vegane Rezepte; mehrere Kategorien = ODER, die Gruppen untereinander UND | Ohne Rückfrage: vegan ist vegetarisch; die Frage nannte „mehrere antippen = alle davon“ |
| 2026-12-11 | Suchumfang bleibt (Name, Beschreibung, Zutaten, Tags); Idee 25 wird nicht umgesetzt | Frage 19 |

---

**Phase 1 umgesetzt** (android-clean-architecture): ViewModels nutzen nur Repositories/UseCases; Details in [phasen/phase-1](../../phasen/phase-1-android-clean-architecture.md).

## Phase 2 (mobile-android-design)

- Phase 2 umgesetzt (2026-11-11): Theme, Insets, Strings, Rollen und Zustandserhalt für diesen Bereich angeglichen; siehe [phase-2](../../phasen/phase-2-mobile-android-design.md).

## Phase 7

- Phase 7: Markdown-Rezept-Import (A11) und Dauern lesbar angezeigt (`formatRecipeDuration`, F19); siehe [phase-7](../../phasen/phase-7-fixes-und-markdown-import.md).
