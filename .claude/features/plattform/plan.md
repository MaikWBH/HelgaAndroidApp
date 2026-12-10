# Feature: Plattform-Integration

> **Status:** Interview erledigt · Symbol-Frage erledigt (1/1) · Fragen „Schnell erfassen“ erledigt (2/2) · **Aufgaben:** 0 offen (10 erledigt) · **Stand:** 2026-12-09 · **Priorität:** ⭐

Alles, was die App mit dem Gerät und der Auslieferung verbindet: Widget, Wear OS, Share-Target,
Build und CI. Kein Fachbereich, sondern die Hülle.

## Umfang

| Ebene | Dateien |
|-------|---------|
| Widget | `app/src/main/kotlin/com/helga/android/ui/widget/TodayRecipeWidget.kt`; ab A8 zusätzlich `ShoppingListWidget.kt` |
| Wear OS | `wear/` (Uhr-App), `app/src/main/kotlin/com/helga/android/data/wear/` (Handy-Seite der Data-Layer-Bridge); ab A5 zusätzlich `wear-protocol/` |
| Einstieg | `app/src/main/kotlin/com/helga/android/MainActivity.kt`, `app/src/main/kotlin/com/helga/android/HelgaNavGraph.kt` (21 Routen), `app/src/main/AndroidManifest.xml` |
| Build | `app/build.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/proguard-rules.pro` |
| CI | `.github/workflows/android-ci.yml` |
| Baseline-Profil | `app/src/main/baseline-prof.txt` (Regeln für den App-Code, seit A7); das verwaiste Modul `benchmark/` ist mit A7 entfallen |

## Ist-Analyse

- **Widget:** `TodayRecipeWidget` zeigt das für heute geplante Rezept auf dem Startbildschirm, ein
  Tipp öffnet das Rezept (ohne Rezept den Wochenplan). `ShoppingListWidget` zeigt die offenen
  Artikel der aktiven Liste nach Gang (dieselbe Quelle wie die Uhr), Antippen hakt ab, „+“ und
  Mikrofon öffnen die Schnelleingabe. Beide lesen über Hilt (`WidgetEntryPoint`) und werden vom
  `WidgetUpdater` bei jeder Änderung und kurz nach Mitternacht neu gezeichnet (A8, seit
  2026-12-10).
- **Wear OS:** Eigenes `:wear`-Modul mit Data-Layer-Bridge zur Handy-App (Paketname identisch mit
  `:app`, gemeinsamer Vertrag in `:wear-protocol`). Die Uhr zeigt die zuletzt am Handy geöffnete
  Liste mit aufklappbaren Gängen in Markt-Reihenfolge, Abhaken, „Erledigte löschen", „Alle
  auf/zu", Lünetten-Scrollen und Ongoing Activity; Aktionen werden offline als DataItems
  gepuffert und vom Handy per LWW übernommen (A5, **noch nicht auf echter Hardware geprüft**).
  Der frühere Stand aus A3 hat nie funktioniert, siehe Bug „Uhr bekommt nie Daten" unten.
- **Share-Target:** Geteilter Text mit einer Adresse irgendwo darin (auch mitten in einer
  Chat-Nachricht) öffnet den Rezept-Import; Text ohne Adresse öffnet in der Einkaufsliste eine
  Vorschau der erkannten Artikel mit Häkchen und Zielliste (A10, seit 2026-12-09). Teilen,
  App-Kürzel und Widgets laufen über einen gemeinsamen Startweg (`LaunchRequest`), der auch bei
  schon offener App greift.
- **App-Kürzel:** Langer Druck aufs App-Symbol zeigt „Eintippen“, „Sprechen“ (nur mit
  Spracherkennung auf dem Gerät) und „Wochenplan“; dynamisch bei jedem Start veröffentlicht
  (`AppShortcuts.kt`, A9 seit 2026-12-09).
- **Navigation:** Single-Activity mit 21 Routen; Bottom-Nav zeigt drei Tabs (Einkaufsliste,
  Rezepte, Wochenplan) — Bons, Statistik, Märkte und Einstellungen werden über andere Wege
  erreicht.
- **Build:** R8 (Vollmodus) mit Resource Shrinking und ausgebauten Proguard-Regeln im
  Release-Build („schneller Build“), `versionCode` aus dem Git-Commit-Count, fester
  Debug-Keystore für gleichbleibende APK-Signatur. Seit A7 (2026-12-10) trägt der Release-Build
  denselben Paketnamen wie der Debug-Build (`com.helga.android.debug`, Handy und Uhr) und
  ersetzt ihn beim Drüberinstallieren; das Handy-Release enthält nur ARM-Bibliotheken, ein
  Baseline-Profil (`baseline-prof.txt`) kompiliert den App-Code beim Installieren vor. Die
  Einstellungen zeigen unten Version und Build-Art.
- **Diagnose im Debug-Build:** StrictMode und LeakCanary.
- **CI:** Lint, Unit-Tests und APK-Bau pro Push; Debug- und Release-APKs von Handy und Uhr werden
  als Artefakte hochgeladen (`app-debug-apk`, `wear-debug-apk`, `app-release-apk`,
  `wear-release-apk`). Der Server-Job prüft Syntax und Importe und lässt `pytest` laufen.
- **Datenschutz:** Die Room-Datenbank ist vom Android-Auto-Backup ausgenommen.
- **App-Symbol:** Adaptives Symbol aus drei Vektoren — grüner Verlauf (`#43A047` → `#1B5E20`),
  weißer Kochtopf mit orangem Streifen und Dampf, dazu eine einfarbige Ebene für Themen-Symbole
  ab Android 13; `roundIcon` gesetzt; Handy und Uhr identisch (A6).

## Bekannte Lücken

### Funktion & UX
- Vier von elf Bereichen liegen nicht im Bottom-Nav. Ob die Einstiegspunkte auffindbar sind,
  klärt Frage 2.
