# Feature: Sync

> **Status:** Interview erledigt · Nachfragen „Sync schlanker" erledigt (2/2) · **Aufgaben:** 0 offen (9 erledigt) · **Stand:** 2026-12-09 · **Priorität:** ⭐⭐

Bidirektionaler Abgleich mit dem Homeserver, Last-Write-Wins. Kein eigener Screen, aber
Grundlage aller anderen Bereiche — und der einzige Bereich mit vorhandenen Tests.

## Umfang

| Ebene | Dateien |
|-------|---------|
| Engine | `app/src/main/kotlin/com/helga/android/data/sync/SyncEngine.kt`, `SyncWorker.kt`, `SyncScheduler.kt`, `NetworkObserver.kt`, `SyncStatus.kt`, `SyncStatusHolder.kt`, `ImageUploadWorker.kt`, `NotificationScheduler.kt` |
| Netzwerk | `app/src/main/kotlin/com/helga/android/data/remote/SyncApi.kt`, `SyncApiFactory.kt`, `app/src/main/kotlin/com/helga/android/data/remote/dto/SyncDto.kt` |
| DAO | `app/src/main/kotlin/com/helga/android/data/local/dao/SyncDao.kt` |
| UI | `app/src/main/kotlin/com/helga/android/ui/components/SyncStatusIcon.kt`; Statusanzeige und manueller Sync in `app/src/main/kotlin/com/helga/android/ui/settings/SettingsScreen.kt` |
| Server | `server/app/sync.py`, `server/app/db.py`; Endpunkt `/api/sync` in `server/app/main.py` |
| Tests | `app/src/test/kotlin/` — `SyncLwwTest.kt`, `SyncStatusTest.kt` |

## Ist-Analyse

- **Ablauf:** `GET /api/sync?since=<ts>` holt Serveränderungen, LWW-Merge in Room,
  `POST /api/sync` schiebt alle `dirty`-Records; danach werden die Dirty-Flags gezielt gelöscht
  (`clearDirtyFlagsExcept` in `SyncEngine.kt:99,202`) — bewusst nur für die Datensätze, die der
  Server übernommen hat.
- **Auslöser:** periodisch über `SyncWorker` (WorkManager, 15-Minuten-Intervall,
  `SyncScheduler.kt:29`), bei Netzwechsel über `NetworkObserver` und manuell aus den
  Einstellungen (`syncNow`). **Korrektur zur bisherigen Annahme:** Kein App-Start/Foreground-
  Trigger vorhanden — `CLAUDE.md` führt „App-Foreground" als Trigger auf, aber
  `syncScheduler.triggerOneShot()` wird im gesamten Code nur aus `NetworkObserver.kt:35` und aus
  einzelnen ViewModel-Schreibaktionen aufgerufen, nie beim App-Start oder Vordergrundwechsel.
- **Bilder faktisch teilweise bidirektional:** `ImageUploadWorker` lädt nur hoch, aber
  `RecipeDetailScreen.kt:420-422` lässt Coil bei fehlendem lokalem Cache vom Server laden
  (`ImageUrls.serverImageUrl`) — Bilder kommen so auf einem zweiten Gerät an, sobald der
  Datensatz gesynct ist und das Bild einmal online betrachtet wird. Kein proaktiver
  Download/Offline-Cache, echtes Offline-First für Bilder auf einem neuen Gerät fehlt.
- **Status:** `SyncStatusHolder` als Flow, `SyncStatusIcon` in der Top-Bar, Fehlertext in den
  Einstellungen.
- **Bilder:** `ImageUploadWorker` lädt lokal gespeicherte Bilder nach erfolgreichem Sync hoch.
- **Benachrichtigungen:** `NotificationScheduler` für Einkaufstag- und Koch-Erinnerung.
- **Abdeckung:** `SyncEngine` bedient 20 Entity-Typen über `SyncDao` (`*Timestamps`-Abfragen),
  dazu `recipeHistory` und `recipeFeedback` über deren eigene DAOs.

## Bekannte Lücken

### Funktion & UX
Offen bis zum Interview.

### Code-Qualität
Keine `!!`-Zugriffe im Sync-Paket. `SyncEngine.kt` ist die zentrale Klasse mit der höchsten
Änderungslast — jede neue Entity berührt sie an drei Stellen (Timestamps, Push, Dirty-Clear).
Ob sich das generisch fassen lässt, ist eine eigene Frage.

### Tests
Die einzigen Tests des Projekts liegen hier: `SyncLwwTest.kt` prüft die LWW-Logik,
`SyncStatusTest.kt` den Status-Flow. Nicht abgedeckt: Konfliktfälle mit gleichem Zeitstempel,
Teilfehler beim Push, Abbruch mitten im Sync.

