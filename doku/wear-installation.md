# Helga auf der Galaxy Watch 4 installieren

Die Uhr-App zeigt die Einkaufsliste vom Handy (per Bluetooth, kein Internet nötig). Ohne Play
Store kommt sie einmalig per **ADB** auf die Uhr. Updates gehen genauso.

## Was du brauchst

- Handy und Uhr sind gekoppelt (Galaxy-Wearable-App) und im **selben WLAN**.
- Aus GitHub Actions (letzter grüner Lauf → *Artifacts*): `app-debug-apk` und `wear-debug-apk`.
  Beide ZIPs entpacken → `app-debug.apk` und `wear-debug.apk`.
- Oder den **schnellen Build** (Release): `app-release-apk` und `wear-release-apk` →
  `app-release.apk` und `wear-release.apk`. Gleicher Paketname und gleiche Signatur wie der
  Debug-Build, er legt sich also einfach darüber (Daten und Kopplung bleiben). Für die Uhr gilt
  dann überall unten `wear-release.apk` statt `wear-debug.apk`. Details:
  [installation-handy-und-uhr.md, Abschnitt 7](installation-handy-und-uhr.md#7-schneller-build-release--umstieg-und-rückweg).

> ⚠️ Beide APKs haben denselben Paketnamen (`com.helga.android.debug`). Das ist Absicht, sonst
> können Handy und Uhr nicht miteinander reden. Deshalb **niemals** `wear-debug.apk` aufs Handy
> oder `app-debug.apk` auf die Uhr installieren — die jeweils andere App würde ersetzt.

## 1. Handy-App aktualisieren

`app-debug.apk` wie gewohnt auf dem Handy installieren — immer **zuerst**, und Handy- und
Uhr-APK immer aus **demselben** CI-Lauf.

## 2. ADB auf der Uhr einschalten

1. Uhr: *Einstellungen → Info zur Uhr → Software-Informationen* → mehrmals (ca. 5–7×) auf
   **Softwareversion** tippen, bis „Entwicklermodus aktiviert" erscheint.
2. *Einstellungen → Entwickleroptionen* → **ADB-Debugging** einschalten.
3. *Entwickleroptionen → Debugging über WLAN* einschalten → **Neues Gerät koppeln**. Die Uhr
   zeigt einen **Kopplungscode** und **IP:Port zum Koppeln**. Auf der Seite davor steht
   **IP:Port für die Verbindung** (anderer Port!).

Menünamen können je nach One-UI-Watch-Version leicht abweichen.

## 3a. Installieren vom PC (adb)

Android Platform-Tools installieren (enthält `adb`), dann:

```bash
adb pair <IP>:<Kopplungs-Port>      # danach den Kopplungscode von der Uhr eingeben
adb connect <IP>:<Verbindungs-Port>
adb -s <IP>:<Verbindungs-Port> install -r wear-debug.apk
```

## 3b. Installieren direkt vom Handy

Eine ADB-Installer-App aus dem Play Store nutzen, z. B. **Bugjaeger Mobile ADB** oder
**Wear Installer 2**. Der Ablauf ist bei allen gleich: in der App mit IP, Port und Kopplungscode
der Uhr koppeln (Schritt 2.3), verbinden, dann `wear-debug.apk` auswählen und installieren. Die
genaue Bedienung steht in der jeweiligen App.

## 4. Abschließen

- **Debugging über WLAN** und **ADB-Debugging** auf der Uhr wieder ausschalten (spart Akku).
- Auf der Uhr die App **Helga** öffnen und Benachrichtigungen **erlauben** (für „Einkauf läuft").
- Die Liste erscheint nach wenigen Sekunden. Steht dort „Warte auf Handy…", die Handy-App einmal
  öffnen.

## Lünette

- **Galaxy Watch 4 Classic:** Die drehbare Lünette scrollt direkt.
- **Galaxy Watch 4:** Hat eine Touch-Lünette (am Rand im Kreis wischen). Einschalten unter
  *Einstellungen → Erweiterte Funktionen → Touch-Lünette* (Menüpfad kann je nach Version
  abweichen).

## Alte Uhr-App entfernen (einmalig)

Wurde früher schon eine Helga-Uhr-App installiert, hieß sie `com.helga.android.wear.debug` und
funktioniert nicht. Entfernen, damit nicht zweimal „Helga" auf der Uhr liegt:

```bash
adb -s <IP>:<Verbindungs-Port> uninstall com.helga.android.wear.debug
```

Oder auf der Uhr: App-Symbol lange drücken → Deinstallieren.

## Updates

Bei jeder neuen Version **beide** APKs aus demselben CI-Lauf installieren: erst Handy, dann Uhr
(Schritt 2 und 3a/3b; `install -r` behält die Daten).

## Bedienung auf der Uhr

- Gang antippen → auf-/zuklappen. Pfeil oben → alle auf bzw. alle zu.
- Produkt antippen → abhaken (durchgestrichen), nochmal antippen → wieder offen.
- Ist ein Gang komplett erledigt, klappt er zu und zeigt „Erledigt".
- Papierkorb oben → erledigte Produkte löschen (mit Rückfrage) — auf Uhr, Handy und Server.
- Ohne Verbindung zum Handy funktioniert alles weiter; Änderungen werden nachgereicht.
- Angezeigt wird die zuletzt am Handy geöffnete Liste.
