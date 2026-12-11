# Umsetzungsreihenfolge

Bereichsübergreifende Sicht auf die 58 offenen Punkte aus den elf Bereichsplänen — sortiert
nach **Dringlichkeit × Aufwand**, damit Quick Wins nicht hinter großen Brocken liegen bleiben.

Die Details bleiben im jeweiligen `plan.md`; diese Datei sagt nur, **in welcher Reihenfolge**.
Statuspflege läuft weiter über die Bereichspläne und [README.md](README.md).

**Stand:** 2026-08-31 · Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

---

## ⚡ Quick Wins — vollständig umgesetzt (2026-08-30)

Alle 7 Gruppen (14 Einzelpunkte) sind erledigt, in drei Commits:

| # | Punkt | Wirkung |
|---|-------|---------|
| 1 | ✅ **plattform A4** — `POST_NOTIFICATIONS` deklarieren + Laufzeitabfrage | Macht die zwei fertig gebauten Erinnerungen überhaupt erst zustellbar; schaltet rezepte A8 frei |
| 2 | ✅ **sync A3** — App-Foreground-Sync-Trigger | Behebt den Urlaubslisten-Vorfall: Änderungen kommen sofort statt nach 15+ min an |
| 3 | ✅ **wochenplan A2** — `anchorDays[…]!!` absichern | Echtes Crash-Risiko |
| 4 | ✅ **maerkte A4** — Märkte aus der Einkaufsliste erreichbar | Von zwei Hops auf einen |
| 5 | ✅ **wochenplan A9** — tote String-Resource entfernen | Aufräumen, trivial |
| 6 | ✅ **`!!`-Sweep** — einkaufsliste A1 · rezepte A1 · wochenplan A3 · einstellungen A1 | 10 Fundstellen (nicht 4 Gruppen mit 1 Treffer — insgesamt mehr `!!` als ursprünglich gezählt), alle in einem Durchgang |
| 7 | ✅ **`key`-Sweep** — einkaufsliste A2 · rezepte A2 · wochenplan A4 · bons-kosten A2 · plattform A1 | 8 Fundstellen, alle in einem Durchgang |

Details: [einkaufsliste](einkaufsliste/plan.md), [rezepte](rezepte/plan.md),
[wochenplan](wochenplan/plan.md), [maerkte](maerkte/plan.md), [bons-kosten](bons-kosten/plan.md),
[sync](sync/plan.md), [plattform](plattform/plan.md), [einstellungen](einstellungen/plan.md) —
jeweils mit „umgesetzt"-Vermerk bei den betroffenen Punkten.

**Weiter geht's mit Welle 1** (Sichtbarkeit — Bons-Tab/Statistik, Einstellungen überall).

---

## 🧭 Welle 1 — Sichtbarkeit — vollständig umgesetzt (2026-08-30)

Alles Navigation, gemeinsam in einem Durchgang durch `HelgaNavGraph.kt` umgesetzt.

| Punkt | Inhalt |
|-------|--------|
| ✅ **bons-kosten A3 + statistik A2** | Vierter Bottom-Nav-Tab „Bons" (`ROUTE_RECEIPTS` als Root-Route), Insights-Button darin führt zum vorher komplett unverdrahteten Statistik-Screen |
| ✅ **einstellungen A2** | Einstellungen jetzt auch aus Einkaufsliste und Wochenplan erreichbar (Overflow-Menü), nicht mehr nur über Rezepte |
| ✅ **einstellungen A3** | Einkaufsliste-Einstellungen + Schnellbuttons oben sichtbar, Rest hinter aufklappbarem „Erweitert" |

Details: [bons-kosten](bons-kosten/plan.md) A3, [statistik](statistik/plan.md) A2,
[einstellungen](einstellungen/plan.md) A2/A3.

**Weiter geht's mit Welle 2** (Kernabläufe — URL-Import, Wochenplan-Filter, Nährwerte,
Gang-Zuordnung, Zutaten-Parser, Export-Vorschau, Stream-Abbruch).

---

## 🔧 Welle 2 — Kernabläufe reparieren — vollständig umgesetzt (2026-08-31)

Die Dinge, die im Alltag heute nicht richtig funktionieren.