### Sync
**Stand bei Interview (2026-08-30):** Zwei Entities waren nicht angebunden — beide in ihren
Fachbereichen als Aufgabe geführt:
- `WeekplanTemplateEntity`, `WeekplanTemplateEntryEntity` → [wochenplan](../wochenplan/plan.md), A1
- `OffProductEntity` → [naehrwerte](../naehrwerte/plan.md), A2 (DAO und Server sind fertig, nur der Aufruf fehlt)

Damit waren 22 von 25 Entities angebunden. Ein wiederkehrendes Muster: eine neue Entity wird
angelegt und der Sync-Anschluss vergessen. Eine Prüfung, die das automatisch bemerkt, wäre
wirksamer als jede Einzelkorrektur — siehe Backlog A1.

**Update 2026-08-31:** Beide Lücken geschlossen — Vorlagen-Feature per wochenplan A1 komplett
entfernt statt angebunden, `OffProductEntity` per naehrwerte A2 angebunden. Damit sind aktuell
alle 23 verbliebenen Entities angebunden (0 offene Lücken), und `SyncCompletenessTest.kt`
(Backlog A1 hier) bewacht das automatisch für künftige neue Entities.

### Befunde 2026-12-09 (Vorschläge 16–18: Bilder, schlanker Sync, Aufräumen)

Beim Lesen des Codes für die Ideenliste gefunden; Basis Commit `80e48aa`.

**Bug — Cursor überspringt fremde Änderungen.** `SyncEngine.kt:109` speichert
`maxOf(pull.serverTs, pushResponse.serverTs)`. Der Server vergibt pro Push genau eine neue
Commit-Nummer (`server/app/sync.py:176`). Schiebt ein anderes Gerät zwischen unserem Pull und
unserem Push etwas hoch, bekommt es eine Nummer zwischen beiden Werten — unser Cursor springt
darüber, und diese Änderungen kommen auf diesem Gerät **nie** an (erst nach einer
Neuinstallation). Das Fenster ist kurz, wird aber bei zwei aktiven Handys (Frage 2) mit jedem Sync
erneut geöffnet. Bereits übersprungene Datensätze lassen sich nur durch einen einmaligen
Voll-Abgleich zurückholen.

**Bug — Favorit und persönliche Notizen gehen verloren.** `RecipeDto.toEntity()`
(`SyncEngine.kt:293`) setzt `isFavorite`, `personalNotes` und `localImageUri` nicht — sie fallen
beim Übernehmen einer neueren Server-Version auf den Standardwert zurück. Ein Stern auf dem einen
Handy (Bewertung ändert `updatedAt`) löscht also auf dem anderen Handy Favorit und Notizen dieses
Rezepts. Gleiches gilt für `localImageUri` bei Bons (`ReceiptDto.toEntity()`, `:537`): ein noch
nicht hochgeladenes Foto verliert seinen Upload-Auftrag. Der Server kennt Favorit und Notizen gar
nicht (`TABLE_COLUMNS` und `RecipeRecord` ohne diese Felder).

**Datenvolumen und Laufzeit:**
- Jede Schreibaktion (88 Aufrufstellen von `triggerOneShot()`) startet sofort die Kette Sync →
  Upload → Download mit `REPLACE` (`SyncScheduler.kt:42`). Zehn Haken im Laden = bis zu zehn
  Abgleiche.
- Jeder Abgleich schickt einen Push, auch ohne Änderungen (`SyncEngine.kt:104-105`), und der Server
  zählt dafür die Commit-Nummer hoch.
- `applyServerChanges` (`SyncEngine.kt:119`) liest bei jedem Pull **und** jedem Push-Ergebnis die
  Zeitstempel aller 25 Tabellen, auch wenn der Server für die Tabelle nichts geschickt hat.
- `/api/sync` antwortet unkomprimiert. JSON mit vielen gleichen Feldnamen schrumpft mit GZip
  stark (Probe mit 200 Rezepten: 836 KB → 112 KB, Faktor 7,5); OkHttp entpackt das ohne
  Code-Änderung, sobald der Server es schickt.
- `ImageDownloadWorker` fordert bei **jedem** Lauf der Kette jedes Rezept- und Bon-Bild erneut an
  (`loader.execute()` je Bild). Der Coil-Lader in `HelgaApp.kt:63` beachtet die Cache-Header des
  Servers; `FileResponse` schickt keine Gültigkeitsdauer, also fragt Coil bei jedem Bild erneut
  beim Server nach. Die Dateinamen sind UUIDs (`server/app/main.py:133`) — ein Bild ändert sich
  unter seinem Namen nie, darf also unbegrenzt aus dem Cache kommen.

