# Feature: Einkaufsliste

> **Status:** Interview erledigt · **Aufgaben:** 0 offen (8 erledigt, A6 in [maerkte](../maerkte/plan.md) A2 aufgegangen) · **Stand:** 2026-12-11 · **Priorität:** ⭐⭐⭐

Erster Bottom-Nav-Tab und Endpunkt des Kernablaufs Rezept → Wochenplan → Einkauf.

## Umfang

| Ebene | Dateien |
|-------|---------|
| UI | `app/src/main/kotlin/com/helga/android/ui/shopping/ShoppingListScreen.kt` (20 Composables), `ShoppingListViewModel.kt` (499 Zeilen), `ShoppingListWearScreen.kt` |
| Room | `app/src/main/kotlin/com/helga/android/data/local/entity/ShoppingListEntity.kt`, `ShoppingItemEntity.kt`, `ShoppingListStapleEntity.kt`, `QuickEmojiEntity.kt` |
| DAO | `app/src/main/kotlin/com/helga/android/data/local/dao/ShoppingDao.kt`, `QuickEmojiDao.kt` |
| Repository | `app/src/main/kotlin/com/helga/android/data/repository/ShoppingRepository.kt` |
| Hilfsklassen | `app/src/main/kotlin/com/helga/android/data/util/ShoppingUnitConverter.kt`, `IngredientLineParser.kt`, `app/src/main/kotlin/com/helga/android/data/model/ShoppingModels.kt`, `ItemOrigin.kt` |
| Server | `/api/suggestions/items`, `/api/suggestions/aisles`, `/api/suggestions/units` in `server/app/main.py` |

## Ist-Analyse

Der Bereich ist der mit Abstand am weitesten ausgebaute. Belegt durch die öffentliche
ViewModel-API:

- **Listen:** mehrere benannte Listen (`createList`, `selectList`), Standardliste über die
  Einstellungen.
- **Items erfassen** auf fünf Wegen: Freitext mit Mengen-/Einheitenparsing (`addItem` über
  `QuickAddBar`), Emoji-Schnellbuttons (`addEmojiItem`), Vorratsstapel einzeln und gesammelt
  (`addStaple`, `addStaplesToList`), Barcode-Scan (`addItemFromBarcode`) und eigener
  Produktkatalog (`addCatalogProductToList`, `MyProductsSheet`).
- **Gänge:** Gruppierung über `AisleHeader`, nachträgliche Zuordnung per `assignAisle` und
  `AislePickerDialog`, Sortierung nach der Gangreihenfolge des gewählten Markts (`selectStore`).
- **Abhaken und Aufräumen:** `toggleChecked`, `deleteItem`, `deleteCheckedItems`;
  `SwipeableShoppingItem` bietet Wischgesten (eigene Implementierung, nicht Material3
  `SwipeToDismissBox`).
- **Bearbeiten:** `EditItemDialog` ändert Menge, Einheit und Name inline (`updateItem`).
- **Kostenschätzung:** `CostEstimateCard` schätzt die Listensumme aus dem Preisverlauf der
  Kassenbons; Budget-Warnschwelle einstellbar.
- **Herkunft:** `SourceBadge` und `OriginBreakdown` zeigen, woher ein Item stammt (Rezept,
  Wochenplan, manuell) — Datenbasis `ItemOrigin.kt`.
- **Nährwerte im Kontext:** `NutriScoreBadge` und `ScannedProductDialog` binden
  OpenFoodFacts-Daten direkt in die Liste ein.
- **Einheitenbewusstes Zusammenführen:** `ShoppingUnitConverter` fasst g/kg und ml/l/cl beim
  Import zusammen, statt Duplikate anzulegen.
- **Bon-Erinnerung:** `dismissScanReminder` und `receiptScannedTodayForList` erinnern nach dem
  Einkauf an den Bon-Scan.
- **Wear OS:** `ShoppingListWearScreen.kt` als eigene, reduzierte Ansicht.

## Bekannte Lücken