| Punkt | Inhalt |
|-------|--------|
| ✅ **rezepte A10** | URL-Import reparieren (`supported_only=False` + verständliche Fehlermeldungen) |
| ✅ **wochenplan A6** | Filterlogik: Süßspeisen-als-Abendessen-Bug + `regenerateDay()` auf dieselben Filter |
| ✅ **naehrwerte A4** | Nährwerte korrekt pro Portion und mit dem Portionswähler skalierend |
| ✅ **maerkte A2** | Gang-Zuordnung normalisieren — größter Reibungspunkt der Einkaufsliste |
| ✅ **ki A4** | `IngredientLineParser` robuster (unbekannte Einheiten, ½/¼, Kopfzeilen) |
| ✅ **wochenplan A12** | Export in die Einkaufsliste: Extras mitnehmen + abwählbare Vorschau |
| ✅ **ki A2** | Verhalten bei Stream-Abbruch absichern |

maerkte A2 und ki A4 nutzen am Ende **keinen** gemeinsamen Normalisierungscode — beim Umsetzen
zeigte sich, dass beide unterschiedliche Ziele verfolgen (Lookup-Schlüssel bilden vs.
Zutatenzeile zerlegen); jeweils eigenständig gelöst (neues `AisleProductKey.normalize()` bzw.
Erweiterung von `IngredientLineParser`).

Details: [rezepte](rezepte/plan.md) A10, [wochenplan](wochenplan/plan.md) A6/A12,
[naehrwerte](naehrwerte/plan.md) A4, [maerkte](maerkte/plan.md) A2, [ki](ki/plan.md) A2/A4 —
jeweils mit „umgesetzt"-Vermerk.

**Weiter geht's mit Welle 3** (Aufräumen & Fundament — Nutri-Score entfernen, Vorlagen-Feature
ausbauen, Sync-Lücken schließen, Tests für sicherheitsrelevante Logik).

---

## 🧹 Welle 3 — Aufräumen & Fundament — vollständig umgesetzt (2026-08-31)

| Punkt | Inhalt |
|-------|--------|
| ✅ **naehrwerte A3 + wochenplan A16** | Nutri-Score vollständig entfernen (inkl. `minNutriScore`-Filter) — **vor** wochenplan A6 spart Arbeit |
| ✅ **wochenplan A1** | Vorlagen-Feature ersatzlos ausbauen (unerreichbarer Code) |
| ✅ **naehrwerte A2** | `OffProductEntity` an den Sync anbinden — DAO und Server sind fertig |
| ✅ **sync A1** | Test, der eine nicht angebundene Entity künftig automatisch meldet |
| ✅ **naehrwerte A1** | `AllergyChecker`-Tests · S · sicherheitsrelevanteste Logik der App |
| ✅ **rezepte A5** | Suche auf Tags und Zutaten erweitern |
| ✅ **statistik A3** | Zeitraumfilter analog zum Ausgabenüberblick |
| ✅ **bons-kosten A4** | Einstellbare automatische Bon-Löschung, Default 3 Monate |
| ✅ **sync A4** | Bilder proaktiv herunterladen (Offline-Verfügbarkeit auf dem zweiten Gerät) |

Details: [naehrwerte](naehrwerte/plan.md) A1–A3, [wochenplan](wochenplan/plan.md) A1/A16,
[sync](sync/plan.md) A1/A4, [rezepte](rezepte/plan.md) A5, [statistik](statistik/plan.md) A3,
[bons-kosten](bons-kosten/plan.md) A4 — jeweils mit „umgesetzt"-Vermerk.

**Weiter geht's mit Welle 4** (Größere Features — Wear-Modul, Timer, Kochansicht,
Bewertung, Wochenplan-Erweiterungen, u. a.).

---

## 🏗 Welle 4 — Größere Features — vollständig umgesetzt (2026-09-01)

| Punkt | Inhalt |
|-------|--------|
| ✅ **plattform A3 → einkaufsliste A7** | Eigenes `:wear`-Modul, danach Abhaken auf der Uhr — der Ablauf, den du dir vom Einkaufen versprichst |
| ✅ **rezepte A8** | Timer: mehrere parallel, Hintergrundlauf, Benachrichtigung (braucht plattform A4 ✓ aus den Quick Wins) |
| ✅ **rezepte A7** | Kochansicht: geteilter Landscape-Modus |
| ✅ **rezepte A6** | Bewertung zusammenlegen (nur beim Kochen bewerten) |
| ✅ **rezepte A9** | Portionsskalierung je Rezept merken |
| ✅ **wochenplan A10** | Ankerrezepte anbinden (`generateWithAnchors` ist toter Code) |
| ✅ **wochenplan A8** | Constraints direkt ins UI statt Dialog |
| ✅ **wochenplan A14** | Mahlzeiten-Tag je Eintrag |
| ✅ **wochenplan A11** | Frei anlegbare Tagesmarker — braucht vorher eine Datenmodell-Rückfrage |
| ✅ **ki A3** | Server-Erreichbarkeit vor jeder KI-Nutzung anzeigen |
| ✅ **maerkte A1** | Drag-and-Drop für die Gangreihenfolge |
| ✅ **maerkte A3** | Neue Märkte per Standard-Gangsatz oder Kopie vorbefüllen |
| ✅ **einstellungen A4** | Reset aller lokalen Daten ohne Neuinstallation |
| ✅ **plattform A2** | 82× `contentDescription` durchsehen · Impact niedrig |