**Löschmarker wachsen unbegrenzt.** Gelöschte Datensätze bleiben als `deleted = 1` für immer in
Room — nur Bons haben eine eigene Aufbewahrungsfrist. Jede Liste, jeder abgehakte und gelöschte
Artikel bleibt auf dem Handy liegen und wird bei Abfragen mitgeschleppt.

## Fragen

**Aus dem Einkaufslisten-Interview:** Sync-Geschwindigkeit und Datenvolumen sind dem Nutzer
explizit wichtig — die Einkaufsliste muss offline funktionieren, der Sync danach schnell und
datensparsam sein. Als Priorität für dieses Interview vermerkt.

1. **Fällt dir im Alltag auf, wenn der Sync scheitert, oder merkst du es erst an fehlenden
   Daten?**
   Antwort: Ist mir noch nie negativ aufgefallen — bezogen auf sichtbare Fehleranzeigen.
2. **Nutzt du mehr als ein Gerät?**
   Antwort: Ja, mehrere Geräte aktiv.
3. **Wie oft ist der Server erreichbar?**
   Antwort: Dauerhaft erreichbar.
4. **Gab es schon Datenverlust oder überschriebene Änderungen durch Last-Write-Wins?**
   Antwort: Kein bewusster LWW-Konflikt, aber ein konkreter Vorfall: eine neu angelegte
   Urlaubs-Einkaufsliste erschien auf dem zweiten Gerät (Ehefrau) erst sehr spät. Root Cause
   siehe oben — der App-Foreground-Trigger aus `CLAUDE.md` existiert im Code nicht; bei
   dauerhaft aktivem Netz feuert `NetworkObserver` nicht (kein Connectivity-Wechsel), also blieb
   nur der 15-Minuten-Worker, der von Android zusätzlich verzögert werden kann.
5. **Soll die App beim Öffnen/Vordergrund automatisch synchronisieren?**
   Antwort: Ja, unbedingt — behebt den Vorfall direkt.
6. **Automatische Prüfung gegen vergessene Sync-Anbindungen sinnvoll?**
   Antwort: Ja.
6b. **Sollen Sync-Konflikte sichtbar gemacht werden, statt still per LWW entschieden zu
    werden?**
    Antwort: Nein, still per LWW reicht — kein bekannter Vorfall mit verlorenen Änderungen.
7. **Bilder auch in die Gegenrichtung synchronisieren?**
   Antwort: Ja, wichtig, dass Bilder auf allen Geräten ankommen. Faktisch bereits teilweise
   gelöst (Coil-Fallback aufs Server-Bild, siehe Ist-Analyse) — es fehlt der proaktive
   Offline-Download für ein neues/zweites Gerät.

### Nachfragen „Sync schlanker" (2026-12-09)

Anlass: Der Nutzer hat aus der Ideenliste die Vorschläge 16 (Bilder nicht bei jedem Sync neu
laden), 17 (Sync schlanker) und 18 (Gelöschtes endgültig aufräumen) gewählt. Befunde siehe
„Befunde 2026-12-09" oben.

8. **Wo sollen gelöschte Einträge endgültig aufgeräumt werden?** (Die Server-Regeln verbieten
   endgültiges Löschen, weil ein Gerät, das lange offline war, sonst Löschungen verpasst.)
   Antwort: **Nur auf dem Handy** — gelöschte Einträge verschwinden 30 Tage nach dem
   erfolgreichen Sync endgültig vom Handy; der Server behält seine Löschmarker.
9. **Favorit und persönliche Notizen gehen bei einem Abgleich verloren — mit in den Plan?**
   Antwort: **Ja, mitsyncen** — Favorit und Notizen gehen über den Server auf alle Geräte und
   überleben jeden Abgleich; ein Favorit gilt dann für alle Geräte.

**Ohne Rückfrage entschieden** (technisch, siehe Entscheidungen vom 2026-12-09): Cursor-Fix ohne
Server-Änderung, GZip nur für `/api/sync`, Schreib-Syncs 2 s bündeln, Bilder unbegrenzt aus dem
Cache, einmalige Zusammenführung von Favoriten und Notizen als Vereinigung.

## Ziele

- App-Foreground-Sync-Trigger ergänzen — schließt die Lücke zwischen der `CLAUDE.md`-Doku und
  dem tatsächlichen Code und behebt den geschilderten Vorfall direkt.
- Automatisierte Prüfung gegen vergessene Sync-Anbindungen einführen, damit sich das Muster
  „neue Entity, Sync-Anschluss vergessen" nicht wiederholt.
- Bilder proaktiv im Hintergrund herunterladen, damit sie auch offline auf einem neuen Gerät
  verfügbar sind, statt nur bei Bedarf live vom Server geladen zu werden.