### Bugs
**Rotation wechselt die Liste bzw. wirft aus der Kochansicht.** Gemeldet im Interview (Frage 2).
Ursache belegt in `app/src/main/kotlin/com/helga/android/HelgaNavGraph.kt:96-104`: `MainActivity`
deklariert kein `android:configChanges`, eine Drehung zerstört und erstellt die Activity komplett
neu, `HelgaNavGraph()` wird als frische Composable-Instanz aufgebaut. Der darin enthaltene
`LaunchedEffect(Unit)` feuert bei **jeder** solchen Neuzusammensetzung erneut — nicht nur beim
echten Erststart — und navigiert unconditional zu `ROUTE_SHOPPING`, sobald
`preferences.connection.first().isConfigured` `true` ist (nach dem Onboarding immer der Fall).
Das erklärt den Sprung aus der Kochansicht (`RecipeCookScreen`) exakt. Die Zwangsnavigation legt
dabei einen neuen `ROUTE_SHOPPING`-Backstack-Eintrag an (kein `launchSingleTop`), also eine
frische `ShoppingListViewModel`-Instanz. Deren `_activeListId`
(`ShoppingListViewModel.kt:59,71-74`) ist ein reiner In-Memory-`MutableStateFlow<String?>(null)`
ohne `SavedStateHandle`; nach dem Reset fällt `activeListId` auf
`preferences.defaultShoppingListId` zurück statt auf die zuvor gezeigte Liste — daher der
sichtbare Listenwechsel. Fix-Richtung: den `LaunchedEffect(Unit)` auf die Onboarding-Route
eingrenzen (`if (currentRoute == ROUTE_ONBOARDING && conn.isConfigured)`), siehe Backlog A4.
Betrifft auch [rezepte](../rezepte/plan.md) (Kochansicht) und liegt strukturell in
[plattform](../plattform/plan.md), da `HelgaNavGraph.kt` dort im Umfang steht.

**Freitext-Vorschläge ohne Offline-Fallback.** `suggestItems()`
(`ShoppingListViewModel.kt:377-385`) ruft ausschließlich den Server auf; jede Exception —
auch „nicht erreichbar" — wird zu einer stillen leeren Liste. Der Debounce in
`ShoppingListScreen.kt:1150` (`delay(300)`) ist korrekt vorhanden; „langsam/unzuverlässig"
(Frage 3) kommt vom Netzwerk-Roundtrip und dem fehlenden lokalen Fallback, nicht vom Debouncing.
Server-seitig ist die Query (`server/app/main.py:166-181`) eine einfache SQL-`LIKE`-Suche über
Daten, die Room ohnehin lokal hält — widerspricht dem in `CLAUDE.md` festgehaltenen Prinzip
„ViewModels lesen immer aus Room, nie direkt aus Retrofit-Responses". Siehe Backlog A5.

### Funktion & UX
Größter im Interview genannter Reibungspunkt: falsche Gang-Zuordnung (Frage 1) — Items landen
im falschen Gang oder bleiben unzugeordnet, die gelernte Zuordnung trifft nicht zuverlässig
genug. **Ursache inzwischen geklärt** (Märkte-Interview, 2026-08-30): exakter String-Match ohne
Normalisierung — Umsetzung in [maerkte](../maerkte/plan.md) A2.

### Code-Qualität
- `ShoppingListScreen.kt:486-487` — zwei `!!`-Zugriffe auf `costEstimate`, verboten laut
  [kotlin-quality](../../guidelines/kotlin-quality.md). Ein `let`-Block löst beide auf.
- `items()` ohne `key`: `ShoppingListScreen.kt:975` (aisles), `:1042` und `:1179`
  (suggestions), `ShoppingListWearScreen.kt:69` (items) — verstößt gegen
  [compose-performance](../../guidelines/compose-performance.md).
- `ShoppingListScreen.kt` ist mit 20 Composables in einer Datei der größte UI-Brocken des
  Projekts. Aufteilung prüfen.

### Tests
Keine. Weder Unit- noch UI-Tests berühren diesen Bereich. Besonders auffällig bei
`ShoppingUnitConverter` und `IngredientLineParser` — reine Logik ohne Android-Abhängigkeit, also
unmittelbar testbar.

### Sync
Alle vier Entities sind vollständig angebunden (`shoppingLists`, `shoppingItems`,
`shoppingListStaples`, `quickEmojis` in `SyncDto`, `SyncEngine` und `SyncDao`). Keine Lücke.

## Offene Fragen