- **Bestätigt im Interview:** Bons, Statistik und Märkte sind zu langsam/versteckt erreichbar.
  Für Bons und Statistik existieren bereits Lösungen (neuer Bons-Tab, siehe
  [bons-kosten](../bons-kosten/plan.md) A3 und [statistik](../statistik/plan.md) A2). Märkte
  ist noch nicht adressiert: `HelgaNavGraph.kt:210` — `onStoresClick` kommt ausschließlich aus
  `SettingsScreen`, also Einkaufsliste/Rezepte/Wochenplan → Einstellungen → Märkte, zwei Hops
  tief. Aufgabe ergänzt in [maerkte](../maerkte/plan.md) A4.
- **Wear OS ist kein eigenständiges Wear-App-Modul.** `MainActivity.kt` unterscheidet zur
  Laufzeit per `isRunningOnWearOs()` (`packageManager.hasSystemFeature(FEATURE_WATCH)`) und
  zeigt dieselbe APK entweder als Handy-Nav-Graph oder als `ShoppingListWearScreen`. Ohne
  separates `:wear`-Gradle-Modul installiert sich die App nicht automatisch auf eine gepaarte
  Uhr — der Nutzer muss manuell sideloaden. Aus dem Einkaufslisten-Interview (Frage 7): genau
  das war der Grund, warum der Wear-Screen nie genutzt wurde. Ausbau der Abhak-Funktion selbst
  steht in [einkaufsliste/plan.md](../einkaufsliste/plan.md) A7, die Modul-Umstellung hier in A3.

### Bugs

**`POST_NOTIFICATIONS` fehlt — alle Benachrichtigungen sind auf modernen Geräten wirkungslos.**
`app/src/main/AndroidManifest.xml:5-8` deklariert nur `INTERNET`, `ACCESS_NETWORK_STATE`,
`WAKE_LOCK` und `CAMERA`. Die Berechtigung fehlt vollständig, und es gibt nirgends eine
Laufzeitabfrage dafür — der einzige Permission-Launcher im Projekt betrifft die Kamera
(`ReceiptScanScreen.kt:112`). Bei `targetSdk = 35` verwirft Android 13+ (API 33+) damit jede
`nm.notify()`-Zustellung still.

Betroffen sind die beiden bereits fertig gebauten Erinnerungen in
`app/src/main/kotlin/com/helga/android/data/sync/NotificationScheduler.kt` (`NOTIFY_ID_SHOPPING`,
`NOTIFY_ID_COOK`) samt ihren Schaltern in den Einstellungen — sie sehen aus wie funktionierende
Features, tun aber nichts. Gefunden im Rezepte-Interview, weil derselbe Mangel den dort
gewünschten Timer mit Benachrichtigung blockiert ([rezepte](../rezepte/plan.md) A8).

Die übrige Infrastruktur ist brauchbar: Kanal `helga_reminders`, `ensureChannel()` und
`notify()` lassen sich wiederverwenden; ein Timer braucht allerdings `IMPORTANCE_HIGH` statt des
aktuellen `IMPORTANCE_DEFAULT`.

**Rotationsbug in `HelgaNavGraph.kt` — behoben.** Ein unconditional feuernder
`LaunchedEffect(Unit)` navigierte bei jeder Activity-Neuerstellung (Bildschirmdrehung, da
`MainActivity` kein `android:configChanges` deklariert) zurück zu `ROUTE_SHOPPING`, unabhängig
vom aktuellen Screen. Fix in [einkaufsliste/plan.md](../einkaufsliste/plan.md) A4, Commit
`f223441`. Gerätetest steht noch aus.

**Uhr bekommt nie Daten — Wear-Feature funktionsunfähig (gefunden 2026-12-05, behoben in A5).**
`wear/build.gradle.kts` setzt `applicationId = "com.helga.android.wear"`, `:app` hat
`com.helga.android` (jeweils + `.debug`). Der Wear Data Layer verbindet laut Android-Doku nur Apps
mit **gleichem Paketnamen und gleicher Signatur** — die Uhr zeigt also dauerhaft „Warte auf
Handy…". Weitere Lücken: Die CI baut/lädt die Uhr-APK nicht hoch (Nutzer installiert per
CI-Artefakt); wear-compose 1.2.0 ohne Rotary-Code → Lünette scrollt nicht; Abhaken per
`MessageClient`-„Toggle" geht ohne Verbindung verloren und ist nicht idempotent; Gänge stehen
alphabetisch statt in Markt-Reihenfolge; nach Rückkehr in die App kein Neuladen; nach Uhr-Haken
kein `triggerOneShot()`. Neuaufbau in A5.

### Befunde 2026-12-09 (Vorschläge 15 und 9: schneller Build, schnell erfassen)

Beim Lesen des Codes für die Ideenliste gefunden; Basis Commit `80e48aa`.

**Installiert ist der langsame Build.** Die CI baut nur `assembleDebug`; der Debug-Build ist
`debuggable`, ohne R8 und ohne vorkompilierten App-Code — Compose läuft darin spürbar langsamer
als im Release-Build. Probe-Build am 2026-12-09: beide Module bauen als Release.

| APK | Debug | Release | Release nur ARM |
|-----|-------|---------|-----------------|
| Handy | 87,5 MB | 65,7 MB | ≈ 31,4 MB (nur arm64: ≈ 21,9 MB) |
| Uhr | 9,4 MB | 1,5 MB | – |

Von den 65,7 MB sind 34,3 MB Bibliotheken für x86/x86_64 (ML-Kit-Texterkennung und
Barcode-Scanner), die kein Handy braucht. Der Release-Build hätte heute den Paketnamen
`com.helga.android` — er würde sich **neben** die installierte App `com.helga.android.debug`
legen statt sie zu ersetzen (Frage 19).