- ~~Bestehende Sync-Mechanik (LWW, Connectivity-Trigger, periodischer Worker, Datensparsamkeit)
  unverändert lassen — kein bewusster Datenverlust bekannt, Server ist dauerhaft erreichbar.~~
  **Revidiert am 2026-12-09:** LWW, Trigger und periodischer Worker bleiben, aber der Ablauf wird
  schlanker und zwei Datenverlust-Fehler werden behoben (Befunde 2026-12-09):
  - Kein Gerät verpasst mehr Änderungen eines anderen (Cursor-Fix + einmaliger Voll-Abgleich).
  - Favorit und Notizen sind auf allen Geräten gleich und gehen nie mehr verloren.
  - Ein Abgleich ohne Änderungen kostet nur einen kleinen, komprimierten Pull — kein Push, keine
    Bild-Anfragen, keine Zeitstempel-Abfragen für unberührte Tabellen.
  - Tipp-Serien (Abhaken im Laden) werden zu einem Abgleich gebündelt.
  - Gelöschtes verschwindet 30 Tage nach dem Sync vom Handy; der Server bleibt unverändert sicher.

## Backlog

Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

- [x] **A1** — Test, der alle Entities aus `AppDatabase` gegen `SyncDto`/`SyncEngine` abgleicht und bei fehlendem Anschluss fehlschlägt · M · Impact hoch — bestätigter Bedarf aus dem Interview —
  **umgesetzt:** `SyncCompletenessTest.kt` (reines JVM-Test analog zu `SyncLwwTest`, keine
  Android-Runtime nötig). Liest `AppDatabase.kt`/`SyncEngine.kt` als Quelltext, extrahiert alle
  `<Name>Entity::class`-Einträge aus dem `entities = [...]`-Block per Regex und prüft für jede,
  ob `SyncEngine.kt` sowohl `fun <Name>Entity.toDto(): <Name>Dto` als auch
  `fun <Name>Dto.toEntity(): <Name>Entity` enthält — das durchgängige Namensmuster aller 23
  bestehenden Mapper. Ein mitgeführtes, aktuell leeres `intentionallyLocalOnly`-Set erlaubt
  künftige bewusste Ausnahmen mit Begründung. Verifiziert: Test schlägt fehl, wenn eine Entity
  ohne Mapper-Paar eingespeist wird (Positiv- und Negativfall geprüft, letzterer über einen
  temporären Test-Patch statt Produktivcode).
- [x] **A2** — Tests für Konfliktfälle: gleicher Zeitstempel, Teilfehler beim Push, Abbruch mitten im Sync · M · Impact hoch
      — **umgesetzt (2026-09-01):** Anders als die zuvor nachgezogenen Tests lässt sich hier keine
      reine Formel extrahieren — alle drei Fälle sind Eigenschaften der Ablaufsteuerung in
      `SyncEngine.runFullSync()` selbst (Reihenfolge Pull→Push→Cursor speichern, was bei einem
      Fehler dazwischen bereits committet ist), nicht isolierbare Vergleichslogik wie bei
      `filterServerWins` (das bereits `SyncLwwTest.kt` abdeckt). Deshalb `SyncEngineTest.kt` mit
      MockK direkt gegen die echte `SyncEngine`-Klasse (16 Konstruktor-Dependencies, alle bis auf
      `database`/`apiFactory`/`api` als `relaxed`-Mocks). `database.withTransaction {}`
      (Room-KTX-Extension) läuft ohne echte Room-Instanz nicht — über
      `mockkStatic("androidx.room.RoomDatabaseKt")` (die von Kotlin generierte
      Multifile-Facade-Klasse) auf direktes Ausführen des Transaktions-Blocks gemockt. 6 Tests:
      gleicher Zeitstempel behält die lokale Version, ein echt neuerer Server-Datensatz wird
      übernommen, Teilfehler beim Push (Server nimmt einen Datensatz an — dessen dirty-Flag wird
      gezielt gelöscht — und lehnt einen anderen ab, weil er dort selbst neuer ist — der wird
      stattdessen lokal überschrieben), Abbruch mitten im Sync (Push wirft eine `IOException`,
      nachdem der Pull schon angewendet wurde: die Pull-Daten bleiben erhalten, aber
      `preferences.saveLastSyncTs()` wird nicht aufgerufen, damit der nächste Versuch sauber vom
      alten Cursor neu startet statt den fehlgeschlagenen Push zu verlieren). Zwei der sechs Tests
      sind gleichzeitig die Regressionstests für [rezepte](../rezepte/plan.md) A4 (siehe dort) —
      empirisch verifiziert, dass sie gegen den alten Code tatsächlich fehlschlagen (per `git
      stash` kurz zurückgesetzt und erneut laufen lassen), keine Attrappe.