1. Welcher Schritt beim Einkaufen selbst nervt am meisten — Suchen eines Items in der Liste,
   Abhaken, oder etwas anderes?

   **Antwort:** Falsche Gang-Zuordnung — Items landen im falschen Gang oder bleiben
   unzugeordnet, das Nachkorrigieren nervt.

2. Die Wischgeste ist selbst gebaut statt Material3 `SwipeToDismissBox`. Funktioniert sie im
   Alltag zuverlässig, oder gibt es Fehlauslösungen?

   **Antwort:** Die Wischgeste selbst funktioniert. Gemeldet wurde stattdessen ein Bug: Beim
   Wechsel vom Hochkant- in den Querformat-Modus springt die App in eine andere Einkaufsliste.
   Dasselbe passiert beim Kochen mit offener Kochansicht — die Drehung wirft aus der Kochansicht
   zurück in die Einkaufsliste. Ursache und Fix siehe „Bekannte Lücken → Bugs" und Backlog A4.

3. Fünf Wege, ein Item anzulegen (Freitext, Emoji, Stapel, Barcode, Katalog) — welche nutzt du
   tatsächlich, welche kann weg?

   **Antwort:** Genutzt werden Emoji-Schnellbuttons und Freitext. Barcode-Scan wurde nie
   genutzt. Zu Freitext der Wunsch: die Vorschläge sollen zuverlässiger und schneller kommen.
   Ursache und Fix siehe „Bekannte Lücken → Bugs" und Backlog A5.

4. Die Kostenschätzung hängt am Bon-Preisverlauf. Wie brauchbar sind die Schätzungen bisher?

   **Antwort:** Noch nie genutzt — das Fotografieren langer Bons ist zu mühselig. Das Problem
   liegt im Scan-Ablauf, nicht in der Kostenschätzung selbst; als Ausgangspunkt in
   [bons-kosten](../bons-kosten/plan.md) vermerkt.

5. Fehlt eine Sortierung oder Gruppierung, die du vermisst (z. B. nach Menge, Häufigkeit,
   zuletzt gekauft)?

   **Antwort:** Gang-Gruppierung reicht so, wie sie ist.

6. Sollen erledigte Items automatisch nach einer Zeit verschwinden, oder bewusst manuell?

   **Antwort:** Manuell wie bisher.

7. Wear OS: nutzt du den Screen, und soll er ausgebaut werden oder eher entfallen?

   **Antwort:** Bisher nicht genutzt, weil unklar ist, wie die App überhaupt auf die Uhr kommt.
   Ausdrücklicher Wunsch: gerade das Abhaken der Einkaufsliste auf der Uhr hat viel Potenzial —
   ausbauen und die Installation auf die Uhr deutlich einfacher machen. Die Installationsfrage
   ist technisch eine eigene Wear-App-Modulstruktur statt der aktuellen
   Laufzeit-Unterscheidung in `MainActivity.kt` (`isRunningOnWearOs()`) — Aufgabe in
   [plattform](../plattform/plan.md), Ausbau der Abhak-Funktion hier in Backlog A7.

8. Soll die Liste offline-fähig bleiben wie bisher, oder gibt es Stellen, wo ein Serverzugriff
   im Laden akzeptabel wäre (z. B. Preisabfrage)?

   **Antwort:** Die Einkaufsliste MUSS offline funktionieren — das ist nicht verhandelbar.
   Zusätzlich soll die Synchronisation zum Server schnell sein und wenig Datenvolumen
   verbrauchen. Als Kontext in [sync](../sync/plan.md) vermerkt.

## Ziele

- Rotation ändert nie mehr Screen oder Liste — Kochansicht und Einkaufsliste bleiben stabil.
- Gang-Zuordnung ist spürbar zuverlässiger, „falscher Gang" ist nicht mehr der Hauptärger.
- Freitext-Vorschläge funktionieren spürbar auch ohne (schnelle) Serverantwort.
- Abhaken auf der Wear-Uhr ist ein vollwertiger, leicht einzurichtender Zweitweg zum Einkaufen.

## Backlog

Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

- [x] **A1** — `!!` in `ShoppingListScreen.kt` (`costEstimate`) auflösen · S · Impact mittel —
      **umgesetzt:** lokale `val` statt zweifachem `!!`