**Kein Baseline-Profil für den App-Code.** `benchmark/` steht nicht in `settings.gradle.kts`
und zielt zudem auf `com.helga.android`. Die Release-APK enthält nur die Profile der Bibliotheken
(`assets/dexopt/baseline.prof`, 7,5 KB).

**R8-Vollmodus und Widget-Aktionen.** `gradle.properties` schaltet `android.enableR8.fullMode`
ein. Glance bringt `-keep public class * extends …ActionCallback` mit — im Vollmodus hält das den
leeren Konstruktor nicht mehr fest, den Glance per Reflexion aufruft. Eine Widget-Aktion
(Antippen = abhaken, A8) kann im Release-Build sonst abstürzen. → Keep-Regel mit Konstruktor
steht seit A8 in `app/proguard-rules.pro`.

**Heute-Widget:**
- `TodayRecipeWidget.kt:38` öffnet bei jeder Aktualisierung eine neue Room-Instanz
  (`AppDatabase.build`), schließt sie nie und umgeht die Hilt-Instanz.
- Nichts stößt eine Aktualisierung an (kein `updateAll` im Code). Nach dem Planen zeigt das Widget
  bis zu einer Stunde lang das alte Rezept (`updatePeriodMillis`).
- Texte stehen fest im Kotlin-Code („Kein Rezept geplant“).
- Ein Tipp öffnet die App auf der Startseite statt beim Rezept.
- → Alle vier Punkte behoben mit A8 (2026-12-10).

**Teilen und Startweg.** `MainActivity.resolveSharedUrl` akzeptiert nur Text, der mit `http`
beginnt — „Schau mal: https://…“ aus WhatsApp wird ignoriert, eine geteilte Einkaufsliste als
Text ebenfalls. Der Startweg wird nur in `onCreate` gelesen; ein Widget-Tipp bei schon offener
App (`FLAG_ACTIVITY_SINGLE_TOP` → `onNewIntent`) käme nie an.

**Verdacht — Weiterleitung nach der Einrichtung.** `HelgaNavGraph.kt:100` prüft in
`LaunchedEffect(Unit)` die Route aus der **ersten** Komposition. Die ist noch `null`, weil `NavHost`
im `Scaffold` erst beim Messen entsteht — die Weiterleitung von der Einrichtungsseite griffe dann
nie. Folge wäre: Nach einem Kaltstart (App weggewischt, Handy neu gestartet, Update) bleibt die App
auf der leeren Einrichtungsseite, und ein geteilter Rezept-Link kommt nie im Import an. Nicht auf
dem Gerät geprüft; A10 stellt die Weiterleitung ohnehin auf `LaunchedEffect(currentRoute)` um.

### Code-Qualität
- `items()` ohne `key`: `ShoppingListWearScreen.kt:69` (behoben in A1; Datei existiert seit A3 nicht mehr).
- `contentDescription = null` an 82 Stellen im Projekt. Ein Teil davon ist bei rein dekorativen
  Icons korrekt; jeder Fall an einem Bedienelement ist ein Verstoß gegen
  [ux-accessibility](../../guidelines/ux-accessibility.md). Die Trennung ist Handarbeit und
  gehört als eigene Durchsicht geplant, nicht in einen Sammel-Fix.

### Tests
Keine Instrumentierungstests — ein `androidTest`-Quellverzeichnis existiert nicht. Damit ist keine
Navigation, kein Screen und keine Nutzerinteraktion automatisiert abgedeckt. Die CI baut zwar,
prüft aber nichts, was ein Nutzer sieht.

### Sync
Nicht zutreffend.

## Fragen

1. **Nutzt du Widget und Wear-Screen tatsächlich?**
   Antwort Widget: Kaum/nie. Antwort Wear: Nie genutzt — weiß nicht mal, wie das Sideloading
   funktioniert. Bestätigt: Die Sideload-Hürde aus der Ist-Analyse ist real und hat die Nutzung
   auf null gedrückt, nicht nur reduziert.
2. **Findest du Bons, Statistik und Märkte schnell genug?**
   Antwort: Schon zu langsam/versteckt. Siehe Root Cause oben — für Bons/Statistik schon gelöst,
   für Märkte neu ergänzt.
3. **Wie installierst du neue Versionen?**
   Antwort: APK aus der CI (GitHub Actions Artefakt).
4. **UI-Tests für die drei Kernabläufe die Mühe wert?**
   Antwort: Manuelles Prüfen reicht.
5. **Release-Signing statt Debug-Keystore?**
   Antwort: Debug-Keystore bleibt — passt zum Installationsweg per CI-Artefakt.
6. **Fehlt eine erwartete Plattform-Anbindung?**
   Antwort: Nein, nichts vermisst.

### Interview Wear-Einkaufsliste (2026-12-05)

Nutzerziel: Beim Einkaufen auch offline die Einkaufsliste auf der Galaxy Watch 4 sehen, jeden Gang
aufklappen, Produkte abhaken (durchstreichen), über Buttons ganz oben alle durchgestrichenen
löschen sowie alle Gänge auf-/zuklappen, mit der Lünette scrollen.

7. **Was heißt „offline" konkret?**
   Antwort: Robust — die Uhr speichert die Liste selbst und puffert Abhaken/Löschen, bis das Handy
   wieder verbunden ist.
8. **Wie kommt die Uhr-App auf die Uhr?**
   Antwort: Anleitung für beide Wege — PC mit adb und Installer-App direkt vom Handy. Die CI soll
   die Uhr-APK zusätzlich bereitstellen.
9. **Welche Liste zeigt die Uhr?**
   Antwort: Die zuletzt am Handy geöffnete Liste.
10. **Gang-Reihenfolge?**
    Antwort: Wie am Handy (Reihenfolge des aktiven Markts).