- [x] **A3** — App-Foreground-Sync-Trigger implementieren (z. B. `ProcessLifecycleOwner` in der
  Application-Klasse, `syncScheduler.triggerOneShot()` beim Vordergrundwechsel): kein
  bestehender Code-Pfad ruft das aus, obwohl `CLAUDE.md` es als Trigger dokumentiert · S ·
  Impact hoch — root-caused Vorfall aus dem Interview — **umgesetzt:** neue
  `ForegroundSyncObserver` (Muster von `NetworkObserver`), registriert sich auf
  `ProcessLifecycleOwner`, `onStart()` triggert `syncScheduler.triggerOneShot()`; in `HelgaApp`
  neben `networkObserver.start()` gestartet
- [x] **A4** — Bilder proaktiv im Hintergrund herunterladen (Download-Pendant zu
  `ImageUploadWorker`), damit sie auch offline auf einem neuen/zweiten Gerät verfügbar sind ·
  M · Impact mittel — **umgesetzt:** neuer `ImageDownloadWorker`, in `SyncScheduler.triggerOneShot()`
  ans Ende der bestehenden Kette gehängt (Sync → Upload → Download), damit erst die durch den
  Sync neu bekannten `imagePath`-Werte anderer Geräte vorliegen, bevor geladen wird. Neue
  DAO-Queries `recipesNeedingImageDownload()`/`receiptsNeedingImageDownload()`
  (`localImageUri = '' AND imagePath != ''`). Lädt bewusst nicht in eine eigene Datei/Feld,
  sondern per `applicationContext.imageLoader.execute()` proaktiv in Coils bestehenden
  Disk-Cache (derselbe, den `AsyncImage` beim Anzeigen ohnehin nutzt) — spart eine
  Room-Migration und einen neuen Uri-Zustand, der mit `localImageUri` (das für
  `ImageUploadWorker` „muss noch hochgeladen werden" bedeutet) kollidiert hätte. Nutzt denselben
  authentifizierten `ImageLoader` wie die App (Coil-Singleton über `HelgaApp.newImageLoader()`,
  X-Api-Key-Header bereits verdrahtet).

**Neu am 2026-12-09** (Vorschläge 16–18 und Frage 9). Reihenfolge der Umsetzung: A7 → A9 → A6 →
A5 → A8. Umsetzungsplan gemeinsam mit plattform A7–A10 und einkaufsliste A8:
[../plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md](../plattform/A7-schneller-build-schlanker-sync-schnell-erfassen.md).

- [x] **A5** — Bilder nur einmal laden: Coil-Lader mit `respectCacheHeaders(false)` (Bildnamen sind
      UUIDs, der Inhalt ändert sich nie); `ImageDownloadWorker` überspringt Bilder, die schon im
      Disk-Cache liegen (`diskCache.openSnapshot(url)`), lädt fehlende ohne Speicher-Cache und
      wiederholt nur bei Netzfehlern, nicht bei einem fehlenden Bild (HTTP 404); der Server
      schickt für `/api/images/*` `Cache-Control: private, max-age=31536000, immutable` · S ·
      Impact hoch — **umgesetzt (2026-12-09):** `prefetchImages()` in
      `data/sync/ImagePrefetch.kt` entscheidet Überspringen und Wiederholen (HTTP 400–499 = Bild
      fehlt, erledigt; Netz- und Serverfehler = später erneut), `ImageDownloadWorker` liefert nur
      Cache-Abfrage und Download. Tests: `ImagePrefetchTest` (3), `server/tests/test_images_cache.py`
      (2, davon einer für 404).
- [x] **A6** — Sync schlanker: `/api/sync` antwortet GZip-komprimiert, wenn der Client es anbietet
      (nur dieser Endpunkt, die KI-Streams bleiben unberührt); kein Push ohne Änderungen;
      Zeitstempel nur für Tabellen lesen, für die der Server etwas geschickt hat;
      `triggerOneShot()` startet erst nach 2 s Ruhe (Tipp-Serien → ein Abgleich), Vordergrund,
      Netzwechsel und „Jetzt synchronisieren" laufen sofort über das neue `triggerNow()` · M ·
      Impact hoch — **umgesetzt (2026-12-09):** Server: `_sync_response()` in `main.py` für beide
      `/api/sync`-Routen (`gzip.compress`, Stufe 6, `Content-Encoding: gzip`, `Vary:
      Accept-Encoding`), die App bekommt GZip über OkHttp ohne Zutun. App: `filterServerWins()`
      liest die Zeitstempel erst, wenn der Server für die Tabelle etwas geschickt hat;
      `SyncScheduler.triggerOneShot()` wartet `WRITE_SYNC_DELAY_SECONDS = 2`, `triggerNow()` startet
      sofort. „Kein Push ohne Änderungen“ kam schon mit A7. Abweichung: Auch „Verbindung testen und
      speichern“ und „Lokale Daten zurücksetzen“ in den Einstellungen nutzen `triggerNow()` — beides
      startet bewusst einen Abgleich, keine Schreibaktion. Tests: `server/tests/test_sync_gzip.py`
      (4, davon einer für den API-Key), neuer Fall in `SyncEngineTest`.
- [x] **A7** — Cursor-Bug beheben: neuer Cursor = Push-Nummer nur, wenn sie direkt auf die
      Pull-Nummer folgt (dann lag kein fremder Commit dazwischen), sonst die Pull-Nummer; ohne Push
      gilt die Pull-Nummer. `SYNC_PROTOCOL_VERSION` 1 → 2: jedes Gerät holt einmal alles neu und
      damit auch bisher übersprungene Datensätze · S · **Impact hoch** (Datenverlust) —
      **umgesetzt (2026-12-09):** `nextSyncCursor()` in `data/sync/SyncCursor.kt`,
      `SyncPushRequest.hasRecords()` in `SyncDto.kt` — `runFullSync()` pusht nur noch bei
      Änderungen (Teil von A6). Tests `SyncCursorTest` (4) und drei neue Fälle in
      `SyncEngineTest`; der Test „aborted sync“ braucht jetzt einen geänderten Datensatz, sonst
      gäbe es keinen Push mehr.
- [x] **A8** — Löschmarker auf dem Handy aufräumen (Frage 8): Datensätze mit `deleted = 1`,
      `dirty = 0` und `updatedAt` älter als 30 Tage endgültig löschen, in allen 25 gesyncten
      Tabellen, höchstens einmal am Tag im `SyncWorker`; die Bilddatei eines so gelöschten Rezepts
      oder Bons auf dem Handy wird mit entfernt. Server unverändert. Test gegen vergessene Tabellen
      nach dem Muster von `SyncCompletenessTest` · M · Impact mittel — **umgesetzt (2026-12-09):**
      `SyncDao` hat je Tabelle eine `purge…`-Abfrage und `purgeTombstones()` (eine Transaktion,
      Kinder vor Eltern); dazu räumt es Zutaten, Schritte und Einkaufsartikel ab, deren Rezept bzw.
      Liste nicht mehr existiert. `TombstonePurger` läuft nach einem erfolgreichen Sync im
      `SyncWorker`, löscht Bilddateien nur im App-Ordner und merkt sich den Lauf
      (`AppPreferences.lastTombstonePurgeAt()`). Tests: `TombstonePurgeCompletenessTest` (2),
      `TombstonePurgerTest` (3). Bekannte Restlücke: Schlagworte, Kategorien, Vorräte, Gänge und
      Gang-Produkte gelöschter Eltern bleiben als Waisen liegen (klein, bei Bedarf nachziehen).
      **Nachbesserung nach dem Abschluss-Review (2026-12-10):** Das Abräumen von Zutaten, Schritten
      und Einkaufsartikeln ohne Eltern-Zeile ist wieder entfernt. Holt ein anderes Gerät ein
      Rezept oder eine Liste zurück, schickt der Server die unveränderten Kinder nicht noch einmal;
      aufgeräumt fehlten sie auf diesem Handy. Aufgeräumt werden nur noch Löschmarker — Kinder
      gelöschter Eltern bleiben wie vor A8 liegen (wie die Restlücke oben). Der Sync überspringt
      Bon-Positionen, deren Bon auf dem Handy schon aufgeräumt ist; vorher verletzten sie den
      Fremdschlüssel, und jeder weitere Abgleich wäre gescheitert. Tests:
      `TombstonePurgeCompletenessTest` „purging removes only tombstones, never live rows“, zwei
      neue Fälle in `SyncEngineTest`.
- [x] **A9** — Favorit und persönliche Notizen mitsyncen (Frage 9): Server-Spalten `is_favorite`
      und `personal_notes` (fehlen die Felder in einem Push — alte App —, bleibt der Serverwert
      erhalten); `RecipeDto` mit beiden Feldern; beim Übernehmen einer Server-Version bleibt das
      rein lokale `localImageUri` erhalten (Rezepte und Bons). Einmalige Zusammenführung beim
      ersten Sync nach dem Update: Favorit = lokal **oder** Server, Notizen — ist eine Seite leer,
      gilt die andere, zwei verschiedene Texte werden untereinander zusammengefügt; danach
      normales LWW · M · **Impact hoch** (Datenverlust) —
      **umgesetzt (2026-12-09):** Server: Spalten in `CREATE TABLE` und `ADDED_COLUMNS`,
      `KEEP_IF_ABSENT` in `sync.py` (der Upsert lässt fehlende Felder aus), Pull-Antwort mit
      `features: ["recipe_extras"]`. App: `RecipeDto.isFavorite`/`personalNotes` (`null` = alter
      Server, der lokale Wert bleibt), `data/sync/LocalFieldMerge.kt` (`toEntityKeeping`,
      `mergeNotes`); die lokalen Felder werden in Blöcken zu 500 IDs in derselben Transaktion
      gelesen wie der Upsert, Bons behalten zusätzlich `source`. Die Zusammenführung merkt sich
      `AppPreferences.recipeExtrasMerged()`; Abmelden vom Server setzt sie zurück. Abweichung: Die
      Room-Spalte heißt `is_favorite`, die Abfragen lesen sie als `is_favorite AS isFavorite`.
      Tests: `server/tests/test_sync_recipe_extras.py` (3), `LocalFieldMergeTest` (7), fünf neue
      Fälle in `SyncEngineTest`.
      **Nachbesserung nach dem Abschluss-Review (2026-12-10):** Die alte App leert Favorit und
      Notizen, wenn sie ein Rezept vom Server übernimmt. Wird der Server vor allen Handys
      aktualisiert, verliert ein Handy mit alter App seine Werte an den Rezepten, die ein schon
      aktualisiertes Handy hochgeladen hat; danach sah es die fremden Werte nicht (gleicher
      Zeitstempel) und hätte sie beim nächsten Bearbeiten überschrieben. Jetzt vereint der erste
      Abgleich auch Rezepte mit gleichem Zeitstempel, ein lokal neueres Rezept bekommt Favorit und
      Notizen des Servers dazu (`RecipeDao.uniteFavoriteAndNotes`), und eine Vereinigung, die erst
      aus der Antwort auf den Upload entsteht, bleibt zum Hochladen markiert — mit einem
      Zeitstempel über dem des Servers (`uploadIfUnitedDiffers`). Die Anleitung verlangt beim
      Update auf diesen Stand: erst alle Handys, zuletzt der Server. Tests: drei neue Fälle in
      `SyncEngineTest`.
- [ ] **A10** — Bon vom Server übernehmen, ohne seine Positionen zu verlieren (gefunden beim
      Abschluss-Review 2026-12-10, älter als A7–A9): `ReceiptDao.upsertReceipts` schreibt mit
      `REPLACE`; SQLite löscht dabei die alte Zeile, und mit dem Fremdschlüssel (`CASCADE`, Room
      schaltet `foreign_keys` ein) können die Positionen des Bons auf dem Handy mitverschwinden,
      wenn sie nicht im selben Abgleich mitkommen. Vorschlag: `@Upsert` (UPDATE statt
      Löschen + Einfügen) und ein Room-Test, der einen Bon mit Positionen überschreibt · S ·
      Impact mittel

## Entscheidungen

| Datum | Entscheidung | Begründung |
|-------|--------------|------------|
| 2026-08-30 | App-Foreground-Sync-Trigger wird ergänzt | Behebt einen konkret erlebten Vorfall (späte Einkaufsliste), schließt Doku/Code-Lücke |
| 2026-08-30 | Automatisierte Sync-Vollständigkeitsprüfung wird eingeführt | Verhindert Wiederholung des „vergessene Entity"-Musters |
| 2026-08-30 | Bilder bekommen einen proaktiven Download-Mechanismus | Nutzer legt Wert auf Bilder auf allen Geräten, auch offline |
| 2026-08-30 | Konflikt-Sichtbarkeit (Frage 5 aus der urspr. Liste) bleibt wie bisher still per LWW | Kein bewusster Datenverlust bekannt, kein Bedarf an sichtbarer Konfliktauflösung geäußert |
| 2026-12-09 | Gelöschtes nur auf dem Handy endgültig entfernen: 30 Tage nach dem Sync, nur `dirty = 0`; Server behält Löschmarker | Frage 8. Ein Gerät, das lange offline war, bekommt jede Löschung trotzdem; Server-Regel „nie physisch löschen" bleibt |
| 2026-12-09 | Favorit und Notizen werden gesynct; beim ersten Sync nach dem Update einmalig vereinigt | Frage 9. Beide Handys haben heute eigene Favoriten — beim Umstieg soll keines etwas verlieren |
| 2026-12-09 | Push-Felder `is_favorite`/`personal_notes` sind auf dem Server optional, fehlend = Serverwert behalten | Ein Handy mit der alten App würde sonst bei jeder Rezeptänderung den Favoriten auf dem Server löschen |
| 2026-12-09 | Cursor-Fix nur in der App: Push-Nummer übernehmen, wenn sie = Pull-Nummer + 1 ist | Der Server zählt pro Push genau +1 (`sync.py:176`), also beweist die Lücke von 1, dass kein fremder Commit dazwischen lag. Kein Server-Update nötig |
| 2026-12-09 | Sync-Protokoll 2 erzwingt einmal einen Voll-Abgleich | Nur so kommen Datensätze zurück, die der alte Cursor schon übersprungen hat. Mit GZip (A6) kostet das einmalig wenig |
| 2026-12-09 | GZip nur im Endpunkt `/api/sync`, keine `GZipMiddleware` | Die Middleware von Starlette 0.41 puffert auch SSE-Antworten — KI-Texte kämen nicht mehr Stück für Stück |
| 2026-12-09 | Schreibaktionen starten den Sync nach 2 s Ruhe; Vordergrund, Netzwechsel und „Jetzt synchronisieren" sofort | Tipp-Serien werden ein Abgleich; der Vorfall „Liste kommt spät an" (Frage 4) bleibt behoben, weil der Vordergrund-Sync sofort läuft |
| 2026-12-09 | Bilder dürfen unbegrenzt aus dem Cache kommen | Bildnamen sind UUIDs, ein Bild ändert sich unter seinem Namen nie |
| 2026-12-09 | Abmelden vom Server setzt die Zusammenführung von Favorit und Notizen zurück | Die Zusammenführung gilt pro Server: Ein anderer Server bekommt beim ersten Abgleich wieder beide Seiten vereint, kein Favorit geht verloren |

**Phase 3a:** Bons (`Receipt`, `ReceiptItem`) laufen seit Phase 3a außerhalb des Voll-Syncs über ein eigenes bon-weises Protokoll (`ReceiptSyncer`, `/api/receipts`); Regeln in `.claude/guidelines/sync-patterns.md`, Abschnitt „Server-Archiv mit lokalem Cache".

## Phase 4 (fastapi-templates)

- Phase 4 umgesetzt (Stufe B, 2026-11-12): Sync-Endpunkte liegen in `server/app/sync_api.py`; Sync-Logik (`sync.py`) und Protokoll sind unverändert. Der Server arbeitet nicht ohne `API_KEY` (außer `ALLOW_NO_AUTH=1`): die Worker brechen mit „API_KEY fehlt …“ ab, bei mehreren Uvicorn-Workern startet der Supervisor sie neu und der Container wird `unhealthy` (siehe Phase 5). Bild-Upload mit 8-MiB-Limit (`images_api.py`). Siehe [phase-4](../../phasen/phase-4-fastapi-templates.md).

## Phase 5 (multi-stage-dockerfile)

- Phase 5 umgesetzt (Stufe B, 2026-11-12): `server/Dockerfile` ist mehrstufig (`builder`, `test`, `runtime`), `server/.dockerignore` begrenzt den Build-Kontext, `recipe-scrapers==15.13.0` ist gepinnt, `make docker-test` führt die Tests im Container aus. Der Prod-Compose ist gehärtet (`read_only`, `tmpfs /tmp`, `cap_drop: ALL`, `no-new-privileges`); der Healthcheck steht nur noch im Dockerfile. UID 1000 bleibt. Image 200 MB → 194 MB (Prototyp-Erwartung bestätigt).
- Korrektur zum Startverhalten ohne `API_KEY` (siehe oben, Phase 4): Mit mehreren Uvicorn-Workern beendet sich der Container nicht. Die Worker brechen mit `API_KEY fehlt …` ab und werden neu gestartet; der Container wird `unhealthy`. Das war schon vor Phase 5 so.
- Siehe [phase-5](../../phasen/phase-5-multi-stage-dockerfile.md).

## Phase 6 (Code-Review Phasen 1–5)

- Review-Bericht mit Befunden je Block: [review-bericht](../../phasen/phase-6-daten/review-bericht.md). Behoben: V11 (Bon-Foto-I/O im Event-Loop über `asyncio.to_thread`) und V4 (SSRF-Schutz sperrt alles nicht global Routbare, u. a. 100.64.0.0/10). Offene Entscheidungen zum Bon-Protokoll (z. B. `server_seq` bei Parse-Status, Eingabe-Limits der Bon-Modelle) stehen im Bericht.

## Phase 7 (Fixes aus dem Testlauf)

- Phase 7 umgesetzt (Stufe B, Gerätetests offen): F3 („Letzter Sync" zeigt die echte Uhrzeit statt des Server-Zählers); Bon-Protokoll mit Lost-Update-Schutz (`keepsLocalChange`), abgelehnten Pushes und `@Upsert` statt `REPLACE`; siehe [phase-7](../../phasen/phase-7-fixes-und-markdown-import.md).

## Phase 8 (Server-Härtung)

- Phase 8 umgesetzt (Stufe B, Gerätetests offen): `GuardMiddleware` prüft `X-Api-Key` und Größe vor dem Body (401/413), Eingabe-Limits für Bons, Stream-Fehler → 502, Weiterleitung ohne `Location` → 422, Basis-Image und `pytest` gepinnt; siehe [phase-8](../../phasen/phase-8-server-haertung-und-robustheit.md).