Details: [plattform](plattform/plan.md) A2/A3, [einkaufsliste](einkaufsliste/plan.md) A7,
[rezepte](rezepte/plan.md) A6–A9, [wochenplan](wochenplan/plan.md) A8/A10/A11/A14,
[ki](ki/plan.md) A3, [maerkte](maerkte/plan.md) A1/A3, [einstellungen](einstellungen/plan.md) A4
— jeweils mit „umgesetzt"-Vermerk. plattform A3 mit Einschränkung: die Data-Layer-Bridge zur Uhr
steht, automatisches Mitinstallieren beim Koppeln bräuchte eine gemeinsame Play-Store-
Veröffentlichung (außerhalb dieser Session) — Details im plattform-Plan.

---

## 🧪 Tests — 8 Punkte, vollständig umgesetzt (2026-09-01)

Entscheidung vom 2026-08-30: **nur bei kritischer Logik vorne**. `naehrwerte` A1 (Allergene)
und `sync` A1 (Sync-Vollständigkeit) stehen deshalb schon in Welle 3. Der Rest sollte
zusammen mit dem Fix laufen, der denselben Code ohnehin anfasst — inzwischen alle nachgezogen:

| Punkt | Läuft mit |
|-------|-----------|
| ✅ **ki A1** (`RecipeJsonLdParser`) | ki A4 / rezepte A10 |
| ✅ **einkaufsliste A3** (`ShoppingUnitConverter`, `IngredientLineParser`) | ki A4 |
| ✅ **bons-kosten A1** (`ReceiptItemNormalizer`) | bons-kosten A4 |
| ✅ **wochenplan A5** (Constraints, `weekBalance`) | wochenplan A6 |
| ✅ **rezepte A3** (Timer-Erkennung) | rezepte A8 |
| ✅ **statistik A1** (Aggregation) | statistik A3 |
| ✅ **sync A2** (Konfliktfälle) | frei |
| ✅ **rezepte A4** (History/Feedback-Sync vereinheitlichen) | frei · Impact niedrig |