11. **Start-Zustand und fertige Gänge?**
    Antwort: Alle zugeklappt; ein komplett abgehakter Gang klappt automatisch zu (Vibration,
    „Erledigt").
12. **Wo stehen abgehakte Produkte?**
    Antwort: Bleiben an ihrer Stelle, nur durchgestrichen.
13. **Schutz beim Löschen?**
    Antwort: Bestätigungsdialog; Button ausgegraut, wenn nichts abgehakt ist.
14. **Soll sich das Handy die zuletzt geöffnete Liste auch merken?**
    Antwort: Ja — Handy und Uhr zeigen immer dieselbe Liste, auch nach Neustart.
15. **Extras?**
    Antwort: Ongoing Activity („Einkauf läuft", Rückkehr per Tipp am Zifferblatt, endet wenn nichts
    mehr offen ist), Vibration beim Abhaken, Menge + Einheit anzeigen.
16. **Auf-/Zuklapp-Zustand merken?**
    Antwort: Ja, pro Liste über App-Neustarts.
17. **Weitere Uhr-Funktionen (Kachel, Hinzufügen per Sprache)?**
    Antwort: Nein — erst die Liste.

### Frage App-Symbol (2026-12-06)

Teil des Wunsches „ein hübsches und zur App passendes App-Symbol einbauen" (gleiche Runde wie
das [Sterne-Interview](../rezepte/plan.md), Fragen 9–13). Vier eigene Entwürfe — Kochtopf mit
Dampf, Schüssel mit Kräuterzweig, neu gezeichnete Kochmütze, „H" aus Gabel und Löffel — als
Bildübersicht in drei Launcher-Formen, einfarbig und auf dem Startbildschirm gezeigt.

18. **Welches App-Symbol bekommt Helga?**
    Antwort: **A · Kochtopf mit Dampf** — weißer Topf mit orangem Streifen (`#FF8F00`) und drei
    Dampffäden auf grünem Verlauf (`#43A047` → `#1B5E20`). Die Uhren-App bekommt dasselbe
    Symbol.

### Fragen „Schneller Build und schnell erfassen“ (2026-12-09)

Anlass: Der Nutzer hat aus der Ideenliste die Vorschläge 15 (Release-Build statt Debug-Build) und
9 (Schnell erfassen: Widget, App-Kürzel, Teilen, Mikrofon) gewählt — zusammen mit den
Sync-Vorschlägen 16–18 ([sync](../sync/plan.md), Fragen 8–9). Befunde siehe „Befunde
2026-12-09“ oben.

19. **Wie soll der Umstieg vom heutigen Debug-Build laufen?** (Favoriten, persönliche Notizen und
    alle Einstellungen liegen nur auf dem Gerät.)
    Antwort: **Drüberinstallieren** — der schnelle Build behält den Paketnamen
    `com.helga.android.debug` und wird einfach über die alte App installiert; alles bleibt
    erhalten, die Uhr genauso. Zurück zum Debug-Build geht jederzeit ohne Datenverlust.
20. **Wie sollen geteilte Texte (z. B. „Milch, 2 Zwiebeln und Butter“ aus WhatsApp) und
    Spracheingaben in der Einkaufsliste landen?**
    Antwort: **Teilen mit Vorschau, Sprache direkt** — geteilte Texte zeigen erst die erkannten
    Artikel mit Häkchen, Füllwörter wählt man ab; Gesprochenes landet sofort in der Liste, mit
    „Rückgängig“.

**Ohne Rückfrage entschieden** (Begründungen in den Entscheidungen vom 2026-12-09):
- Release nur mit ARM-Bibliotheken (arm64-v8a + armeabi-v7a), Debug behält alle.
- Baseline-Profil als Regeldatei für den App-Code statt Benchmark-Modul; `benchmark/` entfällt.
- CI baut Debug **und** Release; Debug bleibt der Rückweg.
- Einkaufslisten-Widget zeigt dieselbe Liste wie die Uhr (zuletzt am Handy geöffnet, Gänge in
  Markt-Reihenfolge), nur offene Artikel; Antippen hakt ab; „+“ und Mikrofon öffnen die App.
- App-Kürzel: „Artikel eintippen“, „Artikel sprechen“, „Wochenplan“ — dynamisch angelegt.
- Eine Adresse irgendwo im geteilten Text startet den Rezept-Import, sonst Artikel-Vorschau.
- Spracheingabe über den Sprach-Dialog des Systems; ohne Spracherkennung kein Mikrofon-Knopf.

## Ziele

- Bons, Statistik und Märkte aus der Hauptnavigation heraus erreichbar machen — für Bons und
  Statistik bereits als Aufgabe in den jeweiligen Bereichen verankert, für Märkte hier neu
  ergänzt.
- Wear-Modul-Umstellung (A3) regulär einplanen: Die Uhr wird aktuell nicht genutzt, **weil**
  die Sideload-Hürde besteht — der Nutzer erwartet vom Umbau genau die Nutzung, die heute
  fehlt (Einkaufsliste auf der Uhr abhaken). Ursache und Wirkung nicht verwechseln.
- ~~Kein Ausbau bei UI-Tests, Release-Signing oder zusätzlichen Plattform-Anbindungen — kein
  Bedarf geäußert, aktueller Installationsweg (CI-APK) bleibt bestehen.~~ **Revidiert am
  2026-12-09:** UI-Tests und eigener Release-Schlüssel bleiben außen vor, der Installationsweg
  (CI-APK, Debug-Keystore) auch. Neu gewünscht:
  - Installiert wird der schnelle Release-Build — über die bestehende App, ohne Datenverlust.
  - Artikel landen in Sekunden auf der Liste: Widget, App-Kürzel, Teilen aus anderen Apps,
    Mikrofon.
  - Das Heute-Widget zeigt immer das aktuell geplante Rezept.

## Backlog

Aufwand: S (< 1 h) · M (halber Tag) · L (mehrere Tage)

