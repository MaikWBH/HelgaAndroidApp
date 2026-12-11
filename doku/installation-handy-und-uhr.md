# Helga installieren und testen — Handy + Galaxy Watch

Diese Anleitung bringt den Stand **6691bae** (Debug-Build, Version 0.1.0, versionCode 239) auf
dein Handy **und** auf die Galaxy Watch und führt dich danach durch die Testliste.

Enthalten sind: Sterne-Bewertung, neues App-Symbol (Kochtopf mit Dampf, Handy + Uhr), keine
„Heute kochen"-Karte mehr im Rezepte-Reiter, auf-/zuklappbare Tage im Wochenplan, dazu der
Wochenplan-Stand davor (nur eigene Tage, „Tag hinzufügen"/„Tag abhängen", „In nächste Woche
verschieben").

> **Neu ab dem Stand mit „Schnell erfassen“ (plattform A7):** Es gibt einen **schnellen Build**
> (Release) für Handy und Uhr, der sich einfach über die installierte App legt — siehe
> [Abschnitt 7](#7-schneller-build-release--umstieg-und-rückweg). Dazu kommen Widget
> „Einkaufsliste“, App-Kürzel, Spracheingabe, Teilen von Text und ein schlankerer Sync; die
> Punkte zum Abhaken stehen in [6.10](#610-schneller-build-sync-und-schnell-erfassen-a7).

---

## 0. Das hast du bekommen

| Datei | Wohin | Größe |
|-------|-------|-------|
| `helga-a11-debug.apk` | **nur aufs Handy** | 87,5 MB |
| `helga-a11-wear-debug.apk` | **nur auf die Uhr** | 9,4 MB |

Prüfsummen (SHA-256, falls du nach dem Download prüfen willst):

```
helga-a11-debug.apk        48bcf7bd059568de143bf27c52e1b45353c4c0f3be4399d64eb56ce4baae95ba
helga-a11-wear-debug.apk   7d95bb2573a6a18cd45dc764fbaf98d578399320295fd8d59a9b519c33dea286
```

Beide stammen aus **demselben Build**, haben denselben Paketnamen (`com.helga.android.debug`),
dieselbe Version und dieselbe Signatur. Genau das braucht die Verbindung zwischen Handy und Uhr.

> ⚠️ **Die wichtigste Regel:** Weil beide Pakete gleich heißen, ersetzt die eine App die andere,
> wenn sie auf dem falschen Gerät landet.
> **Niemals** `helga-a11-wear-debug.apk` aufs Handy und **niemals** `helga-a11-debug.apk` auf die
> Uhr installieren. Die Dateinamen enthalten deshalb „wear" bzw. nicht.

---

## 1. Vorbereitung

1. **Handy und Uhr** sind gekoppelt (Galaxy-Wearable-App) und beide im **selben WLAN**.
2. **Server:** Dieser Stand ändert auch den Server (Favoriten und Notizen wandern mit, Sync per
   GZip). Aktualisiert wird er über das Homelab-Repo: Tag setzen und pushen
   (`git tag vX.Y.Z && git push --tags`), im Homelab-Repo `scripts/app.sh bump helga vX.Y.Z` und
   auf dem Server `scripts/deploy.sh` (`make -C server deploy` zeigt diese Schritte nur an).
   Danach prüfen: `make -C server status`.
   Reihenfolge **bei diesem Update: erst alle Handys, dann die Uhr, zuletzt der Server** — warum,
   steht in Abschnitt 7. Sonst gilt: erst Server, dann Handy, dann Uhr.
3. **Sync-Stand sichern:** Öffne die Handy-App und tippe in *Einstellungen → Synchronisation*
   auf **Jetzt synchronisieren**. So sind alle lokalen Änderungen auf dem Server, falls bei der
   Installation etwas schiefgeht.
4. Die beiden APK-Dateien müssen dort liegen, wo du sie installierst:
   - fürs Handy: auf dem Handy (Download-Ordner),
   - für die Uhr: je nach Weg (3a / 3b unten) auf dem PC **oder** auf dem Handy.

---

## 2. Handy-App installieren (immer zuerst)

1. `helga-a11-debug.apk` auf das Handy laden (Download aus dem Chat) und in der Dateien-App
   antippen.
2. Erscheint „Aus Sicherheitsgründen darf …", tippe auf **Einstellungen** und erlaube der Dateien-
   App bzw. dem Browser **Installation unbekannter Apps**. Zurück, APK erneut antippen.
3. **Installieren** (bzw. **Aktualisieren**). Die App wird über die bestehende gelegt,
   **alle Daten bleiben erhalten** (gleicher Paketname, gleiche Signatur).
4. Wenn Android „App nicht installiert" / einen Signaturkonflikt meldet: Handy-App
   deinstallieren und neu installieren. Das gelingt nur ohne Datenverlust, wenn du in Schritt 1.3
   synchronisiert hattest — danach in der App die Server-URL neu eintragen und synchronisieren.
5. **Helga** öffnen. Prüfe sofort: Das neue Symbol (Topf mit Dampf auf Grün) liegt in der
   App-Übersicht. Die Daten (Rezepte, Wochenplan, Einkaufsliste) sind da.

---

## 3. Uhr vorbereiten: ADB einschalten

Die Uhr hat keinen Play Store für diese App, sie wird per **ADB über WLAN** installiert.

1. Auf der Uhr: *Einstellungen → Info zur Uhr → Software-Informationen* → ca. **5–7×** auf
   **Softwareversion** tippen, bis „Entwicklermodus aktiviert" erscheint.
2. *Einstellungen → Entwickleroptionen* → **ADB-Debugging** einschalten (Rückfrage bestätigen).
3. *Entwickleroptionen → Debugging über WLAN* einschalten. Die Uhr zeigt jetzt die
   **IP-Adresse und den Port zur Verbindung** (z. B. `192.168.1.57:37555`).
4. Auf derselben Seite **Neues Gerät koppeln** antippen. Die Uhr zeigt einen
   **Kopplungscode** (6 Ziffern) und **IP:Port zum Koppeln** — das ist ein **anderer Port** als
   in Schritt 3! Die Seite offen lassen, sie schließt sich nach kurzer Zeit.

Menünamen können je nach One-UI-Watch-Version leicht abweichen.

Jetzt gibt es zwei Wege. Nimm den, der für dich bequemer ist.

---

## 4a. Weg A — Installation vom PC (adb)

Voraussetzung: Android **Platform-Tools** auf dem PC (enthält `adb`), PC im selben WLAN.
Download: <https://developer.android.com/tools/releases/platform-tools>, ZIP entpacken, im Ordner
ein Terminal öffnen. (Alle Befehle auch mit `./adb` bzw. `adb.exe`.)

```bash
# 1) Koppeln — Kopplungs-IP:Port und Code von der Uhr (Schritt 3.4)
adb pair 192.168.1.57:41234
#   -> fragt nach dem Kopplungscode, 6 Ziffern eintippen
#   -> "Successfully paired …"

# 2) Verbinden — IP:Port aus Schritt 3.3 (anderer Port!)
adb connect 192.168.1.57:37555
#   -> "connected to 192.168.1.57:37555"

# 3) Prüfen: genau ein Gerät, Status "device" (ggf. auf der Uhr „Immer zulassen" tippen)
adb devices

# 4) Installieren
adb -s 192.168.1.57:37555 install -r helga-a11-wear-debug.apk
#   -> "Success"
```

Wenn mehrere Geräte aufgeführt werden: **immer** `-s <IP:Port>` angeben, damit es sicher die
Uhr trifft und nicht ein angeschlossenes Handy.

---

## 4b. Weg B — Installation direkt vom Handy

Ohne PC. Du brauchst eine ADB-Installer-App aus dem Play Store, z. B. **Bugjaeger Mobile ADB**
oder **Wear Installer 2**.

1. `helga-a11-wear-debug.apk` auf das **Handy** laden (aber **nicht antippen/installieren**!).
2. ADB-Installer-App öffnen. Zum Koppeln IP, Port und Kopplungscode aus Schritt 3.4 eintragen,
   danach mit dem Verbindungs-Port aus Schritt 3.3 verbinden.
3. In der App die Datei `helga-a11-wear-debug.apk` auswählen und auf die **Uhr** installieren.
4. Erfolgsmeldung abwarten.

Die genaue Bedienung unterscheidet sich je nach App, der Ablauf ist aber immer gleich:
koppeln → verbinden → APK wählen → installieren.

---

## 5. Abschließen

1. Auf der Uhr **Debugging über WLAN** und **ADB-Debugging** wieder ausschalten (spart Akku).
2. Auf der Uhr **Helga** öffnen und Benachrichtigungen **erlauben** (für „Einkauf läuft").
3. Nach wenigen Sekunden erscheint die Einkaufsliste. Steht dort **„Warte auf Handy…"**, die
   Handy-App einmal öffnen (und kurz die Einkaufsliste anzeigen).
4. Das neue Symbol (Topf mit Dampf) prüfen: in der App-Liste der Uhr.

### Alte Uhr-App entfernen (nur einmalig, falls vorhanden)

Gab es früher schon eine Helga-Uhr-App mit Paketname `com.helga.android.wear.debug`, funktioniert
sie nicht mehr. Entfernen, damit nicht zweimal „Helga" auf der Uhr liegt:

```bash
adb -s 192.168.1.57:37555 uninstall com.helga.android.wear.debug
```

Oder auf der Uhr: App-Symbol lange drücken → Deinstallieren.

### Lünette

- **Galaxy Watch 4 Classic:** Die drehbare Lünette scrollt direkt.
- **Galaxy Watch 4:** Touch-Lünette (am Rand im Kreis wischen). Einschalten unter
  *Einstellungen → Erweiterte Funktionen → Touch-Lünette* (Pfad je nach Version leicht anders).

---

## 6. Testliste — auf Handy und Uhr

Hake ab, was passt. Gefundene Fehler am besten kurz notieren (Bildschirm, was du getan hast,
was passierte) und mir schicken.

### 6.1 App-Symbol
- [ ] Handy: Das neue Symbol „Topf mit Dampf" auf grünem Grund liegt in der App-Übersicht.
- [ ] Android 13+: In den Handy-Einstellungen (*Hintergrund & Stil* bzw. *Themen*, je nach
      Hersteller) **Themen-Symbole** einschalten — Helga zeigt eine einfarbige Variante
      (Dampf-Streifen als Lücke).
- [ ] Uhr: dasselbe Symbol in der App-Liste.

### 6.2 Sterne-Bewertung (Rezeptdetail)
- [ ] Rezept öffnen, das früher **4 Sterne** hatte: 4 Sterne sind gefüllt (alte Bewertung bleibt).
- [ ] Anderen Stern antippen, z. B. **2** → 2 Sterne gefüllt.
- [ ] **Denselben** Stern nochmal antippen → „Noch nicht bewertet" (zurückgesetzt).
- [ ] **5** antippen → 5 Sterne.
- [ ] Zurück in der Rezeptliste: die kleinen Sterne am Rezept stimmen.
- [ ] Sortierung nach **Bewertung** sortiert entsprechend.

### 6.3 Bewerten nach dem Kochen
- [ ] Rezept in der **Kochansicht** bis „Fertig" durchgehen → Dialog **„Wie war's?"** zeigt die
      aktuellen Sterne.
- [ ] **3** antippen → Dialog schließt, Rezept hat jetzt 3 Sterne.
- [ ] Nochmal kochen, wieder 3 antippen → bleibt bei 3 (kein Zurücksetzen).
- [ ] Nochmal kochen, **Überspringen** → Bewertung bleibt unverändert.

### 6.4 „Heute kochen" entfernt
- [ ] Rezepte-Reiter: oben über der Liste steht **keine** „Heute kochen"-Karte mehr — auch wenn
      für heute ein Rezept geplant ist.
- [ ] Die tägliche Push-Erinnerung kommt weiterhin, falls sie in den Einstellungen eingeschaltet
      ist (die Benachrichtigung selbst wurde nicht entfernt).

### 6.5 Wochenplan: Tage auf-/zuklappen
- [ ] Beim Öffnen sind **alle Tage zu** und zeigen Kopfzeile + Rezeptnamen. Ein leerer Tag zeigt
      „Noch nichts geplant".
- [ ] **Zwei** Tage aufklappen → beide bleiben offen (Mehrfach-Öffnen). Offene Tage zeigen
      Schloss, Tauschen, Verschieben usw. (**ohne** 👍/👎 — die gibt es nicht mehr).
- [ ] Kopfzeile erneut antippen → Tag klappt zu.
- [ ] Tipp ins **Notizfeld** klappt den Tag **nicht** zu. Notiz eintippen, dann zuklappen und
      wieder öffnen → Notiz ist noch da.
- [ ] In die **nächste Woche** blättern und zurück → wieder **alles zu**.
- [ ] Schmales Display (360 dp): Die Kopfzeile eines **offenen** Tages ist nicht abgeschnitten.

### 6.6 Wochenplan: Stand davor (A17–A19)
- [ ] Die Woche zeigt nur **eigene** Tage (keine fremden aus anderen Wochen).
- [ ] **Tag hinzufügen** → neuer Tag erscheint, **Tag abhängen** entfernt ihn wieder.
- [ ] Offener Tag → **In nächste Woche verschieben**: Rezept landet am **gleichen Wochentag der
      Folgewoche**, Meldung „Auf … verschoben".
- [ ] **Rezept festsetzen** (Schloss) schützt vor Neuplanung; **Festsetzen aufheben** löst es.

### 6.7 Planer bevorzugt Sterne
- [ ] Mehrere Rezepte mit 5 Sternen und ein paar mit 1 Stern vorhalten, Woche neu planen
      lassen → Rezepte mit mehr Sternen kommen merklich häufiger vor.

### 6.8 Synchronisation (Handy ↔ Server)
- [ ] *Einstellungen → Synchronisation → Jetzt synchronisieren* läuft ohne Fehler durch.
- [ ] Sterne einer Bewertung am Handy ändern, synchronisieren, auf einem zweiten Gerät
      (oder nach App-Neustart) → Stand stimmt.
- [ ] Flugmodus an, Stern ändern, Flugmodus aus → nach Sync steht die Änderung auf dem Server.

### 6.9 Uhr (Einkaufsliste)
- [ ] Die Uhr zeigt die zuletzt am Handy geöffnete Einkaufsliste (nicht „Warte auf Handy…").
- [ ] **Gang antippen** → auf-/zuklappen. **Pfeil oben** → alle auf bzw. alle zu.
- [ ] **Produkt antippen** → durchgestrichen, nochmal → wieder offen. Am Handy erscheint die
      Änderung ebenfalls (und umgekehrt).
- [ ] Ist ein Gang komplett erledigt, klappt er zu und zeigt „Erledigt".
- [ ] **Papierkorb** oben → löscht erledigte Produkte nach Rückfrage — auf Uhr, Handy und Server.
- [ ] Bluetooth am Handy aus → die Uhr zeigt weiter die Liste, Änderungen werden nachgereicht,
      sobald die Verbindung wieder steht.
- [ ] „Einkauf läuft"-Benachrichtigung auf der Uhr wird angezeigt (falls erlaubt).

### 6.10 Schneller Build, Sync und Schnell erfassen (A7)
Diese Punkte sind bisher nur gebaut und per Unit-Test geprüft — auf einem Gerät liefen sie noch
nicht.
- [ ] Release-APK über die Debug-App installieren (Abschnitt 7): Rezepte, Listen, Einstellungen
      und die Uhr-Verbindung sind noch da; in den Einstellungen steht unten „schneller Build“.
- [ ] Erster Sync nach dem Update (Reihenfolge aus Abschnitt 7) auf **beiden** Handys: Die
      Favoriten und Notizen beider Handys sind danach auf beiden; ein neuer Stern auf Handy A
      erscheint nach dem Sync auf Handy B, eine Notiz von B auf A.
- [ ] Zehn Artikel schnell hintereinander abhaken: Auf dem anderen Handy kommen alle an.
- [ ] Flugmodus: Rezeptbilder bleiben sichtbar.
- [ ] Aus WhatsApp „Milch, 2 Zwiebeln und Butter“ teilen → Vorschau mit drei Haken. Einen
      Chefkoch-Link mit Begleittext teilen → Rezept-Import. Danach drehen: keine zweite Vorschau.
- [ ] Mikrofon in der Schnelleingabe: „Milch und zwei Liter Wasser und Brot“ → drei Artikel;
      „Rückgängig“ entfernt alle drei.
- [ ] App-Symbol lange drücken: drei Kürzel („Eintippen“, „Sprechen“, „Wochenplan“), jedes
      funktioniert — auch bei schon offener App.
- [ ] Widget „Einkaufsliste“ auf den Startbildschirm legen, dort abhaken → App und Uhr zeigen den
      Haken. Mehrere Artikel schnell nacheinander abhaken → alle verschwinden aus dem Widget.
- [ ] Heute-Widget: Rezept im Wochenplan tauschen → Widget sofort aktuell; ein Tipp öffnet das
      Rezept (ohne Rezept den Wochenplan).
- [ ] Rückweg testen: Debug-APK desselben Stands drüberinstallieren → alles noch da.
- [ ] Helga in „Zuletzt verwendet“ wegwischen (oder das Handy neu starten) und öffnen → direkt die
      Einkaufsliste, nicht die Einrichtungsseite.

---

### 6.11 Zuletzt gekocht, Rezept abfotografieren, Rückgängig
Bisher nur gebaut und per Unit-Test geprüft — auf einem Gerät liefen diese Punkte noch nicht.
**Fürs Abfotografieren zuerst den Server aktualisieren** (Version taggen und im Homelab
ausrollen, siehe `server/CLAUDE.md` → „Deployment“). Die Reihenfolge ist egal: Mit altem Server
läuft die App weiter und zeigt beim Abfotografieren den Hinweis „bitte den Helga-Server aktualisieren“.
- [ ] Ein Rezept, das letzte Woche im Wochenplan stand: Das Detail zeigt „Zuletzt gekocht vor … ·
      insgesamt …×“; ein nie geplantes Rezept „Noch nie gekocht“.
- [ ] Rezeptauswahl im Wochenplan: Bei schon gekochten Rezepten steht „Zuletzt vor …“, bei den
      anderen nichts. Ein Rezept, das nur heute im Plan steht, zählt erst ab morgen.
- [ ] Kochansicht → „Fertig“ bei einem nie geplanten Rezept → Detail „Zuletzt gekocht heute · insgesamt 1×“.
- [ ] Server aktualisiert: „+“ → „Rezept abfotografieren“ → ein Foto mit der Kamera, eines aus der
      Galerie → „Rezept erkennen“ → Vorschau → „Speichern“ → das neue Rezept öffnet sich und hat
      kurz darauf eine Kategorie.
- [ ] In den Entwickleroptionen „Aktivitäten nicht speichern“ einschalten, dann ein Foto aufnehmen:
      Nach der Rückkehr sind alle Fotos noch da. Danach die Option wieder ausschalten.
- [ ] Server noch alt: Beim Erkennen erscheint „bitte den Helga-Server aktualisieren“.
- [ ] Import per Adresse: Nach dem Speichern geht es sofort zurück — das Rezept bekommt trotzdem
      eine Kategorie (vorher meist nicht).
- [ ] Einkaufsliste: Artikel wegwischen → „„Milch“ gelöscht · Rückgängig“ → Artikel ist wieder da,
      auch auf der Uhr. Drei Artikel abhaken → „Erledigte löschen“ → „3 Artikel gelöscht ·
      Rückgängig“ → alle drei sind zurück, mit Haken.

### 6.12 Rezepte einfacher finden
Bisher nur gebaut und per Unit-Test geprüft — auf einem Gerät liefen diese Punkte noch nicht.
- [ ] Rezeptliste: Oben stehen nur die Suche, Fleisch · Fisch · Vegetarisch · Vegan und der Filter-Knopf — keine Tags.
- [ ] „Vegetarisch“ antippen: Auch vegane Rezepte erscheinen. Dazu „Fisch“: beide Gruppen.
- [ ] Unter der gefilterten Liste: „… Rezepte ohne Kategorie – einordnen“ → Dialog → nach dem Einordnen erscheinen sie im passenden Filter.
- [ ] Filter-Knopf: Favoriten, Sortierung und höchstens 15 Tags. „Alle Tags (n)“ → „pas“ suchen → „Pasta“ anheften → im Filter-Blatt steht „Pasta“ jetzt vorne.
- [ ] Einen Tag und Favoriten wählen: Unter den Kategorien steht eine Zeile mit ✕; der Knopf zeigt „2“. ✕ entfernt den Filter.
- [ ] Eine Auswahl ohne Treffer: „Keine Rezepte für diese Auswahl“ → „Filter zurücksetzen“ → alle Rezepte, Sortierung unverändert.
- [ ] Ein Rezept mit vielen Tags (z. B. per Adresse importiert): höchstens 5 Tags, „+n“ klappt den Rest auf.
- [ ] Rezept bearbeiten: „Kategorie“ mit vier Chips; ein zweiter Tipp auf den gewählten hebt die Wahl auf.
- [ ] Wochenplan → „+“ an einem Tag: dieselbe Filterzeile; die Suche „Linsen“ findet auch Rezepte mit Linsen als Zutat.

## 7. Schneller Build (Release) — Umstieg und Rückweg

Neben dem Debug-Build baut GitHub Actions jetzt auch einen **schnellen Build**: dieselbe App mit
denselben Daten, aber verkleinert (R8), ohne Debug-Bremse und mit vorkompiliertem App-Code. Die
Handy-APK ist rund 31 MB statt 87,5 MB groß, weil sie nur noch die Bibliotheken für
Handy-Prozessoren (ARM) enthält; die Uhr-APK rund 1,5 MB.

**Woher:** GitHub Actions → `android-ci.yml` → letzter grüner Lauf → *Artifacts*:

| Artefakt | enthält | Wohin |
|----------|---------|-------|
| `app-release-apk` | `app-release.apk` | **nur aufs Handy** |
| `wear-release-apk` | `wear-release.apk` | **nur auf die Uhr** |

Die Debug-Artefakte (`app-debug-apk`, `wear-debug-apk`) gibt es weiterhin.

**Umstieg:** Einfach über die installierte App installieren — wie ein Update (Handy wie in
Schritt 2, Uhr wie in Schritt 3 und 4a/4b mit `install -r`). Paketname
(`com.helga.android.debug`) und Signatur sind dieselben wie beim Debug-Build, deshalb bleiben
Rezepte, Listen, Einstellungen und die Verbindung zur Uhr erhalten. Die Regel von oben gilt auch
hier: `wear-release.apk` **niemals** aufs Handy, `app-release.apk` **niemals** auf die Uhr.

**Kontrolle:** *Einstellungen* → ganz unten steht „Version 0.1.0 (Build …) · schneller Build“.
Beim Debug-Build steht dort „Debug-Build“.

**Rückweg:** Die Debug-APK **desselben oder eines neueren** Stands drüberinstallieren — auch dabei
bleiben alle Daten. Eine ältere APK lehnt Android ab (`INSTALL_FAILED_VERSION_DOWNGRADE`, siehe
Abschnitt 9).

**Server:** Für den neuen Sync (Favoriten und Notizen wandern mit, Sync per GZip) den Server
aktualisieren — über das Homelab-Repo wie in Abschnitt 1 (`make -C server deploy` zeigt die
Schritte an, rollt aber nichts aus).

**Reihenfolge, wenn mehr als ein Handy Helga nutzt:** erst auf **allen** Handys die neue App
installieren, dann den Server aktualisieren. Danach auf jedem Handy einmal *Einstellungen →
Synchronisation → Jetzt synchronisieren*: Das erste Handy lädt seine Favoriten und Notizen hoch,
das zweite vereint sie mit seinen eigenen, beim nächsten Abgleich hat das erste auch die des
zweiten. Solange der Server die Neuerung noch nicht kennt, verhält sich die neue App wie bisher.
Umgekehrt — erst der Server, und ein Handy hat noch die alte App — verliert dieses Handy beim
Abgleich seine Sterne und Notizen an den Rezepten, die ein schon aktualisiertes Handy hochgeladen
hat. Mit nur einem Handy ist die Reihenfolge egal.

**Startprofil:** Der schnelle Build ist sofort schneller. Sein Startprofil wirkt voll, sobald
Android die App im Leerlauf optimiert hat (meist über Nacht am Ladegerät). Mit PC geht es sofort:

```bash
adb shell cmd package compile -m speed-profile -f com.helga.android.debug
```

---

## 8. Updates in Zukunft

Immer **beide** APKs aus demselben Build installieren, immer in dieser Reihenfolge:

1. Server aktualisieren, falls sich `server/` geändert hat (Homelab-Weg aus Abschnitt 1) —
   beim Update auf diesen Stand ausnahmsweise erst nach den Handys (Abschnitt 7).
2. **Handy**-APK (Schritt 2).
3. **Uhr**-APK (Schritte 3, 4a oder 4b; `install -r` behält die Daten).

Aus dem Repository kommen die Dateien auch jederzeit frisch aus GitHub Actions
(`android-ci.yml`, letzter grüner Lauf → *Artifacts*): schneller Build `app-release-apk`
(enthält `app-release.apk`) und `wear-release-apk` (enthält `wear-release.apk`), Debug-Build
`app-debug-apk` und `wear-debug-apk`. ZIPs entpacken. Handy und Uhr am besten mit derselben
Build-Art und demselben Stand betreiben.

---

## 9. Wenn etwas nicht klappt

| Problem | Lösung |
|---------|--------|
| `adb pair` schlägt fehl | Kopplungscode ist abgelaufen — auf der Uhr **Neues Gerät koppeln** erneut öffnen, neuen Code und neuen Port nehmen. PC und Uhr im selben WLAN? |
| `adb connect` meldet „refused" / „failed" | Den **Verbindungs-Port** (Schritt 3.3) nehmen, nicht den Kopplungs-Port. Der Port ändert sich nach jedem Aus-/Einschalten von „Debugging über WLAN". |
| `adb devices` zeigt „unauthorized" | Auf der Uhr die Rückfrage **Immer zulassen** bestätigen. |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | Auf der Uhr ist eine neuere Version. Entweder die neuere APK nehmen oder vorher `adb -s <IP:Port> uninstall com.helga.android.debug` (nur auf der Uhr!) und neu installieren. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (Signatur) | Auf der Uhr ist eine anders signierte Helga. Erst deinstallieren (`adb -s <IP:Port> uninstall com.helga.android.debug`), dann installieren. |
| Uhr zeigt „Warte auf Handy…" | Handy-App öffnen, Einkaufsliste anzeigen; Bluetooth/WLAN prüfen; Uhr und Handy müssen gekoppelt sein. Hilft das nicht, **beide** Apps einmal schließen und neu öffnen. |
| Auf dem Handy ist plötzlich die Uhr-App | Das Wear-APK wurde aufs Handy installiert. Handy-APK (`helga-a11-debug.apk`) einfach erneut drüberinstallieren. |
| Auf der Uhr ist plötzlich die Handy-App | Das App-APK wurde auf die Uhr installiert. Wear-APK erneut installieren (Schritt 4a/4b). |
| Alte Daten fehlen nach Neuinstallation | Server-URL in den Einstellungen eintragen und **Jetzt synchronisieren** — die Daten kommen vom Server zurück. |