- [x] **A2** — `key`-Parameter in den `items()`-Aufrufen ergänzen · S · Impact mittel —
      **umgesetzt:** 3 Stellen (nicht 4 — bei der Umsetzung geprüft: 6 der 9 `items()`-Aufrufe
      hatten schon einen `key`)
- [x] **A3** — Unit-Tests für `ShoppingUnitConverter` und `IngredientLineParser` · M · Impact hoch
      — **umgesetzt (2026-09-01):** `ShoppingUnitConverterTest.kt` (12 Tests: Massen-/Volumen-
      Familien g/kg/gramm/gr bzw. ml/l/cl, Groß-/Kleinschreibung und Whitespace, inkompatible
      und unbekannte Einheiten bleiben unverändert) und `IngredientLineParserTest.kt` (13 Tests:
      Menge direkt an Einheit ohne Leerzeichen, Menge+Einheit+Klammer-Notiz, Komma als
      Dezimaltrenner, Unicode-Bruch allein und mit Ganzzahl kombiniert, ASCII-Bruch „1/2",
      Bereich „2-3" übernimmt die erste Zahl, Zeile ohne erkennbare Menge/Einheit bleibt
      komplett als `food` erhalten, Abkürzung mit Punkt, unbekanntes Einheitswort wird nicht
      abgetrennt, `isHeaderLine` für Markdown-Kopfzeilen vs. echte Zutatenzeilen)
- [x] **A4** — `LaunchedEffect(Unit)` in `HelgaNavGraph.kt:96-104` auf die Onboarding-Route
      eingrenzen, behebt Rotationsbug (Listenwechsel + Rauswurf aus Kochansicht) · S · Impact hoch
- [x] **A5** — `suggestItems()` um lokalen Room-Fallback ergänzt (Rezeptzutaten +
      `ShoppingDao`-Namen) und Server-Aufruf auf 1,5 s begrenzt (vorher bis zu 15 s über den
      globalen OkHttp-Timeout) · M · Impact hoch
- **A6** — ~~Genauigkeit der gelernten Gang-Zuordnung untersuchen~~ **Ursache gefunden, Punkt
      aufgelöst (2026-08-30):** Das Märkte-Interview hat es root-caused —
      `findAisleForProduct`/`findAisleProductEntry` (`StoreDao.kt:31`/`:34`) matchen den
      Produktnamen exakt, ohne Normalisierung von Plural/Singular oder Klammerzusätzen
      (`Zwiebel` ↔ `Zwiebeln`). Umsetzung jetzt in [maerkte](../maerkte/plan.md) A2, hier kein
      eigener Punkt mehr.
- [x] **A7** — Abhaken auf dem Wear-Screen ausbauen (`ShoppingListWearScreen.kt`) · M · Impact
      mittel — setzt das Wear-Modul aus [plattform](../plattform/plan.md) voraus —
      **umgesetzt (2026-09-01) zusammen mit plattform A3:** Screen lebt jetzt als
      `WearShoppingScreen.kt` im neuen `:wear`-Modul, Abhaken sendet eine `MessageClient`-
      Nachricht (`/toggle_item`) ans Handy statt direkt in Room zu schreiben (die Uhr hat keine
      eigene DB mehr) — App-seitig verarbeitet `WearMessageListenerService`
      (`data/wear/`) das über `ShoppingRepository.toggleChecked()`, der neue Zustand kommt als
      frischer `DataItem`-Push zurück. Details siehe plattform A3, inkl. der dortigen
      Einschränkung zum Installationsweg. **Nachtrag 2026-12-05:** hat nie funktioniert
      (Paketname der Uhr-App ≠ Handy-App, Data Layer verbindet sie deshalb nicht) — Neuaufbau mit
      allen Uhr-Wünschen in [plattform](../plattform/plan.md) A5.

**Neu am 2026-12-09** (Vorschlag 9 „Schnell erfassen“, Frage 20 in
[plattform](../plattform/plan.md)). Die anderen neuen Wege in die Liste — Widget, App-Kürzel und
Teilen aus anderen Apps — stehen in plattform A8–A10; alle nutzen denselben Zerleger für
Freitext. Umsetzungsplan:
[../plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md](../plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md).