- [x] **A1** — `key`-Parameter in `ShoppingListWearScreen.kt` ergänzen · S · Impact mittel —
      **umgesetzt:** `key = { it.id }`
- [x] **A2** — Durchsicht aller 82 `contentDescription = null`: dekorativ belassen, Bedienelemente
      beschriften · M · Impact **niedrig** (2026-08-30 herabgestuft: Guideline-getrieben, kein
      Screenreader-Bedarf in dieser App) — **umgesetzt:** alle 82 Fundstellen in 18 Dateien
      einzeln geprüft. 27 waren echte, unbeschriftete Bedienelemente (IconButton ohne
      begleitenden Text) — beschriftet: Zurück-Buttons (`action_back`, neu wiederverwendet für
      `StatsScreen`/`AiGenerateScreen`/`AiRemixScreen`), Overflow-Menüs (`action_more`, neu),
      Suche-leeren (`action_clear_search`, neu, in `RecipeListScreen` und
      `WeekplanRecipePickerScreen`), Portionen +/− (`servings_decrease`/`servings_increase`,
      neu, an drei Stellen: `RecipeCookScreen`, `RecipeDetailScreen`,
      `WeekplanScreen`/`ShoppingListPickerDialog`), diverse Löschen-Buttons (bestehendes
      `recipe_delete` wiederverwendet: Einkaufsliste/Schnellbutton in `SettingsScreen`,
      Fest-Artikel in `ShoppingListScreen`, Gang in `StoreListScreen`), sowie je Bildschirm
      spezifische Buttons (Tag/Zutat/Schritt hinzufügen/entfernen in `RecipeFormScreen`,
      Extra hinzufügen/entfernen in `WeekplanScreen`, Fest-Artikel/Schnell-Hinzufügen in
      `ShoppingListScreen`, aktiven Markt setzen/Gang hinzufügen in `StoreListScreen`,
      Schnellbutton bearbeiten in `SettingsScreen`). Die übrigen 55 blieben `null` — durchweg
      redundant mit sichtbarem Text direkt am selben Element (Chips/DropdownMenuItems mit
      `label`/`text`, Buttons mit Icon+Text, Bilder/Fallback-Icons neben Namens-Text, rein
      visuelle Sternebewertungen, Zwischenablage-Swipe-Hintergrund) oder redundant mit einem
      Textfeld-Label/Placeholder (Such-/URL-Icons). Keine einzige echte Regression gefunden — die
      Guideline-Vermutung "still overengineered accessibility debt" bestätigte sich nicht, es
      waren tatsächlich fehlende Labels an konkreten Bedienelementen.
- [x] **A3** — Eigenständiges `:wear`-Gradle-Modul statt Laufzeit-Unterscheidung in
      `MainActivity.kt`, damit die Watch-App automatisch mit der Handy-App auf die gepaarte Uhr
      installiert wird · L · Impact **hoch** — Voraussetzung für
      [einkaufsliste/plan.md](../einkaufsliste/plan.md) A7. Der Nutzer erwartet künftig
      genau diesen Ablauf (Liste auf der Uhr beim Einkaufen abhaken); die Sideload-Hürde ist
      der einzige Grund für die aktuelle Nichtnutzung — **umgesetzt (2026-09-01), mit einer
      wichtigen Einschränkung gegenüber der ursprünglichen Formulierung:** Rückfrage per
      `AskUserQuestion` ergab die Entscheidung „Wearable Data Layer (Bluetooth-Bridge)" statt
      direktem Server-Sync der Uhr — die Uhr hat keine eigene Room-DB/Server-Anbindung, sondern
      spiegelt die aktive Einkaufsliste per `DataClient`/`MessageClient` vom Handy. Neues
      eigenständiges `:wear`-Modul (`settings.gradle.kts`, `wear/build.gradle.kts`) mit eigenem
      Manifest (`standalone=false`, `android.hardware.type.watch`), eigener minimaler
      `WearApp`/`MainActivity`/`WearShoppingScreen` (kein Hilt/Room, nur
      `WearShoppingRepository` als Data-Layer-Wrapper). App-Seite: `WearSyncPublisher`
      (`data/wear/`, gestartet wie `NetworkObserver`/`ForegroundSyncObserver` aus
      `HelgaApp.onCreate()`) pusht die aktive Liste (`preferences.defaultShoppingListId` +
      `shoppingDao.observeItemsByList()`, dasselbe Kriterium wie
      `ShoppingListViewModel.activeListId`) als `PutDataMapRequest` unter `/shopping_list`;
      `WearMessageListenerService` (`WearableListenerService`, im Manifest per Intent-Filter auf
      `/toggle_item` registriert, läuft auch wenn die App nicht offen ist) nimmt Abhak-Nachrichten
      von der Uhr entgegen und ruft `ShoppingRepository.toggleChecked()`. Alte
      Laufzeit-Unterscheidung entfernt: `MainActivity.isRunningOnWearOs()` und die alte
      `ui/shopping/ShoppingListWearScreen.kt` (nach `wear/.../WearShoppingScreen.kt` portiert,
      dort ohne Hilt-ViewModel/Room-Zugriff, sondern auf `WearShoppingRepository.state`
      umgestellt) — `androidx.wear.compose.*` wanderte komplett ins neue Modul.
      **Einschränkung:** Der ursprüngliche Wunsch „automatisch auf die gepaarte Uhr installiert"
      ist mit reinen Gradle-Mitteln nicht mehr erreichbar — `wearApp(project(":wear"))` (die
      klassische Wear-1.x/2.x-Bündelung) ist in AGP 8.7 als deprecated markiert (Entfernung in
      AGP 9.0 angekündigt) und bettet die Wear-APK bei einem realen Build nachweislich nicht mehr
      in die Handy-APK ein (verifiziert: kein `wearable_app.apk`-Ressourceneintrag im gebauten
      APK) — deshalb wieder entfernt. Automatisches Mitinstallieren funktioniert nur noch über
      eine gemeinsame Play-Store-Veröffentlichung beider APKs unter einem Eintrag (Play Console),
      was außerhalb dieser Session liegt (kein Play-Console-Zugriff, keine Wear-Hardware zum
      Testen). Die Sideload-Hürde bleibt also bestehen, ist aber kleiner geworden: statt der
      kompletten Handy-App muss nur noch die kleine, eigenständige `:wear`-APK auf die Uhr
      (`adb install` über die Android-Studio-Gerätekopplung o. ä.). Datenaustausch selbst
      (Data-Layer-Bridge) ist unabhängig vom Installationsweg funktionsfähig, sobald beide Apps
      installiert und die Geräte gekoppelt sind. `./gradlew :app:assembleDebug :wear:assembleDebug`
      erfolgreich, keine Laufzeit-Verifikation möglich (keine Wear-Hardware/-Emulator in dieser
      Umgebung)
