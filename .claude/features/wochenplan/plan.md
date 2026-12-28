# Feature: Wochenplan

> **Status:** Interview erledigt (8/8) · Vereinfachungs-Interview erledigt (12/12) · Folgewochen-Interview erledigt (11/11) · Aufklapp-Interview erledigt (3/3) · **Aufgaben:** 0 offen (18 erledigt; A7→A6 und A13→A12 zusammengelegt) · **Stand:** 2026-12-07 · **Priorität:** ⭐⭐⭐

Dritter Bottom-Nav-Tab und Bindeglied zwischen Rezepten und Einkaufsliste.

## Umfang

| Ebene | Dateien |
|-------|---------|
| UI | `app/src/main/kotlin/com/helga/android/ui/weekplan/WeekplanScreen.kt`, `WeekplanViewModel.kt`, `WeekplanRecipePickerScreen.kt`, `WeekplanRecipePickerViewModel.kt`, `app/src/main/kotlin/com/helga/android/ui/components/MealSlot.kt` |
| Room | `app/src/main/kotlin/com/helga/android/data/local/entity/WeekplanDayEntity.kt`, `WeekplanRecipeEntity.kt`, `WeekplanExtraEntity.kt`, `WeekplanSettingsEntity.kt`, `WeekplanConstraintsEntity.kt`, `WeekplanTemplateEntity.kt`, `WeekplanTemplateEntryEntity.kt` |
| DAO | `app/src/main/kotlin/com/helga/android/data/local/dao/WeekplanDao.kt`, `WeekplanSettingsDao.kt`, `WeekplanConstraintsDao.kt`, `WeekplanTemplateDao.kt` |
| Repository | `app/src/main/kotlin/com/helga/android/data/repository/WeekplanRepository.kt`, `WeekplanTemplateRepository.kt` |
| Server | **Keine Server-Beteiligung an der Planung selbst** — `generateWeekplan()` ist vollständig lokal (siehe Ist-Analyse); `server/app/ai.py` fließt nur indirekt über die Rezept-Klassifikation (`proteinType`/`effort`/`mealSlot`) ein; ein eigener `/api/weekplan/generate` wurde entfernt |

## Ist-Analyse

`WeekplanViewModel` ist mit rund 40 öffentlichen Funktionen der umfangreichste ViewModel des
Projekts:

- **Navigation:** beliebige Wochen vor und zurück (`nextWeek`, `prevWeek`, `goToCurrentWeek`,
  `weekOffset`, `weekLabel`), Zeitraum 7/10/14 Tage über die Einstellungen (`ensureWeek`,
  `saveWeekplanSettings`).
- **Belegen:** Rezepte und freie Extra-Einträge je Tag (`addRecipe`, `removeRecipe`, `addExtra`,
  `removeExtra`), Tagesnotizen (`updateNote`), Tag löschen.
- **Tagestypen:** Schnelltag und Gästetag als Marker (`toggleQuickDay`, `toggleGuestDay`).
- **Rückmeldung:** Feedback je Tag (`setFeedback`, `feedbackForSelectedDay`) — fließt in die
  KI-Planung zurück.
- **Auswertung im Plan:** `weekBalance` (Verteilung der Proteintypen) und `weekNutrition`
  (Nährwert-Trend, Ø kcal/Tag, bester Nutri-Score) direkt in der Wochenansicht.