- [x] **A8** — Spracheingabe in der Schnelleingabe: Mikrofon-Knopf im leeren Eingabefeld (an der
      Stelle des „+“), Sprach-Dialog des Systems auf Deutsch. Das Gesprochene wird in Artikel
      zerlegt („Milch, zwei Liter Wasser und Brot“ → drei Artikel, Zahlwörter werden zur Menge)
      und landet **direkt** in der aktiven Liste, mit Gang-Zuordnung wie beim Tippen; eine Meldung
      „3 Artikel hinzugefügt“ bietet „Rückgängig“. Ohne Spracherkennung auf dem Gerät kein Knopf ·
      M · Impact mittel — **umgesetzt (2026-12-09):** `VoiceInput.kt` (Prüfung, Sprach-Dialog
      `de-DE`, `rememberVoiceLauncher`), `<queries>`-Eintrag im Manifest, Mikrofon in der
      Schnelleingabe, `addSpokenItems` legt alle erkannten Einträge in der aktiven Liste an,
      „Rückgängig“ löscht sie wieder (`softDeleteItemsById`, überspringt inzwischen gelöschte).
      Die Meldung mit „Rückgängig“ bleibt länger stehen (lang statt kurz). Test:
      `ShoppingRepositoryQuickCaptureTest`. Auf dem Gerät noch nicht geprüft.
- [x] **A9** — Rückgängig beim Löschen (umgesetzt 2026-12-11) (Idee 12 aus der Ideenliste vom 2026-12-09): Nach dem Löschen
      eines Artikels und nach „Erledigte löschen“ zeigt die Hinweisleiste „„Milch“ gelöscht“ bzw. „3
      Artikel gelöscht“ mit „Rückgängig“; ein Tipp holt genau diese Artikel zurück, mit Haken wie
      vorher, auch auf der Uhr und den anderen Handys. Bisher gibt es „Rückgängig“ nur nach der
      Spracheingabe (A8); Teilen zeigt stattdessen eine Vorschau. `ShoppingRepository.deleteCheckedItems`
      liefert dafür künftig die gelöschten IDs · S · Impact mittel. Umsetzungsplan:
      [../rezepte/A13-zuletzt-gekocht-foto-import-rueckgaengig.md](../rezepte/A13-zuletzt-gekocht-foto-import-rueckgaengig.md), Task 6.
- [x] **A10** — Eigene Gänge direkt beim Zuweisen anlegen, Zuordnung dauerhaft merken (umgesetzt
      2026-12-28, Wunsch des Nutzers): Der Gang-Dialog hat ein Feld „Neuer Gang“. Ein zugewiesener Gang
      gilt ab dann für das Produkt (`StoreRepository.rememberAisle`), auch Wochen später, auf allen
      Handys und unabhängig von Schreibweise und Menge („2 Milch“, „Milch 3,5%“). Ohne aktiven Markt
      legt die App „Mein Markt“ an. Behoben: Umbenennen und Zuweisen im Bearbeiten-Dialog
      überschrieben sich gegenseitig; bei zwei Einträgen von zwei Handys gewinnt der neuere; ein
      gelöschter Gang wird nicht mehr zugewiesen. Tests: `AisleMemoryTest` · M · Impact hoch.
      **Gerätetest steht aus.**

## Entscheidungen