- [x] **A4** — `POST_NOTIFICATIONS` im Manifest deklarieren und zur Laufzeit anfragen (Muster:
      Kamera-Abfrage in `ReceiptScanScreen.kt:112`). Ohne das sind die bestehenden Einkaufstag-
      und Koch-Erinnerungen auf Android 13+ wirkungslos · S · **Impact hoch** — Voraussetzung
      für [rezepte](../rezepte/plan.md) A8 (Timer mit Benachrichtigung) — **umgesetzt:**
      Manifest-Eintrag, `NotificationScheduler.notify()` prüft die Berechtigung vor jedem Aufruf
      (still übersprungen statt Crash/Fehlversand), `SettingsScreen` fragt die Berechtigung an,
      sobald einer der beiden Erinnerungs-Schalter aktiviert wird

- [x] **A5** — Wear-Einkaufsliste neu aufbauen: Paketname der Uhr = Handy (Data-Layer-
      Voraussetzung), gemeinsames Modul `:wear-protocol`, Snapshot in Markt-Reihenfolge,
      offline gepufferte Aktionen per DataItem mit Quittung (Löschung), LWW beim Übernehmen,
      aufklappbare Gänge mit Auto-Zuklappen, Durchstreichen, „Erledigte löschen" mit Dialog,
      „Alle auf/zu", Lünette (wear-compose 1.4.1), Ongoing Activity, zuletzt geöffnete Liste auf
      Handy und Uhr, CI-Artefakt `wear-debug-apk`, Installationsanleitung · L · **Impact hoch** —
      **Umsetzungsplan für ein kleineres Modell:** [A5-wear-einkaufsliste.md](A5-wear-einkaufsliste.md)
      (Code im Probe-Build am 2026-12-05 kompiliert und getestet: 8 + 13 + 7 neue Tests grün,
      beide APKs mit `com.helga.android.debug` und identischer Signatur) —
      **umgesetzt (2026-12-05)** nach dem Plan, Task 1–14 ohne Abweichung. Verifiziert:
      `:wear-protocol` 8, `:app` 128 (davon 13 neu), `:wear` 7 Unit-Tests grün; `lintDebug` für
      `:app` und `:wear` ohne Fehler; `:wear:assembleRelease` baut; `app-debug.apk` und
      `wear-debug.apk` haben Paketname `com.helga.android.debug` und identisches
      Signaturzertifikat. **Abnahmetest auf der Galaxy Watch 4 steht aus** (Checkliste am Ende
      von [A5-wear-einkaufsliste.md](A5-wear-einkaufsliste.md)) — hier gab es weder Uhr noch
      Emulator, Data-Layer-Austausch, Lünette und Ongoing Activity sind daher nur kompiliert,
      nicht gelaufen.

- [x] **A6** — App-Symbol „Kochtopf mit Dampf" (Frage 18) für Handy und Uhr: neuer
      Hintergrund-Vektor mit Verlauf, neuer Vordergrund-Vektor innerhalb der 66-dp-Schutzzone,
      neue einfarbige Ebene (`<monochrome>`) für Themen-Symbole ab Android 13; `ic_launcher.xml`
      und `ic_launcher_round.xml` in `app/` und `wear/` · S · Impact mittel
      **umgesetzt (2026-12-07):** die Vektoren stammen aus dem gewählten Entwurf A (Vordergrund auf
      88 % verkleinert, damit Griffe und Dampf in der Schutzzone liegen); beide Module bauen,
      `lintDebug` meldet weder `MonochromeLauncherIcon` noch `UnusedResources` für das Symbol.
      **Gerätetest steht aus** (Plan A11, Task 5, Step 6): Aussehen im Launcher, Themen-Symbol
      ab Android 13, Symbol auf der Uhr.

Umsetzungsplan (gemeinsam mit rezepte A11/A12 und wochenplan A20):
[../rezepte/A11-sterne-symbol-tageskarten.md](../rezepte/A11-sterne-symbol-tageskarten.md).

_Widget-Nutzung beim ersten Interview bewusst nicht als Aufgabe aufgenommen — bestätigt kaum
genutzt, aber kein Änderungswunsch geäußert. Seit 2026-12-09 gewünscht (Vorschlag 9), siehe A8._

**Neu am 2026-12-09** (Vorschläge 15 und 9, Fragen 19–20). Umsetzungsplan gemeinsam mit
[sync](../sync/plan.md) A5–A9 und [einkaufsliste](../einkaufsliste/plan.md) A8:
[A7-schneller-build-schlanker-sync-schnell-erfassen.md](A7-schneller-build-schlanker-sync-schnell-erfassen.md).