- **Lokale Planung (keine KI — siehe „Bugs" unten):** `generateWeekplan` mit Constraints-Editor
  (`ConstraintsEditorSheet`, `saveConstraints`), Vorschlagsansicht mit Annehmen/Verwerfen
  (`ProposalSheet`, `applyProposal`, `discardProposal`), gezieltes Neuwürfeln einzelner Tage
  (`regenerateProposalDay`, `regenerateDay`) und Planung um gesetzte Ankerrezepte herum
  (`generateWithAnchors`). Trotz Namens und Icon-Framing läuft hier kein Server- oder KI-Aufruf:
  `apiFactory` wird im gesamten `WeekplanViewModel.kt` genau einmal verwendet
  (`suggestItems` für Extra-Item-Vorschläge, Zeile 888), nicht für die Planung. Die komplette
  Logik ist deterministisches Kotlin — Filterung nach `mealSlot`, Allergenen, Kcal-Budget,
  Nutri-Score, Saison; Balancierung nach Proteintyp/Aufwand entlang der Constraints; Scoring
  nach Feedback, Favorit- und Bio-Bonus; zufällige Wahl aus den Top 40 % der Kandidaten
  (`WeekplanViewModel.kt:402` ff.). Passt zum Commit „Toten KI-Wochenplan-Endpunkt entfernen"
  (`807a50e`), der die serverseitige LLM-Anbindung bereits vor dieser Session entfernt hat.
- **Vorlagen (toter Code, siehe „Bugs"):** `saveCurrentWeekAsTemplate`, `applyTemplate`,
  `deleteTemplate`, `TemplateSheet` existieren vollständig, sind aber an keiner Stelle im UI
  erreichbar. Erreichbar ist nur `repeatLastWeek` über das Überlaufmenü.
- **Export:** einzelner Tag oder ganze Woche in eine wählbare Einkaufsliste
  (`exportToShoppingList`, `exportWeekToShoppingList`, `ShoppingListPickerDialog`) — Zutaten
  werden dabei einheitenbewusst zusammengeführt. Berücksichtigt nur Rezept-Zutaten; freie
  Extra-Einträge (`WeekplanExtraEntity`) werden dabei **nicht** mit exportiert (siehe „Bugs").
- **Allergene:** `userAllergies` blendet Warnungen im Plan ein.

Der Umfang der archivierten Phase 18 ist damit vollständig umgesetzt.

## Bekannte Lücken

### Bugs

**„KI-Wochenplan" ist irreführend beschriftet — kein Code-Fehler, nur Doku/String.** Die
Bezeichnung „KI-Wochenplan erstellen" (`strings.xml:258`, `weekplan_ai_generate`) ist ein
**totes String-Resource**, im Code nirgends referenziert. Der tatsächliche Button-Text ist
bereits korrekt „Plan generieren" (`weekplan_generate`, `strings.xml:274`), kein `AutoAwesome`-
Icon im aktuellen `WeekplanScreen.kt`. Die „KI"-Rahmung existiert nur noch in
`development_plan.md` Phase 10 und existierte bis eben auch in der Ist-Analyse hier. Siehe
Backlog A9.

**Süßspeisen als Abendessen-Vorschlag.** Zwei Faktoren zusammen: (1) Der
Klassifikations-Prompt erzwingt genau vier `meal_slot`-Werte ohne „dessert"-Option
(`server/app/ai.py:46` — `["breakfast", "lunch", "dinner", "snack"]`); `RecipeEntity.mealSlot`
(`RecipeEntity.kt:36`) hat den lokalen Default `"other"`, den jedes nie (re-)klassifizierte
Rezept behält. (2) Der Kandidatenfilter in `generateWeekplan()`
(`WeekplanViewModel.kt:445-451`, Kommentar „mealSlot-Filter: Keine Frühstück/Snack ins
Dinner-Rezept platzieren") schließt nur `breakfast` und `snack` aus — `"other"` passiert
unverändert und ist für jeden Tag wählbar, auch Abendessen. Siehe Backlog A6.

**`regenerateDay()` respektiert weniger Constraints als `generateWeekplan()`.** Vergleich:

| Filter | `generateWeekplan()` | `regenerateDay()` |
|---|---|---|
| mealSlot (kein Frühstück/Snack) | ✅ Zeile 445-451 | ❌ fehlt |
| Allergene | ✅ Zeile 453-461 | ❌ fehlt |
| Kcal-Budget | ✅ Zeile 464-467 | ❌ fehlt |
| Nutri-Score | ✅ Zeile 469-473 | ❌ fehlt |
| Saison | ✅ Zeile 475-482 | ❌ fehlt |
| Fleisch/Fisch/Vegetarisch-Balance | ✅ | ✅ Zeile 742-749 |
| Schnell-/Gästetag-Aufwand | ✅ | ✅ Zeile 753-762 |

`regenerateDay()` (Zeile 710-767) übernimmt nur Protein- und Aufwandsbalance. Ein Neuwürfeln
kann also z. B. ein Frühstücksrezept, ein allergenbelastetes Rezept oder eines über dem
Kcal-Budget vorschlagen — Verhalten, das die Erstplanung längst ausschließt. Siehe Backlog A7.

**Ankerrezepte sind fertig gebaut, aber im UI unerreichbar.** `generateWithAnchors()`
(`WeekplanViewModel.kt:869`) wird von keiner Stelle in `WeekplanScreen.kt` aufgerufen — echter
toter Code, nicht nur „versteckt". Nur `generateWeekplan()` (ohne Anker) hängt an einem Button
(`WeekplanScreen.kt:195`). Siehe Backlog A10.

Kurz recherchiert (Anfrage „meal planning app UX pattern regenerate day lock recipe weekly plan
generator 2026"): Tage sperren + einzeln neu würfeln direkt im Kalender statt in einem
Extra-Dialog ist 2026 verbreiteter Standard bei Meal-Planning-Generatoren („lock meals you like
and regenerate the rest", Zuweisung per Ein-Tipp aus der Tageskarte). Deckt sich mit dem
unverdrahteten Ankerrezepte-Mechanismus — die Datenbasis existiert bereits.

**Wochenplan-Vorlagen sind komplett unerreichbar — nicht nur ein einzelner Menüpunkt fehlt.**
Verifiziert: `viewModel.saveCurrentWeekAsTemplate`, `applyTemplate`, `deleteTemplate` und
`templates` haben **je null Aufrufe** irgendwo im UI-Code. `TemplateSheet`
(`WeekplanScreen.kt:1216`) wird nie aufgerufen. Das Überlaufmenü hat genau einen Eintrag
(„Letzte Woche wiederholen"). Zehn Vorlagen-Strings (`strings.xml:255-285`), zwei Room-Entities,
ein eigenes Repository (`WeekplanTemplateRepository.kt`) und ein DAO existieren — für ein
Feature, das kein Nutzer je zu Gesicht bekommt. Erklärt die Antwort zu Frage 1 vollständig
(unten). Entscheidung: ersatzlos entfernen statt fertigzubauen, siehe Backlog A1 (ersetzt).

**Extra-Einträge fehlen beim Export in die Einkaufsliste.** `WeekplanRepository.kt:94-113`
(`exportToShoppingList`) liest ausschließlich `weekplanDao.recipesForDay(dayId)` — freie
Extra-Einträge (`WeekplanExtraEntity`, z. B. „Brot besorgen") werden nie mitgenommen, weder bei
Einzeltag- noch bei Wochen-Export. Siehe Backlog A12.

**Die 7/10/14-Tage-Einstellung wirkt nie auf die Anzeige.** `days`-StateFlow
(`WeekplanViewModel.kt:98-105`) ist hart auf `monday..monday+6` (immer exakt 7 Tage) codiert.
`preferences.weekplanDays` wird nur beim Anlegen der Tage (`ensureWeek()`, Zeile 234) und beim
Zuschneiden der KI-Kandidaten (`generateWeekplan()`, Zeile 407) gelesen, nie bei der Anzeige.
Wer 10 oder 14 Tage einstellt, sieht trotzdem nur 7 — Tage 8-14 werden in der DB angelegt, aber
nie sichtbar oder über die Wochennavigation erreichbar. Eigenständiger Bestandsbug, gefunden
beim Entwurf von A15, dessen Fix (dynamisches Zeitfenster) diesen Bug mitbehebt.

#### Gefunden bei der Vereinfachungs-Analyse (2026-12-05)

Alle Stellen beziehen sich auf den Stand vor A17; A17 behebt die ersten sieben, A18 den letzten.

- **Kalorien-Grenze vergleicht 4 Portionen mit einer Portion.** `RecipeEntity.nutritionKcal`
  gilt für `NUTRITION_BASELINE_PORTIONS` = 4 Portionen (`RecipeRepository.getRecipeNutrition`
  teilt durch 4), `filterCandidateRecipes()` vergleicht den Wert aber direkt mit
  `maxKcalPerPortion` (Standard 700). Ein normales Gericht mit 2 400 kcal für 4 Portionen
  (600 kcal/Portion) fliegt raus; übrig bleiben vor allem Rezepte **ohne** Nährwerte — genau
  das Gegenteil von „gesund". Hat jedes Rezept Nährwerte, greift der Fallback und die Grenze
  wirkt gar nicht. Der Test `excludes recipes over the kcal budget but keeps unrated recipes`
  zementiert die falsche Annahme (400/900 kcal als Portionswerte).
- **Fisch-Limit wird ignoriert, sobald das Fleisch-Limit erreicht ist.** Die `when`-Kette in
  `generateWeekplan()` prüft zuerst `meatCount >= maxMeat` und nimmt dann
  `fishRecipes + vegRecipes + otherRecipes` — ohne `fishCount` zu prüfen. Bei 7 Tagen und
  Standardwerten (3 Fleisch, 2 Fisch) sind so 3+ Fischtage möglich.
- **Saison-Filter kennt Frühling/Herbst, die Klassifikation nicht.** `server/app/ai.py` liefert
  für `season_fit` nur `winter`/`sommer`/`ganzjährig`; der Filter rechnet März–Mai als
  `frühling` und September–November als `herbst`. In diesen sechs Monaten fallen alle Sommer-
  und Wintergerichte weg, nur „ganzjährig" und unklassifizierte bleiben.
- **Gesperrter Tag mit mehreren Rezepten verliert beim Übernehmen alle bis auf das erste.**
  Der Anker-Eintrag im Vorschlag trägt nur `anchorList.firstOrNull()`; `applyProposal()` löscht
  alle Einträge des Tages und legt nur diesen einen neu an (Mahlzeiten-Tag weg, doppelter
  Verlaufseintrag). Trifft genau den Fall „Bratkartoffeln festsetzen".
- **„Letzte Woche übernehmen" ignoriert Sperren** und übernimmt je Tag nur das erste Rezept;
  `applyProposal()` überschreibt auch gesperrte Tage.
- **Restliche „KI"-Texte und tote Strings.** `weekplan_ai_generating` („KI erstellt
  Wochenplan…") und `weekplan_proposal_title` („KI-Vorschlag") sind noch sichtbar, obwohl die
  Planung lokal läuft (vgl. A9). Unbenutzt: `weekplan_anchor_title`, `weekplan_anchor_subtitle`,
  `weekplan_anchor_skip`, `weekplan_anchor_generate`, `weekplan_no_recipes_error`,
  `weekplan_toggle_skip`.
- **Gleichstand bevorzugt das Alphabet.** Die Auswahl sortiert stabil nach Score und nimmt
  zufällig aus den besten 40 %; der Pool kommt aber nach Namen sortiert aus Room
  (`RecipeDao.observeAll()`). Ohne Feedback und Favoriten — der Normalfall — haben alle Rezepte
  denselben Score, und es gewinnen immer die alphabetisch ersten 40 %. Gefunden beim Prototyp
  zu A17; Fix: vor dem Sortieren mischen.
- **Folgewoche erscheint in der aktuellen Woche** (behoben mit A18). `WeekplanViewModel.days` zeigt alle
  vorhandenen Tage von Montag bis Montag+13 (A15-Fenster). Hat man einmal in die nächste Woche
  geblättert, legt `ensureWeek()` dort 7 Tage an — zurück in der aktuellen Woche erscheinen
  dann 14 Tageskarten. „Woche auf Einkaufsliste" (`startExportPreview("all")` nimmt alle
  `days`) exportiert dann zwei Wochen, `weekBalance`/`weekNutrition` zählen sie mit. Die
  Generierung ist nicht betroffen (`take(weekplanDays)`). Eigener Backlog-Punkt A18, nicht Teil
  von A17.

### Funktion & UX
Größter offener Punkt aus dem Interview: die KI-Planung schlägt oft ungeeignete Rezepte vor
(Süßspeisen als Abendessen, siehe „Bugs"); Constraints-Dialog soll größer und direkter ins
Wochenplan-UI eingreifen statt als separates Sheet (Backlog A8). Export soll vor dem Übernehmen
eine abwählbare Produktvorschau zeigen (Backlog A13). Mehrere Rezepte pro Mahlzeit mit dezenter
farblicher Unterscheidung gewünscht (Backlog A14).

### Code-Qualität
- `!!`-Zugriffe: `WeekplanScreen.kt:156` (`exportPicker`), `WeekplanViewModel.kt:531`
  (`anchorDays[day.id]!!`) — letzterer ist ein Map-Zugriff und damit ein echtes Absturzrisiko,
  falls der Schlüssel fehlt.
- `items()` ohne `key`: `WeekplanScreen.kt:563` (extraSuggestions),
  `WeekplanRecipePickerScreen.kt:194` (allTags).
- `WeekplanViewModel.kt` bündelt Planung, KI, Vorlagen, Export, Nährwerte und Allergene in einer
  Klasse. Aufteilung prüfen.

### Tests
Keine. Die Constraint-Auswertung der KI-Planung und die Aggregation in `weekBalance` /
`weekNutrition` sind reine Logik und ohne Emulator testbar.

### Sync
`WeekplanTemplateEntity` und `WeekplanTemplateEntryEntity` kommen in `SyncDto.kt`, `SyncEngine.kt`
und `SyncDao.kt` nirgends vor — ursprünglich als Lücke geführt, mittlerweile gegenstandslos: das
Vorlagen-Feature selbst ist unerreichbarer Code (siehe „Bugs") und wird auf Nutzerwunsch entfernt
statt angebunden (Backlog A1). Alle übrigen fünf Entities des Bereichs (`weekplanDays`,
`weekplanRecipes`, `weekplanExtras`, `weekplanSettings`, `weekplanConstraints`) sind vollständig
angebunden.

## Offene Fragen

**Aus dem Rezepte-Interview:** Der Wunsch, die Rezeptsuche nach Tag und Zutat („Reis, Nudeln,
vegetarisch") mit der automatischen Wochenplan-Erstellung zu verbinden — also den Plan gezielt
aus einer Zutaten- oder Tag-Auswahl heraus generieren zu lassen, statt nur über die bestehenden
Constraints. Als Ausgangspunkt für Frage 2 und 3 vermerkt, hier zu entscheiden.

1. Nutzt du die Vorlagen? Falls ja, ist die fehlende Synchronisierung ein Problem oder egal?

   **Zunächst missverstanden, dann aufgelöst.** Die Frage war unscharf gestellt — „Vorlagen"
   wurde gefragt, gemeint waren die synclosen `WeekplanTemplateEntity`/`WeekplanTemplateEntryEntity`.
   Die erste Antwort bezog sich stattdessen auf die **Constraints** (Einstell-Optionen der
   Planung: max. Fleisch, min. Vegetarisch etc.) — ein anderes Feature, siehe unten. In der
   zweiten Runde direkt nachgefragt und geklärt: Beim Nachgehen zeigte sich, dass die Vorlagen
   im UI **komplett unerreichbar** sind (siehe „Bekannte Lücken → Bugs") — die Antwort „weiß
   nicht was gemeint ist" erklärt sich damit von selbst. **Entscheidung: ersatzlos entfernen**,
   siehe Backlog A1 (ersetzt die ursprüngliche Sync-Aufgabe).

   **Antwort zu den Constraints (statt Vorlagen):** Werden **selten genutzt** — mögliche
   Vereinfachung oder Verschiebung in die Einstellungen. Die automatische Planerstellung selbst
   wird dagegen **häufig genutzt**. Kritikpunkte: oft ungeeignete Vorschläge (Süßspeisen als
   Abendessen — siehe „Bugs", Backlog A6); Zweifel, ob Neuwürfeln die Constraints einhält
   (bestätigt, siehe „Bugs", Backlog A7); der Dialog soll größer sein und direkter ins
   Wochenplan-UI eingreifen statt als separates Sheet — Vorschlag: ein „Plan Mode", der freie
   Tage plant und pro Tag Neuwürfeln-Buttons anbietet (Backlog A8, siehe Recherche unter
   „Bugs"). Ausdrücklich gewünscht: möglichst keine KI/Tokens für den Wochenplan — bereits
   erfüllt, siehe „Bugs" oben (Backlog A9 für die Doku-Korrektur).

2. Wie oft trifft die KI-Planung, ohne dass du nachbessern musst — und was änderst du typisch?

   **Antwort:** Nacharbeit gilt als normal und erwartet — außer bei Süßspeisen, die für normale
   Tage als Abendessen vorgeschlagen werden und nicht zum Familienessen passen, oder wenn das
   gewählte Rezept nicht dem aktuellen Geschmack entspricht. Das Süßspeisen-Problem wird als
   echter Fehler benannt (siehe „Bugs", Backlog A6).

3. Ankerrezepte und tageweises Neuwürfeln: bekannt und genutzt, oder zu versteckt?

   **Antwort:** Ja, wäre nützlich. (Fund beim Nachgehen: nicht nur „versteckt" — die Funktion
   ist im UI gar nicht verdrahtet, siehe „Bugs", Backlog A10.)

4. Schnelltag und Gästetag — genügen zwei Marker, oder fehlen weitere (Resteessen, auswärts)?

   **Antwort:** „Auswärts/kein Kochen" fehlt, **und** der Wunsch nach frei anlegbaren eigenen
   Markern — mehr als ein drittes festes Flag. Braucht eine Datenmodell-Entscheidung (drittes
   Boolean-Feld vs. Tag-artiges System) vor der Umsetzung, siehe Backlog A11.

5. Der Nährwert-Trend steht direkt im Plan. Nützlich beim Planen oder eher Beiwerk?

   **Antwort:** Beiwerk, stört aber nicht. Bleibt unverändert, keine Aufgabe.

6. Sollen mehrere Mahlzeiten pro Tag planbar sein (Mittag/Abend), oder bleibt es bei einer?

   **Antwort:** Mehrere Rezepte pro Mahlzeit sollen möglich sein (z. B. mehrere Gerichte an
   einem Abend), mit einer Art Tag zur Unterscheidung der Mahlzeit — dezente farbliche
   Hervorhebung je Mahlzeitentyp gewünscht (z. B. Frühstück grün). Fund beim Nachgehen: Mehrere
   Rezepte pro Tag sind technisch schon möglich (`WeekplanRecipeEntity.position`), nur ohne
   Mahlzeiten-Unterscheidung. Siehe Backlog A14.

7. Fehlt eine Ansicht über mehrere Wochen hinweg, oder reicht die Wochennavigation?

   **Antwort:** Nicht gestellt — Fragenkontingent durch die ergiebigen Antworten zu 1, 6 und 8
   ausgeschöpft. Für eine Anschlussrunde vormerken.

8. Beim Export: soll die Zielliste gefragt werden wie bisher, oder immer die Standardliste?

   **Antwort:** Direkt die Standardliste vorschlagen statt neutral zu starten — aber vor dem
   Übernehmen alle Produkte einmal in einer Vorschau zeigen und einzeln abwählbar machen (z. B.
   Salz, das meist schon vorhanden ist). Nachträglich präzisiert: die Listen-Rückfrage soll
   trotzdem bestehen bleiben, nur mit der Standardliste vorbelegt statt neutral. Zusätzlich
   bestätigt: Extra-Einträge sollen ebenfalls in der Vorschau/Liste auftauchen (siehe „Bugs",
   Backlog A12). Siehe Backlog A13.

### Vereinfachungs-Interview (2026-12-05)

**Ausgangswunsch:** Die Planerstellung möglichst vereinfachen. Ein Tipp auf den Button zeigt
zuerst eine Auswahl (Schutz vor versehentlichem Generieren); der Plan entsteht aus den
vorhandenen Rezepten als gute, gesunde Mischung; die Fleisch/Fisch/Gemüse-Regler bleiben, aber
versteckt; nach dem Erstellen lassen sich per Knopfdruck Alternativen holen (Beispiel:
Kartoffelsalat ersetzen); alles in der bestehenden Wochenansicht; vorher festgesetzte Rezepte
(Beispiel: Bratkartoffeln) werden nicht überschrieben. Drei Runden per `AskUserQuestion`.

9. Was erscheint nach dem Tipp auf „Plan erstellen"?

   **Antwort:** Auswahl mit zwei Wegen — „Freie Tage füllen" (Geplantes bleibt) oder „Woche neu
   planen" (alles außer Festgesetztem wird ersetzt) —, jeweils mit Anzahl betroffener Tage,
   dazu Abbrechen.

10. Wo landet der fertige Plan?

    **Antwort:** Direkt in der Woche, Hinweisleiste mit „Rückgängig". Das Vorschlagsfenster
    entfällt.

11. Wie tauscht man ein Rezept gegen eine Alternative?

    **Antwort:** Tausch-Knopf an jedem Rezept, direkt in der Wochenübersicht; jeder Tipp bringt
    das nächste passende Rezept, mit „Rückgängig".

12. Woran orientiert sich die Alternative?

    **Antwort:** Gleiche Art bevorzugt (Fisch → Fisch, Veggie → Veggie); gibt es keins, ein
    Rezept, das die Regler einhält.

13. Wie werden Rezepte festgesetzt?

    **Antwort:** **Schloss pro Rezept** — bewusst gegen die empfohlene Tages-Variante. Braucht
    ein neues Feld `WeekplanRecipeEntity.isLocked`, Room-Migration und Server-Anpassung.

14. Wo liegen die Fleisch/Fisch/Veggie-Regler?

    **Antwort:** Eingeklappt im Erstellen-Dialog hinter „Regeln anpassen"; die Regler-Karte in
    der Wochenansicht entfällt.

15. Soll die gesunde Mischung mindestens ein Fischgericht enthalten?

    **Antwort:** Ja, mindestens 1× Fisch pro Woche, sofern Fischrezepte vorhanden sind; der
    Fisch-Regler bleibt die Obergrenze.

16. Was passiert mit dem Würfel „Tag neu generieren"?

    **Antwort:** Entfällt, der Tausch-Knopf am Rezept übernimmt.

17. Was passiert mit dem bisherigen Tages-Schloss?

    **Antwort:** Entfällt. Bestehende Tagessperren werden beim Update auf die Rezepte des Tages
    übertragen, nichts geht verloren. Tage, die gar nicht geplant werden sollen, laufen weiter
    über „Kein Kochen".

18. „Woche neu planen" trifft einen Tag mit festem und losem Rezept (Bratkartoffeln mit
    Schloss + Spiegelei ohne) — was passiert?

    **Antwort:** Nur das Feste bleibt; lose Rezepte dieses Tages werden entfernt, nichts Neues
    kommt dazu — der Tag gilt durch das feste Rezept als geplant.

19. Bekommen selbst hinzugefügte Rezepte automatisch ein Schloss?

    **Antwort:** Nein, geschützt ist nur, was man ausdrücklich festsetzt.

20. Wo sitzt das Schloss?

    **Antwort:** Neben dem Tausch-Knopf in jeder Rezeptzeile der Wochenübersicht (auch im
    aufgeklappten Tag); bei festem Rezept ist der Tausch-Knopf ausgeblendet.

**Ohne Rückfrage entschieden** (Begründung jeweils unter „Entscheidungen"): die vier
Generator-Fehler oben werden mitbehoben; „Letzte Woche übernehmen" bleibt im Überlaufmenü,
läuft aber über denselben Weg (beachtet Schlösser, übernimmt alle Rezepte des Tages, mit
„Rückgängig"); die Hinweisleiste nach dem Erstellen zeigt „Rückgängig" statt „Zur
Einkaufsliste" (der Einkaufswagen oben bleibt); geplant wird wie bisher der eingestellte
Zeitraum (7/10/14 Tage ab Montag).

### Interview Verschieben und Folgewoche (2026-12-06)

**Ausgangswunsch:** Ein Rezept im Wochenplan per Knopfdruck an denselben Wochentag der
nächsten Woche verschieben. Dazu der wiederkehrende Fehler, dass in einer zu planenden Woche
Tage der Folgewoche auftauchen (A18). Beides gehört zusammen: Verschieben legt Tage in der
Folgewoche an und würde den Fehler sonst jedes Mal auslösen. Drei Runden per `AskUserQuestion`.

21. Welcher Planungszeitraum ist eingestellt?

    **Antwort:** 7 Tage.

22. Wird „+ Tag" (einzelne Woche um einen Tag verlängern) genutzt?

    **Antwort:** Ja, ab und zu — bleibt, angehängte Tage werden ausdrücklich gemerkt.

23. Was macht der neue Knopf mit dem Rezept?

    **Antwort:** Verschieben: aus dieser Woche weg, am selben Wochentag der nächsten Woche
    dazu, mit „Rückgängig".

24. Wo sitzt der Knopf?

    **Antwort:** Eigener Knopf neben dem Tausch-Knopf — ein Tipp; auf schmalen Handys bricht
    die Knopfzeile um.

25. Welche Tage zeigt eine Woche?

    **Antwort:** Montag plus eingestellter Zeitraum, dazu nur die Tage, die in genau dieser
    Woche mit „+ Tag" angehängt wurden. Tage der Folgewoche erscheinen nie von selbst.

26. Ein angehängter Tag (z. B. der Montag nach dem Sonntag) ist zugleich ein Tag der
    Folgewoche — wo erscheint er?

    **Antwort:** In beiden Wochen; es ist derselbe Tag mit denselben Rezepten.

27. Am Zieltag ist „Kein Kochen" markiert — was passiert beim Verschieben?

    **Antwort:** Trotzdem verschieben; die Markierung „Kein Kochen" wird aufgehoben.

28. Wird das verschobene Rezept am Zieltag festgesetzt?

    **Antwort:** Ja, automatisch mit Schloss — bewusste Ausnahme zu Frage 19, weil „Woche neu
    planen" es sonst in der nächsten Woche wieder entfernen würde.

29. Am Zieltag steht schon ein Rezept — was passiert?

    **Antwort:** Dazulegen; der Tag hat danach zwei Rezepte.

30. Füllt „Plan erstellen" auch angehängte Tage?

    **Antwort:** Ja; die Wochengrenzen gelten für alle angezeigten Tage.

31. Lässt sich ein angehängter Tag wieder entfernen?

    **Antwort:** Ja, „Tag abhängen": der Tag verschwindet aus dieser Woche, bleibt mit seinen
    Rezepten in der Folgewoche.

**Ohne Rückfrage entschieden** (Begründung jeweils unter „Entscheidungen"): Verschieben zeigt
eine Hinweisleiste mit „Rückgängig" (wie A17), die Mahlzeit (Frühstück/Mittag/…) wandert mit;
gemerkt wird ein angehängter Tag über das Montagsdatum seiner Woche (neue Spalte am Tag, Sync
App + Server); „Abhängen" gibt es nur am letzten angehängten Tag; Verlängerungen von vor dem
Update kennt die App nicht — solche Tage erscheinen danach nur noch in ihrer eigenen Woche;
bei 10/14 Tagen überlappen die Wochen wie bisher.

### Interview Tage aufklappen (2026-12-06)

**Ausgangswunsch:** „Innerhalb des Wochenplanes möchte ich die einzelnen Tage auf und zu
klappen können." Heute ist immer genau ein Tag „ausgewählt" und zum Bearbeiten offen
(`WeekplanViewModel._selectedDayId`); er lässt sich nicht wieder schließen, alle anderen Tage
zeigen ihre Rezepte mit Bild und drei Knöpfen. Teil derselben Runde wie das
[Sterne-Interview der Rezepte](../rezepte/plan.md) (Fragen 9–13): Die Daumen im aufgeklappten
Tag entfallen, der Planer rankt nach Sternen — umgesetzt unter rezepte A11.

32. Was zeigt ein zugeklappter Tag?

    **Antwort:** **Kopfzeile + Rezeptnamen** — Tag, Datum, Marken und darunter die
    Rezeptnamen in einer Zeile, ohne Bild und ohne Knöpfe. Aufgeklappt ist der Tag komplett
    bearbeitbar wie heute der ausgewählte.

33. Wie viele Tage dürfen gleichzeitig offen sein?

    **Antwort:** **Beliebig viele**; ein Tipp auf die Kopfzeile klappt den Tag auf oder zu.

34. Welche Tage sind offen, wenn der Wochenplan geöffnet oder die Woche gewechselt wird?

    **Antwort:** **Alle zu.** Solange die App läuft, bleiben geöffnete Tage offen, auch nach
    dem Wechsel in einen anderen Reiter.

**Ohne Rückfrage entschieden** (Begründung unter „Entscheidungen"): Nur die Kopfzeile schaltet
um, ein Pfeil zeigt den Zustand; Extras und Notiz erscheinen nur im offenen Tag; ein leerer
zugeklappter Tag zeigt „Noch nichts geplant"; Schloss-, Tausch- und Verschiebe-Knopf gibt es
nur noch im offenen Tag (die eingeklappte Vorschau mit Knöpfen aus A19 entfällt); Wochenwechsel
klappt alles zu, ein abgehängter oder gelöschter Tag verliert seinen Offen-Zustand.

## Ziele

- „KI-Wochenplan"-Framing entfernt (Doku + totes String), Feature bleibt lokal wie es ist.
- Süßspeisen tauchen nicht mehr als Abendessen-Vorschlag auf.
- Neuwürfeln respektiert dieselben Regeln wie die Erstplanung.
- Ankerrezepte sind im UI erreichbar — Sperren und Tages-Reroll direkt in der Tageskarte.
- Ein dritter/frei definierbarer Tagesmarker ist verfügbar.
- Vorlagen-Feature ist vollständig entfernt statt halb fertig im Code zu liegen.
- Export nimmt Extra-Einträge mit; Standardliste ist vorbelegt, Produkte einzeln abwählbar vor
  der Übernahme.
- Mehrere Rezepte pro Mahlzeit möglich, dezent farblich nach Mahlzeitentyp unterschieden.
- Eine einzelne Woche lässt sich schnell und einmalig kürzen (Tage als „kein Kochen" markieren)
  oder verlängern, ohne die globale 7/10/14-Tage-Einstellung zu ändern.
- Plan erstellen ist zwei Tipps entfernt und nie versehentlich: Auswahl „Freie Tage füllen" /
  „Woche neu planen", Ergebnis direkt in der Woche, jederzeit „Rückgängig".
- Eine Woche zeigt nur ihre eigenen Tage: Zeitraum ab Montag plus selbst angehängte Tage —
  Export, Wochenbilanz und Planung zählen nichts aus der Folgewoche mit.
- Ein Rezept wandert mit einem Tipp an denselben Wochentag der nächsten Woche, festgesetzt
  und mit „Rückgängig".
- Die Woche ist auf einen Blick lesbar: zugeklappte Tage zeigen nur Kopfzeile und
  Rezeptnamen, jeder Tag klappt einzeln auf und zu, mehrere gleichzeitig.
- Jedes eingeplante Rezept lässt sich per Knopf festsetzen oder gegen eine passende
  Alternative tauschen — ohne Vorschlagsfenster und ohne Tag aufzuklappen.
- Die Mischung ist nachvollziehbar gesund: Kaloriengrenze pro Portion, Fleisch- und
  Fisch-Obergrenze, Mindestanzahl Veggie, mindestens einmal Fisch, saisonpassend.

_Ziel zu Frage 7 (Mehrwochen-Ansicht) nach der Anschlussrunde._

## Backlog

Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

- [x] **A1** — Vorlagen-Feature ersatzlos ausbauen (Nutzerentscheidung, nicht sync-fähig machen):
      `WeekplanTemplateEntity`, `WeekplanTemplateEntryEntity`, `WeekplanTemplateDao`,
      `WeekplanTemplateRepository.kt`, `TemplateSheet` in `WeekplanScreen.kt`, zehn Strings
      (`strings.xml:255-285`), Room-Migration zum sauberen Entfernen der Tabellen · M · Impact
      niedrig — **umgesetzt:** alle vier Dateien gelöscht (Entities, DAO, Repository),
      `saveCurrentWeekAsTemplate`/`applyTemplate`/`deleteTemplate`/`templates`-StateFlow aus
      `WeekplanViewModel.kt` entfernt, `TemplateSheet`-Composable (nie aufgerufen, bestätigt vor
      dem Löschen) aus `WeekplanScreen.kt` entfernt, alle zehn Vorlagen-Strings aus
      `strings.xml` entfernt (verifiziert, nicht aus dem alten Zeilenbereich übernommen — lagen
      inzwischen verstreut statt am Stück), DI-Provider in
      `DatabaseModule.kt` entfernt. Anders als bei den Nutri-Score-Spalten (siehe naehrwerte A3)
      hier eine echte Room-Migration (30→31 existierte schon, jetzt 31→32) mit `DROP TABLE IF
      EXISTS` für `weekplan_templates`/`weekplan_template_entries` — folgt dem bereits
      etablierten Muster aus `MIGRATION_29_30` (verwaiste Tabellen ohne Entity/DAO), weil hier
      im Gegensatz zum Nutri-Score-Fall zwei komplette Tabellen und keine Sync-Anbindung
      betroffen waren, die entfernt werden konnte, ohne andere Spalten/Tabellen anzufassen.
- [x] **A2** — `anchorDays[day.id]!!` gegen fehlenden Schlüssel absichern · S · Impact hoch —
      **umgesetzt:** Einzel-Lookup in eine lokale `val` gehoben statt doppeltem
      `in`-Check + `!!`-Zugriff (`WeekplanViewModel.kt`, Zeile war inzwischen auf 567
      gewandert)
- [x] **A3** — `!!` in `WeekplanScreen.kt` auflösen · S · Impact mittel — **umgesetzt:** war
      `exportPicker!!` (nicht `anchorDays`, das ist A2 in `WeekplanViewModel.kt`), lokale `val`
      statt `!!`
- [x] **A4** — `key`-Parameter in `WeekplanScreen.kt` und `WeekplanRecipePickerScreen.kt`
      ergänzen · S · Impact mittel — **umgesetzt:** `extraSuggestions` bzw. `allTags`, beide
      `key = { it }`
- [x] **A5** — Unit-Tests für Constraint-Auswertung und `weekBalance` · M · Impact hoch —
      **umgesetzt (2026-09-01):** Beide Funktionen lebten bisher inline in `WeekplanViewModel`
      mit direktem DAO-Zugriff (Constraint-Filter: bedingter `recipeDao.allActiveIngredients()`-
      Aufruf; `weekBalance`: `weekplanDao.recipesForDay()` je Tag in der `combine`-Lambda) —
      für echte Unit-Tests ohne Room als reine Top-Level-Funktionen ausgelagert (gleiches
      Verhalten, keine Logikänderung): `filterCandidateRecipes()` bekommt die Zutaten als bereits
      geladene `Map<String, List<String>>` durchgereicht (der `private suspend fun
      applyRecipeFilters()`-Wrapper holt sie weiterhin nur bei Bedarf) und ein optionales
      `today: LocalDate`-Argument, damit der Saison-Filter im Test ein festes Datum nutzt statt
      vom Kalendertag abzuhängen; `computeWeekBalance()` nimmt die Tag→Rezepte-Zuordnung als
      bereits geladene `Map` entgegen. `WeekplanFiltersTest.kt`, 14 Tests: mealSlot-Filter
      (nur lunch/dinner, Fallback+Warnung wenn leer), Allergen-Filter (Ausschluss, Fallback+
      Warnung wenn er alles leeren würde, kein Effekt ohne ausgeschlossene Allergene),
      Kcal-Budget (unbewertete Rezepte immer behalten), Saison-Filter (aktuelle Saison +
      „ganzjährig" + unbewertet, Fallback wenn er alles leeren würde), Protein-Zählung über
      mehrere Tage, unbekannte `recipeId` zählt als „other", englische/deutsche Synonyme
      case-insensitive, leere Woche → Nullen.
- [x] **A6** — **Filterlogik in einem Griff** (2026-08-30 mit dem früheren A7 zusammengelegt,
      weil beide dieselbe Stelle anfassen und A7 ohnehin die gemeinsame Funktion verlangte):
      1. mealSlot-Filter in `generateWeekplan()` von „nicht breakfast/snack" auf „ausschließlich
         lunch/dinner" verschärfen ODER `meal_slot` im Klassifikations-Prompt
         (`server/app/ai.py:46`) um `"dessert"` erweitern und ausschließen; Default `"other"`
         bei nie klassifizierten Rezepten ebenfalls ausschließen — behebt den
         Süßspeisen-als-Abendessen-Bug.
      2. Die Filter in eine gemeinsame Funktion ziehen und `regenerateDay()` darauf umstellen,
         das aktuell vier der Filter überspringt (Allergene, Kcal, Saison, mealSlot).
      Nach A16 umsetzen, dann entfällt der Nutri-Score-Filter von selbst · M · Impact hoch —
      **umgesetzt:** neue private Funktion `applyRecipeFilters()` in `WeekplanViewModel.kt`,
      gemeinsam genutzt von `generateWeekplan()`, `regenerateDay()` und
      `regenerateProposalDay()`. mealSlot-Filter von Blockliste (nur breakfast/snack raus) auf
      Positivliste (nur lunch/dinner rein) umgestellt — behebt den Süßspeisen-Bug auch für
      `"other"`, ohne auf eine Prompt-Änderung angewiesen zu sein. Saison-Filter ist jetzt
      echter Hard-Filter statt in zwei der drei Pfade wirkungsloser Präferenz. A16 (Nutri-Score
      entfernen) ist noch **nicht** umgesetzt — beim Nachgehen bestätigt, `minNutriScore` ist
      weiterhin voll verdrahtet, keine Altannahme mehr übernommen; der Filter bleibt deshalb
      vorerst in `applyRecipeFilters()` erhalten und fällt mit A16 automatisch weg. Kompiliert
      erfolgreich.
- **A7** — → **in A6 aufgegangen** (2026-08-30). Verweise auf A7 bleiben gültig, die Arbeit
      steckt dort.
- [x] **A8** — Constraints-Dialog vergrößern/direkter ins Wochenplan-UI integrieren; Richtung:
      recherchiertes Muster (Sperren + Tages-Reroll direkt in der Tageskarte statt Extra-Dialog),
      siehe A10 · L · Impact mittel — **umgesetzt:** Das inhaltliche Kernproblem hinter A8
      (ungeeignete KI-Vorschläge, Süßspeisen als Abendessen) war schon durch A6 behoben — A8 blieb
      damit ein reines UI-Problem: `ConstraintsEditorSheet` war ein `ModalBottomSheet`, nur über
      das Tune-Icon erreichbar, komplett vom restlichen Wochenplan abgekoppelt („separates
      Sheet" laut Interview-Kritik). Ersetzt durch `ConstraintsPanel`, eine Karte fest in der
      Wochenplan-`LazyColumn` (zwischen Wochennavigation und Bilanzzeile) statt eines Overlays.
      Eingeklappt zeigt sie eine Kompaktzeile mit allen aktiven Grenzwerten auf einen Blick
      (🥩≤/🐟≤/🥬≥/🔥≤) — vorher waren diese Werte komplett unsichtbar, solange man den Dialog
      nicht öffnete. Tippen auf die Karte oder das Tune-Icon (jetzt Toggle statt Dialog-Öffner)
      klappt den vollen Editor (Slider, Bio-Switch, Allergie-Chips — Inhalt unverändert) direkt
      darunter auf. `rememberModalBottomSheetState`/`ModalBottomSheet`-Wrapper entfernt, Inhalt in
      `ConstraintsEditorContent` ausgelagert. Keine Datenmodell- oder ViewModel-Änderung nötig,
      reines UI-Refactoring.
- [x] **A16** — `WeekplanConstraintsEntity.minNutriScore` entfernen: Nutri-Score verschwindet laut
      [naehrwerte](../naehrwerte/plan.md) A3 komplett aus der App, der Generierungs-Filter in
      `WeekplanRepository.kt`/`WeekplanViewModel.kt` wird damit hinfällig · S · Impact mittel —
      **umgesetzt:** zusammen mit naehrwerte A3. `applyRecipeFilters()` hat keine
      Nutri-Score-Stufe mehr (Saison-Filter greift jetzt direkt nach dem Kcal-Filter), Min-
      Nutri-Score-Auswahl aus dem `ConstraintsEditorSheet` entfernt, `saveConstraints()` ohne
      `minNutriScore`-Parameter. Die Room-Spalte selbst bleibt bestehen (siehe naehrwerte A3).
- [x] **A9** — Totes String-Resource `weekplan_ai_generate` entfernen · S · Impact niedrig —
      **umgesetzt:** Zeile aus `strings.xml` entfernt (verifiziert unbenutzt). Den zweiten Teil
      („KI"-Framing aus `development_plan.md` tilgen) bewusst nicht angefasst —
      `development_plan.md` ist laut README ein Historie-Dokument, kein aktueller Stand;
      rückwirkendes Umschreiben verzerrt die Historie eher, als dass es nützt.
- [x] **A10** — Ankerrezepte anbinden: `generateWithAnchors` im UI erreichbar machen, orientiert
      am Lock+Reroll-Muster (Sperr-Icon und Reroll-Icon direkt in `DayCard`) · L · Impact hoch —
      **umgesetzt:** Reroll-Icon (`Icons.Filled.Refresh`) gab es in `DayCard` bereits, verdrahtet
      auf `WeekplanViewModel.regenerateDay()`. `generateWithAnchors(startDate)` war jedoch
      totes Fassaden-Wrapping — rief nur `generateWeekplan()` auf und ignorierte den Parameter;
      ersatzlos entfernt statt "erreichbar gemacht", da kein eigenständiger Mechanismus dahinter
      steckte. Stattdessen den bisher impliziten Anker-Mechanismus ("jeder Tag mit Rezept bleibt
      bei `generateWeekplan()` automatisch stehen") durch ein explizites Sperr-Flag ersetzt:
      neue Spalte `WeekplanDayEntity.isLocked` (Room-Migration 33→34 `ALTER TABLE weekplan_days
      ADD COLUMN isLocked`, DB jetzt v34), volle Sync-Anbindung (`WeekplanDayDto.isLocked`,
      `SyncEngine`-Mapper, Server `db.py`/`models.py`/`sync.py`). Schloss-Icon (`Icons.Filled.Lock`
      / `LockOpen`) neben Skip-Icon in `DayCard`, toggelt über neue `WeekplanViewModel.toggleLocked()`.
      Verhaltensänderung bewusst so gewählt (recherchierter Standard „lock meals you like and
      regenerate the rest"): `generateWeekplan()` überschreibt jetzt auch bereits befüllte,
      aber ungesperrte Tage — vorher blieb jeder Tag mit Rezept automatisch unangetastet, was
      "Woche neu generieren" bei einer teilbefüllten Woche faktisch nutzlos machte. Der Nutzer
      sieht die volle Zuordnung vor dem Übernehmen im `ProposalSheet` (Review-Schritt existierte
      schon), kein blindes Überschreiben. Reroll (`regenerateDay`, `regenerateProposalDay`)
      respektiert die Sperre ebenfalls (kein Effekt auf gesperrte Tage, Icon in `DayCard`
      und `ProposalSheet` entsprechend deaktiviert/ausgeblendet). Nebenbei entdeckt und
      behoben: `WeekplanDayRecord` in `server/app/models.py` hatte `is_skipped` nie deklariert,
      obwohl `TABLE_COLUMNS`/`sync.py` die Spalte längst führten — jeder Push eines
      `weekplan_days`-Datensatzes wäre an der NOT-NULL-Constraint gescheitert (`rec_dict.get(c)`
      liefert `None` für ein nicht deklariertes Pydantic-Feld). Ergänzt, zusammen mit `is_locked`.
- [x] **A11** — Nur noch der weitergehende Teil: nutzerdefinierte, frei anlegbare Tagesmarker
      (über „Auswärts/kein Kochen" hinaus). Der Basisfall ist durch A15 abgedeckt. Braucht
      eigene Rückfrage zum Datenmodell (Tag-artiges System) vor der Umsetzung · L · Impact
      niedrig — **umgesetzt (2026-09-01):** Rückfrage per `AskUserQuestion` ergab die
      Nutzerentscheidung „Wiederverwendbare Marker-Bibliothek" (statt Freitext-Tag oder festem
      Enum) — ein neues Muster in dieser Codebase, das erstmals eine echte n:m-Beziehung über
      eine separate Zuordnungstabelle abbildet (bisherige „Bibliotheken" wie `QuickEmojiEntity`
      sind reine Einzeltabellen ohne Fremdreferenz). Neue Entities `WeekplanDayMarkerEntity`
      (id, name, color als Hex-String `"#RRGGBB"` für plattformübergreifende Sync-Portabilität,
      updatedAt/deleted/dirty) und `WeekplanDayMarkerAssignmentEntity` (id, weekplanDayId,
      markerId, updatedAt/deleted/dirty) in `AppDatabase.kt` (`MIGRATION_35_36`, Version 36).
      `WeekplanDao.kt`: `observeMarkers()`, `observeMarkerAssignmentsForDays()`,
      `findMarkerAssignment()`, `upsertMarker(s)`, `upsertMarkerAssignment(s)`,
      `dirtyMarkers()`/`dirtyMarkerAssignments()`, `clearMarkerDirty()`/
      `clearMarkerAssignmentDirty()`. Voll an den Sync angebunden (`SyncDto.kt`, `SyncEngine.kt`
      mit `toEntity()`/`toDto()`-Mapperpaaren, Server-Pendant in `db.py`/`models.py`/`sync.py`
      inkl. zweier neuer Tabellen `weekplan_day_markers`/`weekplan_day_marker_assignments`).
      `WeekplanRepository.kt` kapselt CRUD (`createMarker`/`updateMarker`/`deleteMarker`,
      kein Cascade-Delete der Zuordnungen beim Löschen eines Markers — konsistent mit dem
      bestehenden Muster bei `StoreRepository.deleteStore()`) und `toggleMarkerOnDay()`.
      Verwaltung der Marker-Bibliothek (Name + Farbe aus fester Swatch-Palette,
      `ui/components/DayMarker.kt` mit `dayMarkerColors`/`parseMarkerColor`/`DayMarkerChip`)
      unter Einstellungen → Erweitert (`SettingsScreen.kt`/`SettingsViewModel.kt`), analog zu
      Schnellbuttons aber bewusst hinter „Erweitert" versteckt (seltener genutztes,
      organisatorisches Feature statt täglich gebrauchtes). Zuweisung zu Tagen direkt im
      `WeekplanScreen.kt`/`DayCard`: zugewiesene Marker als `DayMarkerChip` (Farbe + Name, nie
      Farbe allein — ux-accessibility Regel 7) immer sichtbar im Tageskopf, plus `FilterChip`-
      Auswahl-Reihe im ausgeklappten Tag zum Zu-/Abwählen. `WeekplanViewModel.kt`:
      `allMarkers`/`weekMarkers` (StateFlow, löst `markerId` über die Bibliothek auf, Muster wie
      `weekRecipes`/`weekExtras`), `createMarker`/`updateMarker`/`deleteMarker`/
      `toggleMarkerOnDay`.
- [x] **A12** — **Export in die Einkaufsliste überarbeiten** (2026-08-30 mit dem früheren A13
      zusammengelegt — ein Ablauf, eine Umsetzung):
      1. Extra-Einträge (`WeekplanExtraEntity`) in `exportToShoppingList()`
         (`WeekplanRepository.kt:94-113`) mit exportieren, aktuell nur Rezept-Zutaten.
      2. Vorschau vor dem Übernehmen: alle Produkte (inkl. der Extras aus Schritt 1) zeigen,
         einzeln abwählbar; Listen-Rückfrage bleibt bestehen, aber mit der Standardliste
         vorbelegt statt neutral zu starten · M · Impact hoch — **umgesetzt:** Export in
         `WeekplanRepository.kt` in „Collect (pure) + Apply (write)" aufgeteilt —
         `collectExportItems()` liest jetzt zusätzlich `weekplanDao.extrasForDay()` (neuer
         Typ `WeekplanExportItem`), `applyExportItems()` schreibt erst nach Bestätigung.
         `WeekplanViewModel` hält den Zwischenstand in `ExportPreviewState` (`items`, `listId`,
         `deselected`), neue Funktionen `startExportPreview`/`toggleExportItem`/
         `confirmExportPreview`/`cancelExportPreview`. `WeekplanScreen.kt`:
         `ShoppingListPickerDialog` wählt jetzt per `RadioButton` vor (Standardliste als
         Vorauswahl über `defaultShoppingListId`) statt sofort feuernder Zeilen, neue
         `ExportPreviewDialog` (Checkbox-Zeilen im `IngredientCheckRow`-Muster aus
         `RecipeCookScreen.kt`) zeigt alle Positionen abwählbar vor dem Schreiben. Kompiliert
         erfolgreich.
- **A13** — → **in A12 aufgegangen** (2026-08-30). Verweise auf A13 bleiben gültig, die Arbeit
      steckt dort.
- [x] **A14** — Mahlzeiten-Tag je `WeekplanRecipeEntity`-Eintrag (mehrere Rezepte pro Mahlzeit
      möglich, `position` existiert bereits als Sortierbasis), dezente Material-3-Tonfarbe je
      Mahlzeitentyp plus Textlabel (nie Farbe allein, siehe
      [ux-accessibility](../../guidelines/ux-accessibility.md) Regel 7); Room-Migration nötig ·
      L · Impact mittel — **umgesetzt:** neues Feld `WeekplanRecipeEntity.mealSlot` (leer = kein
      Slot gesetzt), Room-Migration 34→35, volle Sync-Anbindung (App + Server, gleiches Muster
      wie zuvor bei `isLocked`). Wiederverwendet die bereits vorhandenen `MealSlots`-Konstanten
      und `mealSlotLabel()` aus `ui/components/MealSlot.kt` (bisher nur für die
      KI-Klassifikation des Rezepts selbst genutzt) statt ein zweites Vokabular einzuführen.
      Neue `MealSlotBadge` in `WeekplanScreen.kt`: dezente M3-Tonfarbe je Slot
      (`tertiaryContainer`/`primaryContainer`/`secondaryContainer`/`surfaceVariant` für
      Frühstück/Mittag/Abend/Snack) **immer mit Textlabel**, nie Farbe allein. In der
      aufgeklappten Tagesansicht (`RecipeItemRow`) antippbar mit Auswahlmenü inkl. „Kein Slot"
      zum Zurücksetzen; in der Wochenübersicht (`DayPreviewRecipeRow`) rein lesend und nur
      sichtbar, wenn ein Slot gesetzt ist (kein Zusatzrauschen bei unklassifizierten Einträgen).
      **Nicht auf einem Emulator getestet** (keine laufende Android-Umgebung in dieser Session)
      — die Tonfarben-Zuordnung sollte vor dem nächsten Release einmal visuell in hell und
      dunkel geprüft werden.
- [x] **A15** — Woche einmalig anpassen (Nutzerwunsch, nicht aus dem Interview): neues Feld
      `isSkipped` auf `WeekplanDayEntity` (Basisfall von A11 „kein Kochen", gleiches UI-Muster
      wie `isQuickDay`/`isGuestDay`) markiert einen Tag als nicht zu planen — bleibt sichtbar,
      fällt aus KI-Planung/Neuwürfeln und `weekBalance`/`weekNutrition` raus; hat der Tag schon
      ein Rezept, erst Warnung, dann beim Bestätigen entfernen. Dazu „+ Tag"-Aktion zum
      einmaligen Verlängern einer bestimmten Woche (bis 14 Tage), ohne die globale Einstellung
      zu ändern; behebt dabei den oben genannten Anzeige-Bug (dynamisches statt festes
      7-Tage-Fenster) · L · Impact hoch — **umgesetzt:** Room-Migration 30→31, `WeekplanDao`
      (`setSkipped`), `WeekplanRepository` (`clearDay`/`setSkipped`, `deleteDay` darauf
      umgestellt), `WeekplanViewModel` (`days`-Fenster auf 14 Tage, `toggleSkipped`,
      `addDayToWeek`, `canExtendWeek`, Ausschluss in `generateWeekplan`/`regenerateDay`),
      `WeekplanScreen` (Badge, Toggle, Bestätigungsdialog, „+ Tag"-Button), Sync
      (`SyncDto`/`SyncEngine`/`server/app/db.py`/`server/app/sync.py`). Kompiliert erfolgreich.
- [x] **A17** — **Planerstellung vereinfachen** (Vereinfachungs-Interview 2026-12-05, Fragen
      9–20): Erstellen-Sheet mit „Freie Tage füllen"/„Woche neu planen" und eingeklappten
      Regeln statt Sofort-Generierung; Ergebnis direkt in die Woche mit „Rückgängig" statt
      `ProposalSheet`; Schloss + Tausch-Knopf pro Rezept (neues Feld
      `WeekplanRecipeEntity.isLocked`, Migration 36→37 überträgt Tagessperren, Sync App +
      Server); Tages-Schloss, Tages-Würfel und Regler-Karte entfallen; ein reiner, getesteter
      Planer (`WeekplanPlanner.kt`) ersetzt die drei duplizierten Auswahl-Algorithmen; behebt
      die Generator-Fehler vom 2026-12-05 (kcal pro Portion, Fisch-Limit, Saison, Sperren mit
      mehreren Rezepten, „Letzte Woche übernehmen", Alphabet-Vorzug bei Gleichstand);
      mindestens 1× Fisch · L · Impact hoch —
      Schritt-für-Schritt-Plan: [A17-wochenplan-vereinfachen.md](A17-wochenplan-vereinfachen.md)
      — **umgesetzt:** Task 1: Room 36→37 (`WeekplanRecipeEntity.isLocked`, `MIGRATION_36_37`
      überträgt Tagessperren auf die aktiven Rezepte, `37.json`), Sync App + Server (`SyncDto`,
      `SyncEngine`, `server/app/db.py`/`models.py`/`sync.py`). Task 2–4: neuer reiner Planer
      `ui/weekplan/WeekplanPlanner.kt` (Kandidatenfilter mit kcal pro Portion und Saisonfilter
      nur im Sommer/Winter, `planTargets`/`planPreview`/`previousWeekChange`, `planWeek` und
      `pickAlternative` mit Fleisch-/Fisch-Obergrenzen, Veggie-Mindestwert, mindestens 1× Fisch,
      Mischen vor dem Sortieren, `SwapHistory`) und `data/model/WeekplanPlanChange.kt`. Task 5:
      `WeekplanDao`/`WeekplanRepository` (`recipesForDays`, `setRecipeLocked`, `applyPlanChange`,
      `replaceRecipe`, `undo` mit frischem Zeitstempel). Task 6: `WeekplanViewModel`
      (`createPlan`, `swapRecipe`, `toggleRecipeLock`, `undo`, `repeatLastWeek` direkt in die
      Woche, `WeekplanEvent`). Task 7: `WeekplanScreen` (Erstellen-Sheet mit eingeklappten
      Regeln, Schloss und Tausch-Knopf je Rezept, Hinweisleiste mit „Rückgängig"); entfernt:
      `ProposalSheet`, Regler-Karte, Tages-Schloss, Tages-Würfel, Lade-Overlay,
      `WeekplanAssignmentDto`, alte Texte. Tests: `WeekplanFiltersTest` (16),
      `WeekplanPlannerTest` (21), `WeekplanRepositoryPlanTest` (5), `SyncEngineTest`,
      `server/tests/test_sync_weekplan_lock.py` (2); 159 App-Tests grün, Lint ohne
      Wochenplan-Befund. Abschluss-Review (2026-12-06): Hinweisleiste über die
      Navigationsleiste gehoben (sonst war „Rückgängig" verdeckt), Knopfzeile im aufgeklappten
      Tag bricht auf schmalen Handys um, Fleisch/Fisch/Veggie-Zeile folgt Planen, Tauschen und
      „Rückgängig" (Tests `BottomNavigationOverlapTest`, `WeekplanViewModelBalanceTest`; 161
      App-Tests grün). Gerätetest (Plan Task 7, Step 7, auch auf einem 360-dp-Handy) steht aus.
      Den Server vor dem App-Update ausrollen (`cd server && make deploy`), danach alle Handys
      zeitnah aktualisieren — eine alte App-Version kennt das Schloss pro Rezept nicht.
      Offen aus dem Review (klein): Tauschen schreibt den alten Zeilenstand zurück (paralleles
      Schloss geht verloren); kein Schutz gegen Doppeltippen, Plan/Rückgängig nicht in einer
      Transaktion; Verlaufseinträge zurückgenommener Pläne bleiben (gekocht doppelt gezählt);
      nur die erste Planer-Warnung wird gezeigt, Warntexte fest im Code; Regeln im Sheet ohne
      Speichern, wenn beide Knöpfe gesperrt sind; „Vorwoche hat keine Rezepte" auch bei lauter
      festen Tagen; ungenutzte Imports in `WeekplanScreen.kt`; `SyncEngine` löscht Dirty-Flags
      nur per Id (alle Tabellen).
- [x] **A18** — Folgewoche nicht mehr in der aktuellen Woche anzeigen (siehe „Bugs", Fund vom
      2026-12-05): Das 14-Tage-Fenster aus A15 zeigt bereits angelegte Tage der nächsten Woche
      mit an; Export „ganze Woche", `weekBalance` und `weekNutrition` zählen sie mit.
      Entschieden im Folgewochen-Interview (Fragen 21–22, 25–26, 30–31): eine Woche zeigt
      Montag + eingestellten Zeitraum plus die Tage, die mit „+ Tag" an genau diese Woche
      angehängt wurden (neue Spalte `WeekplanDayEntity.appendedToWeek` = Montagsdatum, Room
      38, Sync App + Server); angehängte Tage erscheinen auch in der Folgewoche, werden
      mitgeplant und lassen sich am Ende wieder „abhängen" · M · Impact hoch
      **umgesetzt:** Room 37→38 (`WeekplanDayEntity.appendedToWeek`, Sync App + Server:
      `SyncDto`/`SyncEngine`/`db.py`/`models.py`/`sync.py`, Test `test_sync_weekplan_appended.py`),
      neue reine Funktionen in `WeekplanWeek.kt` (`weekDays`, `nextDayToAppend`,
      `lastDetachableDay`), `WeekplanViewModel.days` filtert damit das 14-Tage-Fenster (Export,
      Wochenbilanz, Nährwerte und Planung sehen nur noch die eigenen Tage), „+ Tag" merkt die
      Woche, neues „Tag abhängen" (`detachDay`), `planningWindow()` = alle angezeigten Tage;
      `WeekplanScreen` mit „Tag abhängen" neben „Tag hinzufügen". Verlängerungen von vor dem
      Update werden nicht erraten.
- [x] **A19** — Rezept in die nächste Woche verschieben (Nutzerwunsch 2026-12-06, Fragen
      23–24, 27–29): Knopf neben dem Tausch-Knopf; das Rezept wandert an denselben Wochentag
      der nächsten Woche, wird dort festgesetzt, legt sich zu vorhandenen Rezepten dazu, hebt
      „Kein Kochen" am Zieltag auf; Hinweisleiste mit „Rückgängig". Setzt A18 voraus, sonst
      taucht der Zieltag in der aktuellen Woche auf · S · Impact mittel
      **umgesetzt:** `WeekplanRepository.moveRecipe` (Zieltag anlegen, „Kein Kochen" aufheben,
      Schloss setzen, hinter vorhandene Rezepte), `WeekplanUndo.reskipDayIds` für „Rückgängig",
      `WeekplanDao.setAppendedToWeek`, `WeekplanViewModel.moveToNextWeek` +
      `WeekplanEvent.Moved`, Verschiebe-Knopf in `RecipePlanActions` (Wochenübersicht und
      aufgeklappter Tag), Hinweisleiste „Auf Dienstag, 15.12. verschoben" mit „Rückgängig".
      Tests: `WeekplanWeekTest`, `WeekplanRepositoryPlanTest`, `WeekplanViewModelWeekTest`.
      Abschluss-Review (2026-12-06): In der eingeklappten Tageskarte steht die Mahlzeit-Marke
      jetzt unter dem Rezeptnamen, sonst blieben bei 360 dp rund 30 dp für den Namen.
      **Gerätetest steht aus** (Plan A18-A19, Task 5, Step 6; zusätzlich: eingeklappte
      Tageskarte auf einem 360-dp-Handy mit drei Knöpfen je Rezept). Server vor dem App-Update
      ausrollen, danach alle Handys zeitnah aktualisieren.
      Seit A20 steht der Verschiebe-Knopf nur noch im aufgeklappten Tag (die zugeklappte Vorschau
      mit Knöpfen entfiel).
      Offen aus dem Review (klein): alte App-Versionen setzen `appended_to_week` beim Sync auf
      leer zurück; „Rückgängig" während eines laufenden Syncs kann ungesendet bleiben (Dirty-Flag
      nur per Id); Nährwerte zählen nach wechselndem Zeitraum evtl. nicht gezeigte Tage; „Rückgängig"
      markiert einen Tag wieder als „Kein Kochen", auch wenn dort inzwischen ein Rezept liegt;
      „Tag hinzufügen" bricht bei zwei Knöpfen auf 360 dp um.
- [x] **A20** — Tage einzeln auf- und zuklappen (Aufklapp-Interview Fragen 32–34): statt eines
      ausgewählten Tages eine Menge offener Tage im ViewModel (`expandedDayIds`, `toggleDay`),
      Start und Wochenwechsel = alle zu. Zugeklappt: Kopfzeile + Rezeptnamen in einer Zeile,
      leer „Noch nichts geplant"; aufgeklappt: wie heute der ausgewählte Tag, aber aus den
      Wochen-Listen (`weekRecipes`/`weekExtras`) statt `weekplanRecipes`/`weekplanExtras`.
      `DayPreviewRecipeRow` entfällt; Schloss/Tausch/Verschieben nur noch im offenen Tag.
      Die Daumen im offenen Tag entfallen mit rezepte A11 · M · Impact hoch
      **umgesetzt (2026-12-07):** `WeekplanViewModel.expandedDayIds`/`toggleDay` ersetzen
      `selectedDayId`/`selectDay` (Wochenwechsel, „Tag abhängen" und Löschen schließen den Tag);
      `DayCard` mit `isExpanded`/`onToggle`: Kopfzeile ist die Tippfläche (≥ 48 dp, Klick-Label
      „Tag aufklappen"/„Tag zuklappen"), der Pfeil sitzt neben dem Datum; zugeklappt eine
      Namenszeile („A · B", höchstens zwei Zeilen) oder „Noch nichts geplant"; `DayPreviewRecipeRow`
      und die Einzeltag-Abfragen `observeRecipesForDay`/`observeExtrasForDay` entfernt. Tests:
      `WeekplanViewModelWeekTest` (zwei neue). **Gerätetest steht aus** (Plan A11, Task 5, Step 6;
      zusätzlich: der offene Tagkopf bei 360 dp — Pfeil, vier Knöpfe und der Tagesname).
      Abschluss-Review (2026-12-07): `WeekplanViewModel.updateNote` schreibt nur noch bei geänderter
      Notiz — offene Tage speichern beim Zuklappen, Wegscrollen und Wochenwechsel, und das bumpte
      `updatedAt`/`dirty` auch ohne Änderung und überschrieb beim Sync fremde Änderungen am Tag
      (Test `saving an unchanged note does not touch the day`); das Feld merkt sich seinen
      Ausgangsstand (`savedNote`) und schreibt nur Eingaben des Nutzers; „Noch nichts geplant"
      erscheint nicht mehr bei einem Tag mit Extras oder Notiz.
      Offen aus dem Review (klein): `DayCard` bekommt `recipeCount`/`extraCount`, benutzt sie nicht;
      der Abstand der Namenszeile ist 4 dp statt der geplanten 6 dp; `prevWeek`/`goToCurrentWeek`
      sind für `expandedDayIds` ungetestet.

Umsetzungsplan (gemeinsam mit rezepte A11/A12 und plattform A6):
[../rezepte/A11-sterne-symbol-tageskarten.md](../rezepte/A11-sterne-symbol-tageskarten.md).

- [x] **A16** — Freier Planungszeitraum statt „+ Tag" (Nutzerwunsch, Bugfix-Runde 2026-09-17):
      behebt die Doppelanzeige der Wochentage und ersetzt den A15-Button · M · Impact hoch —
      **umgesetzt:** neue reine Zeitraum-Logik `data/model/PlanPeriods.kt`
      (`PlanPeriod`, Raster ab Einkaufstag, einmalige Ausnahmen, Ser-/Deserialisierung),
      `AppPreferences` (`planPeriodOverrides`), `WeekplanViewModel`
      (`currentPeriod`/`periodIndex` statt `weekOffset`, `savePeriod`, `ensureWeek` auf den
      Zeitraum umgestellt, `addDayToWeek`/`canExtendWeek` entfernt, `selectDay` als Toggle,
      `generateWeekplan` und `repeatLastWeek` an variable Zeitraumlängen angepasst),
      `WeekplanScreen` (`PeriodPickerDialog`, anklickbares Kopf-Label, „+ Tag" entfernt),
      `PlanPeriodsTest` (8 Fälle). Von der CI verifiziert (Lint, Unit-Tests, `assembleDebug`
      grün, Lauf 87 auf `claude/vibrant-tesla-toy2xn`); lokal in der Session nicht baubar, weil
      `dl.google.com` und damit das Android-SDK dort per Egress-Policy gesperrt sind.
      **Auf einem Gerät noch nicht durchgeklickt.**

- [x] **A17** — Doppelte Tageskarten beim Erweitern eines Zeitraums (Nutzermeldung nach A17-
      Gerätetest, Bugfix-Runde 2026-09-17): Bug in A16 selbst eingeführt. `savePeriod()` legt
      die Tage des neuen Zeitraums per `getOrCreateDay()` an; parallel dazu löst die Änderung
      von `currentPeriod` in `WeekplanScreen` erneut `LaunchedEffect(currentPeriod) {
      ensureWeek() }` aus, das für dieselben neuen Tage denselben Aufruf startet — ohne Sperre
      konnten beide Coroutinen `findDayByDate() == null` sehen, bevor eine von beiden den Tag
      anlegt, wodurch zwei `WeekplanDayEntity`-Zeilen mit demselben `planDate` entstanden (nur
      bei neu hinzukommenden Tagen, nicht bei bereits vorhandenen) · S · Impact hoch —
      **umgesetzt:** `WeekplanRepository.getOrCreateDay` mit `Mutex` serialisiert (behebt den
      Race an der Wurzel), Room-Migration 36→37 (`AppDatabase.kt`) führt bereits entstandene
      Duplikate einmalig zusammen (Kind-Zeilen aus `weekplan_recipes`/`weekplan_extras`/
      `weekplan_day_marker_assignments` auf die zuerst angelegte Zeile umgehängt, die
      übrigen Duplikate soft-gelöscht und `dirty` markiert, damit die Bereinigung auch zum
      Server synct), `WeekplanRepositoryDayCreationTest` (20 parallele `getOrCreateDay`-Aufrufe
      mit erzwungenem Suspension-Point ⇒ genau eine Zeile). Von der CI verifiziert (Lauf
      folgt); lokal nicht baubar (siehe A16-Notiz zur Sandbox).

_Weitere Aufgaben zu Frage 7 nach der Anschlussrunde._

**Querverweis (2026-12-11):** Die Rezeptauswahl (`WeekplanRecipePickerScreen`,
`WeekplanRecipePickerViewModel`) bekommt „Zuletzt gekocht“ ([rezepte](../rezepte/plan.md) A13) und
dieselbe Filterzeile wie die Rezeptliste (rezepte A15) statt ihrer Zeile mit allen Tags. Geführt und
abgehakt wird beides in rezepte.

## Entscheidungen

| Datum | Entscheidung | Begründung |
|-------|--------------|------------|
| 2026-08-22 | „KI-Wochenplan"-Framing wird entfernt, Feature bleibt lokal (keine KI-Integration) | Entspricht bereits dem Nutzerwunsch „keine Tokens für den Wochenplan" — nur die Beschriftung war irreführend |
| 2026-08-22 | Vorlagen-Feature wird ersatzlos entfernt statt fertiggebaut/synchronisiert | Feature ist im UI komplett unerreichbar; „Letzte Woche wiederholen" deckt den Bedarf bereits ab |
| 2026-08-22 | Nährwert-Trend bleibt unverändert | Interview: Beiwerk, stört aber nicht |
| 2026-08-22 | Export-Listenauswahl bleibt bestehen, aber mit Standardliste vorbelegt statt neutral | Interview: erst „nur Standardliste", nach Rückfrage präzisiert auf „Rückfrage behalten, nur vorbelegt" |
| 2026-08-22 | Woche einmalig anpassen nutzt denselben Mechanismus wie der A11-Basisfall (ein `isSkipped`-Feld statt zwei getrennter Features) | Nutzerentscheidung: „Dasselbe – ein Mechanismus" |
| 2026-08-22 | Entfernte Tage bleiben in der Wochenansicht sichtbar (nur markiert), keine Navigationslücken; bei bereits geplantem Rezept erst Warnung, dann Löschen | Nutzerentscheidung: „Warnen vor Verlust" |
| 2026-09-17 | Planungszeitraum wird frei per Kalender (Von–Bis, max. 28 Tage) gewählt; der „+ Tag"-Button aus A15 entfällt ersatzlos | Nutzerentscheidung: ein einziger Weg, den Zeitraum zu ändern — der zweite Mechanismus war die Ursache der Doppelanzeige |
| 2026-09-17 | Regulärer Rhythmus sind 7 Tage ab dem Einkaufstag; eine Zeitraum-Änderung gilt nur einmalig, der Folgezeitraum füllt bis zur nächsten regulären Grenze auf | Nutzerentscheidung: „immer genau planen ab dem Tag, wo man einkauft" — Mo–Di ⇒ Folgezeitraum Mi–So, danach wieder Mo–So |
| 2026-09-17 | Tage außerhalb des Zeitraums bleiben in Room und im Sync erhalten und werden nur ausgeblendet | Nutzerentscheidung: „nur Ansicht filtern" — kein Datenverlust durch eine reine Ansichtsänderung |
| 2026-09-17 | Tageskarten verhalten sich als Akkordeon: erneutes Antippen desselben Tages klappt ihn wieder zu | Nutzerentscheidung; `selectDay` setzte die Auswahl bisher nur, hob sie aber nie auf |
| 2026-12-05 | Plan erstellen: Auswahl „Freie Tage füllen"/„Woche neu planen", Ergebnis direkt in die Woche mit „Rückgängig", `ProposalSheet` entfällt | Vereinfachungs-Interview Fragen 9–10; „Rückgängig" erfüllt ux-accessibility Regel 6 ohne zusätzlichen Prüfschritt |
| 2026-12-05 | Schloss pro Rezept (`WeekplanRecipeEntity.isLocked`) ersetzt das Tages-Schloss; Migration überträgt bestehende Tagessperren auf die Rezepte, `WeekplanDayEntity.isLocked` bleibt als LEGACY-Spalte für den Sync | Nutzerentscheidung Fragen 13 und 17 — bewusst gegen die empfohlene Tages-Variante |
| 2026-12-05 | „Woche neu planen": feste Rezepte bleiben, lose Rezepte werden entfernt; ein Tag mit festem Rezept bekommt nichts Neues dazu | Nutzerentscheidung Frage 18 |
| 2026-12-05 | Alternative = Tausch-Knopf pro Rezept, gleiche Art bevorzugt; Tages-Würfel entfällt | Nutzerentscheidung Fragen 11, 12, 16 — ein Mechanismus statt zwei |
| 2026-12-05 | Regler wandern ins Erstellen-Sheet; mindestens 1× Fisch pro Woche (Fisch-Regler bleibt Obergrenze) | Nutzerentscheidung Fragen 14–15 |
| 2026-12-05 | Kaloriengrenze rechnet pro Portion (`nutritionKcal / 4`); Saison-Filter nur Juni–August (Sommer) und Dezember–Februar (Winter), in den Übergangsmonaten passt beides | Ohne Rückfrage: echte Fehler, die der „gesunden Mischung" direkt entgegenwirken; die Klassifikation kennt nur `winter`/`sommer`/`ganzjährig` |
| 2026-12-05 | „Letzte Woche übernehmen" bleibt im Überlaufmenü, beachtet Schlösser, übernimmt alle Rezepte eines Tages (mit Mahlzeiten-Tag) und bietet „Rückgängig" | Ohne Rückfrage: hing am entfallenden `ProposalSheet`; gleiche Regeln wie „Woche neu planen" |
| 2026-12-05 | Folgewochen-Anzeige (A18) nicht in A17 | Eigener Fehler aus A15 mit eigener Modellfrage; A17 plant wie bisher nur den eingestellten Zeitraum ab Montag |
| 2026-12-05 | „Woche neu planen" ist nur aktiv, wenn mindestens ein Tag ohne festes Rezept da ist; sonst „Nichts zu planen" | Ohne Rückfrage: Randfall „alle Tage festgesetzt"; ein „neu planen", das nichts plant, sondern nur lose Zusatzrezepte löscht, wäre überraschend — die entfernt man dann einzeln |
| 2026-12-06 | Woche = Montag + Zeitraum + ausdrücklich angehängte Tage; angehängter Tag gehört über `appendedToWeek` (Montagsdatum) zu seiner Woche und erscheint zusätzlich in der Folgewoche | Nutzerentscheidung Fragen 25–26; das Montagsdatum statt eines Ja/Nein-Merkers bleibt eindeutig, auch wenn sich der Zeitraum später ändert |
| 2026-12-06 | Angehängte Tage werden mitgeplant; „Tag abhängen" nur am letzten angehängten Tag, entfernt nur die Zugehörigkeit, nicht den Tag | Nutzerentscheidung Fragen 30–31; nur am Ende abhängen hält die Woche lückenlos, und der Tag samt Rezepten gehört weiter zur Folgewoche |
| 2026-12-06 | Verlängerungen von vor dem Update werden nicht erraten | Ohne Rückfrage: ein angehängter Tag und ein Tag der Folgewoche sehen in der Datenbank gleich aus; betroffen sind höchstens laufende Wochen, ein Tipp auf „+ Tag" stellt es wieder her |
| 2026-12-06 | Verschieben = +7 Tage, festgesetzt, dazulegen, „Kein Kochen" aufheben, Mahlzeit bleibt, „Rückgängig" | Nutzerentscheidung Fragen 23–24, 27–29; Mahlzeit und „Rückgängig" ohne Rückfrage nach dem Muster aus A17 |
| 2026-12-06 | Umsetzungsplan A18 + A19 in fünf Tasks; welche Tage zur Woche gehören, entscheiden reine Funktionen (`WeekplanWeek.kt`), Verschieben ändert nur den Tag des Eintrags | Plan: [A18-A19-folgewoche-verschieben.md](A18-A19-folgewoche-verschieben.md); ein Filter an `days` repariert Export, Bilanz, Nährwerte und Planung auf einmal |
| 2026-12-06 | Tage klappen einzeln auf und zu, beliebig viele offen, Start und Wochenwechsel = alle zu; zugeklappt nur Kopfzeile + Rezeptnamen | Aufklapp-Interview Fragen 32–34 |
| 2026-12-06 | Nur die Kopfzeile schaltet (Pfeil als Zustandsanzeige), nicht die ganze Karte; Schloss/Tausch/Verschieben nur im offenen Tag; leerer Tag „Noch nichts geplant" | Ohne Rückfrage: im offenen Tag liegen Textfelder und Chips — ein Fehltipp daneben soll den Tag nicht schließen; die Knöpfe passen nicht in eine Namenszeile, und ein Tipp öffnet den Tag |
| 2026-12-06 | Daumen im offenen Tag entfallen, der Planer rankt nach Sternen (unbewertet = 3) | Sterne-Interview Fragen 10–11, umgesetzt unter [rezepte](../rezepte/plan.md) A11 |
| 2026-12-05 | Umsetzungsplan A17 in sieben Tasks, Planer als reine Funktionen mit festem Zufall testbar; vorab in einem Wegwerf-Prototyp vollständig gebaut und geprüft | Plan: [A17-wochenplan-vereinfachen.md](A17-wochenplan-vereinfachen.md); der Prototyp deckte den Alphabet-Vorzug auf |

---

**Phase 1 umgesetzt** (android-clean-architecture): ViewModels nutzen nur Repositories/UseCases; Details in [phasen/phase-1](../../phasen/phase-1-android-clean-architecture.md).

## Phase 2 (mobile-android-design)

- Phase 2 umgesetzt (2026-11-11): Theme, Insets, Strings, Rollen und Zustandserhalt für diesen Bereich angeglichen; siehe [phase-2](../../phasen/phase-2-mobile-android-design.md).

## Phase 8 (Wochenbilanz)

- Phase 8 umgesetzt (Stufe B): Die Wochenbilanz (`weekBalance`) beobachtet die Rezepte der Tage als Flow und aktualisiert sich beim Hinzufügen und Entfernen; siehe [phase-8](../../phasen/phase-8-server-haertung-und-robustheit.md).