| Datum | Entscheidung | Begründung |
|-------|--------------|------------|
| 2026-08-22 | Gang-Gruppierung bleibt unverändert, keine neue Sortierung | Interview: reicht, sobald die Zuordnung selbst stimmt (siehe A6) |
| 2026-08-22 | Erledigte Items bleiben manuell löschbar, kein Autoclean | Interview: volle Kontrolle gewünscht |
| 2026-08-22 | Barcode-Scan vorerst kein Ausbaufokus | Interview: wird nicht genutzt |
| 2026-08-22 | Offline-Pflicht für die Einkaufsliste bestätigt; Sync-Effizienz (Geschwindigkeit, Datenvolumen) als Priorität festgehalten | Interview: nicht verhandelbare Anforderung |
| 2026-08-22 | A4 umgesetzt: `LaunchedEffect(Unit)` in `HelgaNavGraph.kt` prüft jetzt zuerst `currentRoute == ROUTE_ONBOARDING`, bevor navigiert wird | Kleinster Eingriff, der die Zwangsnavigation auf den echten Erststart begrenzt, ohne Backstack-Restaurierung anzufassen |
| 2026-08-22 | A5 umgesetzt: neue `searchItemNames`/`searchIngredientNames`-Queries in `ShoppingDao`/`RecipeDao`, `suggestItems()` kombiniert lokale Treffer mit einem auf 1,5 s begrenzten Server-Aufruf (`withTimeoutOrNull`) | Globaler OkHttp-Timeout (15 s, `NetworkModule.kt`) bewusst nicht angetastet, da er Sync/KI/Bild-Upload mitbeträfe; lokale lösung deckt den Offline-Fall vollständig ab |
| 2026-12-09 | Gesprochene Artikel landen direkt in der Liste, mit „Rückgängig“ | Frage 20 in plattform: Gesprochenes ist kurz und gezielt, eine Vorschau wäre ein Tipp zu viel |
| 2026-12-09 | Ein gemeinsamer Freitext-Zerleger für Sprache, Teilen und Widget | Gleiche Regeln überall (Trennung an Komma, Zeilen, „und“; Zahlwörter → Menge), nur einmal zu testen |
| 2026-12-11 | Rückgängig nach „Artikel löschen“ und „Erledigte löschen“; zurück kommen nur Artikel, die noch als gelöscht da sind | Idee 12 (gewählt am 2026-12-11); gleiches Muster wie „Rückgängig“ nach der Spracheingabe (A8); ein anderes Gerät kann den Artikel inzwischen wiederhergestellt haben |
| 2026-12-28 | Gelerntes aus einem anderen Markt gilt, wenn der aktive Markt einen Gang gleichen Namens hat; eigene Zuordnung schlägt immer die eingebaute Stichwortliste | Ohne Rückfrage: Der Nutzer will ein Produkt nur einmal zuweisen |

---

**Phase 1 umgesetzt** (android-clean-architecture): ViewModels nutzen nur Repositories/UseCases; Details in [phasen/phase-1](../../phasen/phase-1-android-clean-architecture.md).

## Phase 2 (mobile-android-design)

- Phase 2 umgesetzt (2026-11-11): Theme, Insets, Strings, Rollen und Zustandserhalt für diesen Bereich angeglichen; siehe [phase-2](../../phasen/phase-2-mobile-android-design.md).

## Phase 3b (automatische Gang-Zuordnung)

- Neue Artikel bekommen ihren Gang automatisch (`AisleAssigner`): 1. gelernte Zuordnung des aktiven Markts (Handkorrektur gewinnt immer), 2. lokale Stichwortliste (605 Wörter, `AisleKeywords`/`AisleKeywordMatcher`) über die Gang-Kategorien mit einstufiger Ausweichkette, 3. Server-KI im Hintergrund (`AisleCategorizeWorker`, nur mit Netz, Ergebnis wird gelernt). Ohne aktiven Markt bleibt der Gang leer.
- Gemessene Trefferquote der Stichwortliste ohne Server: Pflichtliste 150/150, unabhängige Stichprobe 55/60 (≈ 92 %).
- Bekannte Grenzen (bewusst nicht behoben): zusammengesetzte Wörter mit irreführendem Kopf (`Apfelmus`, `Gemüsemais`), nachgestellte Sorten (`Joghurt Erdbeere`), seltene Wörter (`Spülmaschinentabs`, `Leinsamen`) — diese lösen das gelernte Lexikon oder die Server-KI.
- Die fünf Gang-Abfragen im `ShoppingListViewModel` entfallen; Zuordnung liegt im Repository.
- Details und Geräte-Prüfliste: [phase-3b](../../phasen/phase-3b-auswertung-gang-kategorien.md).

## Phase 8 (Gang-Zuordnung)

- Phase 8 umgesetzt (Stufe B, Gerätetests offen): Die KI-Zuordnung der Gänge lädt Artikel vor dem Schreiben neu und überschreibt keine zwischenzeitlich abgehakten, umbenannten oder zugeordneten Artikel; neue Läufe werden angehängt statt verworfen (`APPEND_OR_REPLACE`); siehe [phase-8](../../phasen/phase-8-server-haertung-und-robustheit.md).