- [x] **A7** — Schneller Build (Release) für Handy und Uhr (Frage 19): Paketname bleibt
      `com.helga.android.debug`, R8 und Ressourcen-Shrinking wie vorhanden, Baseline-Profil-Regeln
      für den App-Code, nur ARM-Bibliotheken, Keep-Regel mit Konstruktor für Glance-Aktionen,
      Version und Build-Art in den Einstellungen, CI baut und lädt zusätzlich `app-release-apk`
      und `wear-release-apk` hoch (Debug bleibt), `benchmark/` entfernen, Installationsanleitung um
      Umstieg und Rückweg ergänzen · M · Impact hoch — **umgesetzt (2026-12-10):** `release` in
      `app/` und `wear/` mit `applicationIdSuffix = ".debug"`, Handy nur `arm64-v8a` und
      `armeabi-v7a`, `app/src/main/baseline-prof.txt`, Versionszeile unten in den Einstellungen,
      CI baut und lädt Release zusätzlich hoch, Server-Job mit `pytest`, `benchmark/` samt
      Katalog-Einträgen entfernt, Anleitung Abschnitt 7 und Testliste 6.10. Geprüft am gebauten
      Stand: Paketname `com.helga.android.debug` bei Handy und Uhr, alle drei APKs mit derselben
      Signatur (`4edf2cd1…e220`), Handy-Release 29,9 MiB (≈ 31 MB) statt 83,6 MiB, Uhr 1,4 MiB,
      Startprofil 18 188 Zeilen (`baseline.prof` 8 495 Bytes), R8 behält den Konstruktor von
      `CheckItemAction`. Abweichung: Gradle-Heap 2 → 4 GB, weil R8 im Vollmodus zusammen mit
      lintVital im 2-GB-Daemon in einen `OutOfMemoryError` lief. Auf dem Gerät noch nicht geprüft.
- [x] **A8** — Widget „Einkaufsliste“ und Heute-Widget reparieren: neues Widget mit der aktiven
      Liste (dieselbe Quelle wie die Uhr), offene Artikel nach Gang, Antippen hakt ab, „+“ öffnet
      die Schnelleingabe, Mikrofon die Spracheingabe, Kopfzeile die Liste. Beide Widgets lesen
      über Hilt statt eine zweite Datenbank zu öffnen, aktualisieren sich sofort bei Änderungen,
      Texte kommen aus `strings.xml`, ein Tipp aufs Heute-Widget öffnet das Rezept · M · Impact hoch —
      **umgesetzt (2026-12-10):** `ActiveListSnapshotSource` (aus `WearSyncPublisher` gelöst, Uhr
      und Widget teilen sie), `WidgetEntryPoint`, `ShoppingListWidget` mit `CheckItemAction`
      (`ShoppingRepository.setChecked`, danach Sync), `WidgetUpdater` (Liste entprellt 500 ms,
      Heute-Widget über `dayTicks` und `WeekplanDao.observeTodayRecipe`, das gelöschte Rezepte
      überspringt), Keep-Regel für Widget-Aktionen. Abweichungen: Beide Widgets sammeln ihre Daten
      zusätzlich live in der Komposition, weil Glance bei laufender Sitzung (mind. 45 s)
      `provideGlance` nicht erneut ausführt — sonst bliebe ein zweiter Haken stehen; das
      Heute-Widget vergleicht Datum und Rezept, damit der Wochentag auch bei gleichem Rezept
      wechselt. Tests: `DayTicksTest`, `ShoppingRepositoryQuickCaptureTest` (+3). Auf dem Gerät
      noch nicht geprüft.
- [x] **A9** — App-Kürzel beim langen Drücken aufs App-Symbol: „Artikel eintippen“, „Artikel
      sprechen“, „Wochenplan“ · S · Impact mittel — **umgesetzt (2026-12-09):** `AppShortcuts.kt`
      veröffentlicht die Kürzel in `MainActivity.onCreate` über `ShortcutManagerCompat`
      (Symbole `ic_shortcut_add`/`_mic`/`_weekplan`); „Sprechen“ nur mit Spracherkennung auf dem
      Gerät. „Eintippen“ setzt den Fokus ins Eingabefeld, sobald die aktive Liste geladen ist,
      und öffnet die Tastatur. Auf dem Gerät noch nicht geprüft.
- [x] **A10** — Text teilen → Artikel (Frage 20): geteilter Text ohne Adresse öffnet eine Vorschau
      der erkannten Artikel mit Häkchen und Zielliste, „Hinzufügen“ legt die gewählten an; eine
      Adresse irgendwo im Text startet wie bisher den Rezept-Import. Gemeinsamer Startweg für
      Teilen, Kürzel und Widget, der auch bei schon offener App greift und sich bei einer Drehung
      oder beim Öffnen aus „Zuletzt verwendet“ nicht wiederholt; die Weiterleitung nach der
      Einrichtung prüft bei jedem Routenwechsel neu (Verdacht siehe Befunde) · M · Impact hoch —
      **umgesetzt (2026-12-09):** `LaunchRequest.kt` (`launchRequestOf`, `firstUrl`,
      `launchIntent`), `MainActivity` mit `onNewIntent`, `HelgaNavGraph` mit
      `LaunchedEffect(currentRoute)` für die Weiterleitung und einem zweiten Effekt für den
      Start-Wunsch; die Import-Route trägt die Adresse jetzt als Argument (`?url=`). Vorschau:
      `ShareDraft.kt`, `ShareItemsSheet.kt`, Entwurf im `SavedStateHandle` des ViewModels,
      Rückmeldung „n Artikel hinzugefügt“ als Hinweisleiste. Abweichung: Geleert werden die
      Entwurfs-Schlüssel mit `null` statt `remove()`, weil `remove()` die Sammler von
      `getStateFlow` nicht benachrichtigt (Lifecycle 2.8.7). Tests: `LaunchRequestTest` (8),
      `ShareDraftTest` (3). Auf dem Gerät noch nicht geprüft.

## Entscheidungen