Details: [ki](ki/plan.md) A1, [einkaufsliste](einkaufsliste/plan.md) A3,
[bons-kosten](bons-kosten/plan.md) A1, [wochenplan](wochenplan/plan.md) A5,
[rezepte](rezepte/plan.md) A3/A4, [statistik](statistik/plan.md) A1,
[sync](sync/plan.md) A2 — jeweils mit „umgesetzt"-Vermerk. Für die drei Tests, deren Logik
bisher inline in einem ViewModel mit direktem DAO-Zugriff lag
(`filterCandidateRecipes`/`computeWeekBalance` in `WeekplanViewModel.kt`, `aggregateMonthStats`
in `StatsViewModel.kt`), wurde die Logik verhaltensgleich in reine, Room-freie Top-Level-
Funktionen ausgelagert — sonst wären sie ohne Robolectric/Fake-DAOs gar nicht sinnvoll
unit-testbar gewesen. `RecipeJsonLdParserTest` brauchte zusätzlich `testImplementation(libs.org.json)`
(echte JVM-Implementierung, das `android.jar`-Stub wirft zur Laufzeit „Method not mocked").
**sync A2** ließ sich nicht auf eine reine Formel reduzieren (Ablaufsteuerung, nicht
Vergleichslogik) — stattdessen `SyncEngineTest.kt` mit MockK direkt gegen die echte
`SyncEngine`-Klasse, inkl. gemocktem `database.withTransaction {}`. Dabei fiel **rezepte A4**
als echter Bug ab (nicht nur Stildeviation): `recipeHistory`/`recipeFeedback` prüften beim Pull
nur `updatedAt > 0`, nicht LWW gegen den lokalen Stand wie jede andere Tabelle — ein älterer
Server-Datensatz hätte eine neuere, noch nicht gepushte lokale Änderung stillschweigend
überschrieben. Behoben (`SyncDao.historyTimestamps()`/`feedbackTimestamps()` ergänzt, Standard-
`filterServerWins()` verwendet) und mit zwei `SyncEngineTest`-Fällen abgesichert — beide
empirisch gegen den alten Code verifiziert (schlagen dort nachweislich fehl).

---

## 🔎 Nachtrag 2026-12-11 — Zuletzt gekocht, Rezept abfotografieren, Rezepte filtern

Aus den Ideenlisten gewählt: Vorschläge 22, 23 und 12, dazu der Wunsch „weniger Tags, Fleisch, Fisch,
Vegetarisch und Vegan immer oben“. Fragen 14–19 in [rezepte](rezepte/plan.md), zwei
Schritt-für-Schritt-Pläne:
[rezepte/A13-zuletzt-gekocht-foto-import-rueckgaengig.md](rezepte/A13-zuletzt-gekocht-foto-import-rueckgaengig.md)
und [rezepte/A15-rezeptsuche-filter-vereinfachen.md](rezepte/A15-rezeptsuche-filter-vereinfachen.md).
Die Pläne hängen nicht voneinander ab, ändern aber teils dieselben Dateien (Rezeptliste, Rezeptdetail,
Rezeptauswahl im Wochenplan): nacheinander umsetzen, nicht gleichzeitig.

| # | Punkt | Inhalt | Plan |
|---|-------|--------|------|
| 1 ✅ | **rezepte A13** | „Zuletzt gekocht vor 3 Wochen · insgesamt 7×“ im Rezeptdetail, „Zuletzt vor 3 Wochen“ in der Rezeptauswahl | A13, Task 1–2 |
| 2 ✅ | **rezepte A14** | Rezept abfotografieren: bis zu 3 Fotos, Vorschau, Speichern; Einordnung bricht nach einem Import nicht mehr ab | A13, Task 3–5 |
| 3 ✅ | **einkaufsliste A9** | „Rückgängig“ nach dem Löschen eines Artikels und nach „Erledigte löschen“ | A13, Task 6 |
| 4 ✅ | **rezepte A15** | Über der Liste nur Suche, Fleisch · Fisch · Vegetarisch · Vegan und ein Filter-Knopf; dasselbe in der Rezeptauswahl | A15, Task 1–4 |
| 5 ✅ | **rezepte A16** | Weniger Tags: höchstens 15 im Filter, „Alle Tags (n)“ mit Suche und Anheften, Rezeptdetail höchstens 5 | A15, Task 2–5 |
| 6 ✅ | **rezepte A17** | Hinweis „n Rezepte ohne Kategorie – einordnen“, Kategorie im Formular per Chips | A15, Task 3 und 5 |

---

## 🚀 Nachtrag 2026-12-09 — Schneller Build, schlanker Sync, schnell erfassen

Aus der Ideenliste gewählt: Vorschläge 15–18 und 9. Fragen in [plattform](plattform/plan.md)
(19–20) und [sync](sync/plan.md) (8–9), ein gemeinsamer Schritt-für-Schritt-Plan:
[plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md](plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md).
Reihenfolge = Reihenfolge der Tasks im Plan: erst die zwei Datenverlust-Fehler, dann
Datenvolumen, dann die neuen Wege in die Einkaufsliste, zum Schluss der Release-Build.
**Alle zehn Punkte umgesetzt (2026-12-10)**, gebaut und per Unit-Test geprüft; die Abnahme auf
dem Gerät steht in [doku/installation-handy-und-uhr.md](../../doku/installation-handy-und-uhr.md),
Testliste 6.10.

| # | Punkt | Inhalt |
|---|-------|--------|
| 1 | ✅ **sync A7** | Cursor-Bug: Änderungen eines anderen Geräts können übersprungen werden. Fix + einmaliger Voll-Abgleich (Protokoll 2) |
| 2 | ✅ **sync A9** | Favorit und Notizen mitsyncen, nie mehr bei einem Abgleich verlieren; einmalige Zusammenführung beider Handys |
| 3 | ✅ **sync A6** | Sync schlanker: GZip, kein leerer Push, Zeitstempel nur bei Bedarf, Tipp-Serien bündeln |
| 4 | ✅ **sync A5** | Bilder nur einmal laden statt bei jedem Sync |
| 5 | ✅ **sync A8** | Gelöschtes 30 Tage nach dem Sync vom Handy entfernen |
| 6 | ✅ **plattform A10** | Text teilen → Artikel-Vorschau; Adresse irgendwo im Text → Rezept-Import; gemeinsamer Startweg |
| 7 | ✅ **einkaufsliste A8** | Mikrofon in der Schnelleingabe, direkt mit „Rückgängig“ |
| 8 | ✅ **plattform A9** | App-Kürzel: Artikel eintippen, Artikel sprechen, Wochenplan |
| 9 | ✅ **plattform A8** | Widget „Einkaufsliste“ (Abhaken vom Startbildschirm), Heute-Widget reparieren |
| 10 | ✅ **plattform A7** | Schneller Release-Build (≈ 31 statt 87,5 MB), drüberinstallierbar, CI liefert Debug und Release |

---

## 📅 Nachtrag 2026-12-05 — Wochenplan vereinfachen

| Punkt | Inhalt |
|-------|--------|
| ✅ **wochenplan A17** | Planerstellung vereinfachen: Auswahl „Freie Tage füllen"/„Woche neu planen", Ergebnis direkt in die Woche mit „Rückgängig", Schloss + Tausch-Knopf pro Rezept, Regler im Erstellen-Sheet, Generator-Fehler behoben. Interview erledigt, Schritt-für-Schritt-Plan: [wochenplan/A17-wochenplan-vereinfachen.md](wochenplan/A17-wochenplan-vereinfachen.md) |
| ✅ **wochenplan A18** | Folgewoche erscheint nicht mehr in der aktuellen Woche: Woche = Montag + Zeitraum + selbst angehängte Tage („+ Tag" merkt sich seine Woche, „Tag abhängen"). Interview erledigt, Plan: [wochenplan/A18-A19-folgewoche-verschieben.md](wochenplan/A18-A19-folgewoche-verschieben.md) |
| ✅ **wochenplan A19** | Rezept per Knopf an denselben Wochentag der nächsten Woche verschieben (festgesetzt, mit „Rückgängig"). Gleicher Plan wie A18 |

---

## ⭐ Nachtrag 2026-12-06 — Sterne, App-Symbol, Wochenplan-Tage

Ein Wunsch, ein Interview, ein Plan: [rezepte/A11-sterne-symbol-tageskarten.md](rezepte/A11-sterne-symbol-tageskarten.md).

| Punkt | Inhalt |
|-------|--------|
| ✅ **rezepte A11** | Sterne von Hand setzen (Rezeptdetail + „Wie war's?" nach dem Kochen), zweiter Tipp nimmt zurück; Daumen entfallen, Planer rankt nach Sternen. Löst rezepte A6 ab |
| ✅ **rezepte A12** | Karte „Heute kochen" über der Rezeptliste entfernen (Push-Erinnerung bleibt) |
| ✅ **wochenplan A20** | Tage einzeln auf- und zuklappen, zugeklappt nur Kopfzeile + Rezeptnamen, Start = alle zu |
| ✅ **plattform A6** | Neues App-Symbol „Kochtopf mit Dampf" für Handy und Uhr, mit einfarbiger Ebene |

---

## ⌚ Nachtrag 2026-12-05 — Wear-Einkaufsliste

| Punkt | Inhalt |
|-------|--------|
| ✅ **plattform A5** | Wear-Einkaufsliste neu aufbauen — A3/einkaufsliste A7 haben nie funktioniert (Paketname Uhr ≠ Handy). Interview erledigt, fertiger Schritt-für-Schritt-Plan: [plattform/A5-wear-einkaufsliste.md](plattform/A5-wear-einkaufsliste.md) |

---

## Zusammengelegt am 2026-08-30

| Vorher | Jetzt | Grund |
|--------|-------|-------|
| einkaufsliste A6 | → maerkte A2 | Ursache war „noch offen", ist durch das Märkte-Interview root-caused |
| rezepte A3 (Parser-Teil) | → ki A1 | Identischer Test, Parser liegt in `ui/ai/` |
| wochenplan A7 | → wochenplan A6 | Dieselbe Filterstelle; A7 verlangte ohnehin die gemeinsame Funktion |
| wochenplan A13 | → wochenplan A12 | Ein Ablauf (Export), eine Umsetzung |

Prioritätskorrekturen derselben Runde: `plattform` A3 (Wear) von „gesenkt" zurück auf **hoch**
— die Nichtnutzung ist Folge der Sideload-Hürde, nicht mangelnden Interesses. `plattform` A2
(contentDescription) von hoch auf **niedrig**.