| Datum | Entscheidung | Begründung |
|-------|--------------|------------|
| 2026-08-30 | ~~A3 (:wear-Modul) mit gesenkter Priorität~~ **revidiert am selben Tag:** A3 wird regulär eingeplant, Impact hoch | Nachfrage ergab: Die Nichtnutzung ist Folge der Sideload-Hürde, nicht mangelnden Interesses — der Nutzer erwartet vom Umbau aktive Nutzung |
| 2026-08-30 | A2 (contentDescription) von Impact hoch auf niedrig | Kommt aus der Guideline, nicht aus dem Bedarf: private App ohne Screenreader-Nutzung |
| 2026-08-30 | Märkte-Erreichbarkeit wird in maerkte/plan.md als A4 ergänzt | Zwei Hops tief (Settings → Stores), im Interview als "zu versteckt" bestätigt |
| 2026-08-30 | Debug-Keystore bleibt, keine UI-Tests, keine weiteren Plattform-Anbindungen | Passt zum aktuellen CI-APK-Installationsweg, kein Bedarf geäußert |
| 2026-12-05 | A3 war funktionsunfähig (Paketname Uhr ≠ Handy) → Neuaufbau als A5 | Data Layer verlangt gleichen Paketnamen + gleiche Signatur; Uhr-APK bekommt `applicationId = "com.helga.android"`, `namespace` bleibt `com.helga.android.wear` |
| 2026-12-05 | Uhr-Aktionen als DataItems statt Messages | DataItems werden offline gepuffert und nachgeliefert; Löschen durch das Handy dient als Quittung. Explizite Zielzustände („abgehakt = true") statt Toggle → idempotent |
| 2026-12-05 | Data Layer ist der lokale Speicher der Uhr, keine eigene DB | Snapshot und offene Aktionen liegen als DataItems lokal auf der Uhr und überleben Neustarts — erfüllt „Uhr speichert + puffert" ohne zweite Datenhaltung |
| 2026-12-05 | Uhr-Aktionen übernehmen `updatedAt = Zeitpunkt auf der Uhr` statt `now()` | Bewusste Ausnahme von sync-patterns: hält gepufferte Aktionen richtig geordnet (LWW). Server zieht per Commit-Sequenz, ein älterer Zeitstempel geht beim Sync nicht verloren |
| 2026-12-05 | Gemeinsames Modul `:wear-protocol` | Pfade und JSON-Format nur an einer Stelle — vorher doppelt gepflegt und ohne Tests |
| 2026-12-05 | wear-compose 1.2.0 → 1.4.1 (nicht 1.7) | 1.4 bringt Lünetten-Scrollen in `ScalingLazyColumn` mit und passt zum vorhandenen Compose-BOM (1.7.x); 1.5+ würde ein BOM-Upgrade für die ganze App erzwingen |
| 2026-12-05 | Weiterhin Sideload statt Play Store | Passt zum CI-Artefakt-Installationsweg; CI liefert ab A5 beide APKs, Anleitung in `doku/wear-installation.md` |
| 2026-12-06 | App-Symbol „Kochtopf mit Dampf" mit einfarbiger Ebene, Handy und Uhr gleich; nur Vektoren, keine PNG-Mipmaps | Frage 18; `minSdk 26` in beiden Modulen — adaptive Symbole gibt es ab API 26, PNG-Fallbacks würden nie benutzt |
| 2026-12-09 | Release-Build behält den Paketnamen `com.helga.android.debug` (Handy und Uhr) | Frage 19: Drüberinstallieren ohne Datenverlust — Favoriten, Notizen und Einstellungen liegen nur auf dem Gerät. Gleicher Name und gleiche Signatur halten die Uhr-Verbindung; Rückweg zum Debug-Build jederzeit |
| 2026-12-09 | Release-APK nur mit ARM-Bibliotheken (arm64-v8a + armeabi-v7a), Debug mit allen | 65,7 → ≈ 31 MB; kein Handy braucht x86. Nur arm64 (≈ 22 MB) würde ältere 32-Bit-Handys ausschließen; der Debug-Build bleibt emulatortauglich |
| 2026-12-09 | Baseline-Profil als Regeldatei `app/src/main/baseline-prof.txt`, `benchmark/` wird entfernt | Das Modul war nie eingebunden; ein Profil-Generator braucht Emulator oder Gerät, die CI hat keins. Regeln mit Platzhaltern kompilieren den App-Code beim Installieren vor |
| 2026-12-09 | CI baut und lädt Debug **und** Release hoch | Fehlt im Release-Build durch R8 etwas, ist die Debug-APK desselben Stands der sofortige Rückweg |
| 2026-12-09 | Ziel „Kein Ausbau bei Release-Signing und Plattform-Anbindungen“ teilweise aufgehoben | Nutzerwunsch (Vorschläge 15 und 9). Der Debug-Keystore bleibt, ebenso der Installationsweg |
| 2026-12-09 | Geteilter Text → Vorschau mit Häkchen; Gesprochenes → direkt mit „Rückgängig“ | Frage 20. Chat-Texte enthalten Füllwörter, Gesprochenes ist kurz und gezielt |
| 2026-12-09 | App-Kürzel dynamisch (`ShortcutManagerCompat`) statt `shortcuts.xml` | Statische Kürzel brauchen den Paketnamen fest im XML; dynamische zielen direkt auf `MainActivity` |
| 2026-12-09 | Spracheingabe über den Sprach-Dialog des Systems (`RecognizerIntent`) | Keine Mikrofon-Berechtigung nötig, nutzt die Offline-Sprachpakete des Geräts; ohne Spracherkennung erscheint kein Knopf |
| 2026-12-09 | Glance-Aktionen bekommen eine eigene Keep-Regel mit `<init>()` | R8-Vollmodus hält bei Glances eigener Regel den leeren Konstruktor nicht fest |
