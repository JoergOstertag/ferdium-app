# Ferdium Android (inoffiziell)

Android-Begleit-App zu [Ferdium](https://ferdium.org): alle Web-Messenger und
-Dienste (WhatsApp Web, Telegram, Slack, Discord, Teams, Gmail, …) als Tabs in
einer App, mit Ungelesen-Zählern und Benachrichtigungen.

Ferdium selbst ist eine Electron-Desktop-App und läuft nicht auf Android. Diese
App baut deshalb das Ferdium-Prinzip nativ in Kotlin nach und **verwendet die
Ferdium-Bausteine wieder**:

| Ferdium-Baustein | Nutzung in der Android-App |
|---|---|
| **Rezepte** (`ferdium-recipes`) | gleiche `package.json` + `webview.js`, ausgeführt über eine nachgebaute Rezept-API (`ferdium-shim.js`) |
| **Ferdium-Konto / -Server** | Login wie am Desktop (`/v1/auth/login`), Dienstliste über `/v1/me/services`, Rezepte über `/v1/recipes` |
| **Badges** (`Ferdium.setBadge`) | Zähler in den Tabs und in der Hintergrund-Benachrichtigung |
| **Benachrichtigungen** | `new Notification()` und Service-Worker-Meldungen der Webseite → Android-Benachrichtigung |
| **Partitionen je Dienst** | eigenes WebView-Profil je Dienst (getrennte Cookies, mehrere Konten desselben Dienstes) |

## Betriebsarten („Beides“)

- **Lokal:** Dienste direkt in der App anlegen – kein Konto nötig. Rezepte kommen
  dann direkt aus dem GitHub-Repo `ferdium/ferdium-recipes`.
- **Mit Ferdium-Konto:** Menü → *Ferdium-Konto & Sync*. Server-Adresse (Standard
  `https://api.ferdium.org`, oder dein selbst gehosteter `ferdium-server`),
  E-Mail und Passwort. Die Dienste deiner Desktop-App erscheinen automatisch.
- **Beides gleichzeitig:** Server-Dienste stehen vorn, lokale dahinter. Bei
  jedem Sync werden nur die Server-Dienste ersetzt; Geräte-Einstellungen
  (Desktop-Ansicht, ausgeblendet, Benachrichtigungen aus) bleiben erhalten.

Läuft die Anmeldung ab (Server antwortet 401), verwirft die App das Token
und meldet das einmal. Die Server-Dienste bleiben bis zur neuen Anmeldung
stehen; wer sich nicht neu anmelden will, entfernt sie im Dialog
*Ferdium-Konto & Sync* mit „Abmelden“.

Server-Dienste werden am Desktop verwaltet. Auf dem Handy kann man sie
ausblenden und Benachrichtigungen abschalten, aber nicht löschen.

## Lage im Repository

Die App liegt im Unterverzeichnis `android/` des ferdium-app-Forks und ist ein
eigenständiges Gradle-Projekt; alle Befehle unten laufen in `android/`. Die
Desktop-App (Electron) bleibt davon unberührt. Außerhalb von `android/` gehören
zur Android-App nur:

- `.github/workflows/android.yml` – der Build-Workflow (GitHub führt Workflows
  nur aus `.github/workflows/` der Repo-Wurzel aus); er läuft nur bei
  Änderungen unter `android/` oder am Workflow selbst.
- je ein Eintrag `android` in `.eslintignore`, `biome.json` und `.codespellrc`,
  damit ESLint/Prettier, Biome und Codespell der Desktop-App den Kotlin-/JS-Code
  und die deutschen Texte der Android-App nicht prüfen oder umformatieren.

## APK bauen

### Variante A: GitHub Actions (empfohlen, kein SDK nötig)
1. Den Branch ins GitHub-Repo pushen (Änderung unter `android/`).
2. Unter **Actions → Android-Build** läuft der Build automatisch.
3. Im Lauf unter **Artifacts → ferdium-android-apk** die APK herunterladen
   (`app-debug.apk` oder `app-release.apk`) und auf dem Handy installieren
   („Installation aus unbekannten Quellen“ erlauben).

**Feste Download-Adresse fürs Handy** (sobald der Signierschlüssel hinterlegt
ist, siehe unten): jeder Build ersetzt das Vorab-Release `android-latest`,
die APK liegt immer unter
`https://github.com/JoergOstertag/ferdium-app/releases/download/android-latest/ferdium-android.apk`
– ohne GitHub-Anmeldung und ohne ZIP. Der `versionCode` ist die laufende
Build-Nummer, Updates installieren sich deshalb über die alte Version.

**Signierschlüssel einrichten (einmalig, TODO 13).** Android installiert ein
Update nur, wenn es mit demselben Schlüssel signiert ist. Ohne Secrets nimmt
jeder Lauf einen Wegwerf-Schlüssel (dann jedes Mal Deinstallation nötig). Das
Repository ist öffentlich – der Schlüssel gehört deshalb nur in die Secrets:
```bash
keytool -genkeypair -keystore ferdium-release.jks -alias ferdium -keyalg RSA -keysize 4096 -validity 10000
```
```bash
base64 -w0 ferdium-release.jks
```
Unter **Settings → Secrets and variables → Actions** anlegen:
`ANDROID_KEYSTORE_BASE64` (Ausgabe von base64), `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS` (`ferdium`), `ANDROID_KEY_PASSWORD` (leer lassen = wie
Keystore). Die `.jks`-Datei und die Passwörter sicher aufbewahren: Geht der
Schlüssel verloren, lässt sich keine Version mehr als Update installieren.
Der Schritt „Signatur prüfen“ im Build-Protokoll zeigt den SHA-256 des
Zertifikats. Lokal signiert dieselbe Build-Datei, wenn `FERDIUM_KEYSTORE`,
`FERDIUM_KEYSTORE_PASSWORD`, `FERDIUM_KEY_ALIAS` (und optional
`FERDIUM_KEY_PASSWORD`) gesetzt sind, sonst mit dem Debug-Schlüssel.

**Installieren auf dem Handy:** Die APK über den Dateimanager („Dateien“ /
„Eigene Dateien“ → Downloads) antippen, nicht aus dem Browser oder der
Messenger-App heraus. Fehlt der App, aus der die Datei geöffnet wird, das Recht
„Unbekannte Apps installieren“, startet der Paketinstaller auf manchen Geräten
ohne Rückfrage und es passiert nichts. Per USB geht es auch mit
`adb install -r app-release.apk`. Ein Update aus einer anders signierten
Quelle (lokal gebaut, Wegwerf-Schlüssel, alter Build vor TODO 13) geht nur nach
Deinstallation – dabei gehen alle Anmeldungen verloren.

### Variante B: lokal
Voraussetzung: JDK 17 und Android-SDK. Gradle 8.14 läuft nicht mit JDK 25;
dann `JAVA_HOME` auf ein JDK 17 setzen.

Unter Ubuntu/Debian richtet `scripts/setup-dev-env.sh` beides systemweit per
apt ein (`openjdk-17-jdk` und die `google-android-*-installer`-Pakete aus
multiverse nach `/usr/lib/android-sdk`, dazu `/etc/profile.d/ferdium-android-dev.sh`
mit `JAVA_HOME`/`ANDROID_HOME` und `local.properties`):
```bash
scripts/setup-dev-env.sh --check     # zeigt, was fehlt
scripts/setup-dev-env.sh             # installiert (sudo, Lizenzdialog)
```
Die Build-Tools-Version nimmt das Skript aus `buildToolsVersion` in
`app/build.gradle.kts`, ohne Eintrag 34.0.0 (Vorgabe des Android-Gradle-Plugins
8.7). Weil
`/usr/lib/android-sdk` root gehört, kann Gradle fehlende SDK-Pakete nicht
selbst nachladen; andere Versionen über `--build-tools`/`--platform` bzw. das
passende apt-Paket. Unter Windows: Android Studio (bringt JDK und SDK mit).
```bash
./gradlew :core:test            # Unit-Tests der Logik
node --test js-tests/*.test.mjs     # JS-Rezept-Laufzeit + F-Droid-Metadaten
./gradlew :app:assembleDebug    # → app/build/outputs/apk/debug/app-debug.apk
```
Ohne Internet und ohne Android-SDK lässt sich die Kern-Logik mit
`scripts/test-core-offline.sh` testen (nutzt den Kotlin-Compiler einer lokalen
Gradle-Installation; das ZXing-JAR kommt aus dem Gradle-Cache oder per
`ZXING_JAR=/pfad/core-3.5.3.jar`).

**F-Droid:** Beschreibungen und Änderungshinweise liegen im fastlane-Format
unter `fastlane/metadata/android/` (de-DE, en-US), die Vorlage für
fdroiddata unter `fdroid/io.github.ferdiumandroid.yml`. Einreichen erst nach
dem Gerätetest. F-Droid baut selbst und signiert mit eigenem Schlüssel;
F-Droid- und GitHub-APK lassen sich daher nicht gegenseitig aktualisieren.

## Bedienung
- **+** oben rechts: Dienst hinzufügen (Liste mit Suche, oder beliebige Rezept-ID)
- **Tabs** zeigen Icon und Namen des Dienstes – wie am Desktop das eigene
  Icon bzw. Favicon, sonst das Icon des Rezepts.
- **Tab antippen:** Dienst anzeigen. **Lange drücken:** Optionen (neu laden,
  umbenennen, stumm, Benachrichtigungen, Ruhezustand, jetzt schlafen legen,
  dunkles Design, Desktop/Mobil-Ansicht, Daten löschen, entfernen/ausblenden)
- **Ruhezustand** (wie Ferdiums „Hibernation“, Wert kommt auch vom Server):
  Dienst lädt erst beim Antippen und wird nach 5 Minuten im Hintergrund
  schlafen gelegt (Tab zeigt 💤). Spart Speicher und Akku bei vielen Diensten;
  ein schlafender Dienst meldet aber weder Zähler noch Benachrichtigungen.
  Login und Sitzung bleiben erhalten. „Jetzt schlafen legen“ geht für jeden
  Dienst.
- **Dunkles Design:** folgt dem Nachtmodus des Systems, Umschalten ohne
  Neuladen. Wie am Desktop zuerst das Design des Rezepts (`handleDarkMode`
  bzw. `darkmode.css`), sonst algorithmisches Abdunkeln der WebView (Ersatz
  für Dark Reader; braucht eine aktuelle System-WebView). Je Dienst
  abschaltbar.
- **Zurück-Taste:** zurück im Dienst; auf der Startseite geht die App in den
  Hintergrund, die Dienste laufen weiter.
- **Menü → Im Hintergrund aktiv halten:** startet einen Vordergrunddienst, damit
  Android die App nicht beendet → Benachrichtigungen auch bei geschlossener App.
  Kostet etwas Akku.

## Anmeldung bei den Diensten
- **Logins der installierten Einzel-Apps lassen sich nicht übernehmen.**
  Android sperrt die Daten jeder App (Cookies, Tokens, Geräteschlüssel) für
  alle anderen; ohne Root kommt keine App heran. Jeder Dienst wird hier also
  neu angemeldet – bei WhatsApp und Signal als zusätzliches verknüpftes Gerät.
- **Auf demselben Handy ohne QR-Code:** Beim Hinzufügen zeigt der Dialog einen
  Hinweis. WhatsApp: in der Webseite „Mit Telefonnummer verknüpfen“, den Code
  in der WhatsApp-App unter Verknüpfte Geräte eingeben. Telegram: Anmeldung
  per Telefonnummer, der Code kommt in der Telegram-App an.
- **Ziel-App auf demselben Handy installiert** (Logik-Check 2026-12-03):
  - Nach dem Hinzufügen von WhatsApp/Telegram bleibt die App 10 Minuten per
    Vordergrunddienst wach. Sonst friert Android sie ein, sobald man zur
    Ziel-App wechselt (ab Android 12/14 nach wenigen Sekunden), und WhatsApp
    Web könnte die Verknüpfung nicht abschließen. Ein Hinweis unten bietet
    „App öffnen“ an. Noch sicherer: geteilter Bildschirm.
  - Die Ziel-App lässt sich nur **öffnen**, nicht auslesen oder fernsteuern:
    Android trennt die Daten der Apps; ein Bedienungshilfe-Dienst könnte
    zwar fremde Bildschirme lesen, ist aber ein Sicherheitsrisiko und für
    diesen Zweck bei Google Play nicht zulässig. Bewusst nicht umgesetzt.
  - Viele Dienste starten von selbst ihre App (Teams `msteams:`, Slack
    `slack://` nach dem Login, Zoom, WhatsApp in der Mobil-Ansicht). Solche
    Links ohne Antippen werden abgefangen; ein Hinweis fragt „Öffnen?“.
    Sonst landete man mitten in der Anmeldung in der Ziel-App.
  - Anmelde-Links per E-Mail (Slack „Magic Link“) öffnen sich im Browser
    bzw. in der Ziel-App, nicht hier → Passwort oder Code-Anmeldung wählen.
    QR-Anmeldungen (Discord, WhatsApp) gehen auf demselben Handy nicht.
  - **Menü → Bildschirmfoto / QR-Code** (einfachster Weg): Die App sucht im
    sichtbaren Dienst einen QR-Code. Ist er ein Link (z. B. Discord-Login,
    `https://discord.com/ra/…`), öffnet „Direkt öffnen“ die Ziel-App zur
    Bestätigung – ganz ohne Kamera und zweiten Bildschirm. Sonst (WhatsApp:
    nur Schlüsseldaten, nur per Kamera) „Teilen“ an einen Messenger, der am
    PC offen ist (Telegram „Gespeicherte Nachrichten“, Signal „Notiz an
    mich“, Quick Share, Mail …) und dort zügig scannen, oder „In Bilder
    speichern“. Geteilte Bilder werden nach einer Stunde aus dem App-Cache
    gelöscht; die Nachricht im Messenger danach selbst löschen.
  - QR-Code doch nötig? Per Mail o. Ä. weiterreichen ist meist zu langsam:
    Die Codes gelten nur Sekunden bis wenige Minuten und wechseln ständig.
    Was geht: den Handy-Bildschirm **live** auf PC/Fernseher übertragen
    (Android „Bildschirm übertragen“/Smart View, Windows „Projizieren auf
    diesen PC“, scrcpy per USB) und den Code dort mit der Ziel-App scannen.
    Oder ein Bildschirmfoto in Sekunden an den PC schicken (z. B. Quick
    Share) – nur bei Diensten mit länger gültigem Code. Ein QR-Code ist ein
    Anmelde-Schlüssel: nicht in Mails liegen lassen.
- **Passwort-Manager:** Die WebView unterstützt das Autofill-Framework von
  Android (ab 8.0); Google-Passwortmanager, Bitwarden & Co. können
  Login-Formulare ausfüllen. Auf dem Gerät noch ungeprüft (`TODO.md`, 18).
- **Google-Konten** (Gmail, Kalender): Google lehnt Anmeldungen in eingebetteten
  Ansichten teils ab („Dieser Browser ist nicht sicher“). Der Dialog weist
  darauf hin; ob der Desktop-User-Agent reicht, ist ungeprüft (`TODO.md`, 19).
- **Passkeys gehen nicht.** androidx.webkit kennt zwar
  `setWebAuthenticationSupport`, aber keiner der Modi hilft hier: „für die
  App“ verlangt, dass der Dienst diese App per Digital Asset Links als seine
  eigene einträgt (tut kein fremder Dienst), „für Browser“ steht nur Apps
  offen, die Android bzw. Google Play als Browser zulassen. Nach Aktenlage,
  nicht auf dem Gerät ausprobiert.

## Projektaufbau
```
core/   Reines Kotlin (JVM), ohne Android testbar
  FerdiumApi.kt     Server-Client (Login, Dienste, Rezepte)
  PasswordHash.kt   SHA-256/Base64 wie ferdium-app
  Recipe.kt         package.json-Parser, URL-Auflösung ({teamId}, eigene URL)
  Service.kt        Dienst-Modell, JSON, Zusammenführung lokal/Server
  TarGz.kt          Entpacker für Rezeptpakete (mit Zip-Slip-Schutz)
  Badges.kt, LinkPolicy.kt (externe Links, erlaubte Schemata, Desktop-User-Agent)
  LoginHints.kt     Anmeldehinweis je Dienst (WhatsApp, Telegram, Google)
  Profiles.kt       Profilnamen je Dienst, Aufräumen verwaister Profile
  DarkMode.kt       Dark-Mode-Strategie (Rezept-Handler, darkmode.css, algorithmisch)
  Hibernation.kt    Ruhezustand: wann laden, wann schlafen legen
  QrCodes.kt        QR-Code im Bildschirmfoto finden (ZXing), Link oder Daten?
  Screenshots.kt    Dateiname, Aufräumen geteilter Bildschirmfotos
  ServiceIcons.kt   Tab-Icon: Auswahl (Favicon, eigenes, Rezept) und Dateicache
  Downloads.kt + resources/ferdium-download.js
                    blob:/data:-Downloads: Skript, Dateinamen, Größenlimit
  RecipeStore.kt    Rezept-Download (Server-Tarball, sonst GitHub), Cache,
                    Sperre beim Austausch, Nachladen fehlender Dateien im Hintergrund
  WebviewShim.kt + resources/ferdium-shim.js, ferdium-recipe-wrapper.js
app/    Android-App
  MainActivity.kt   Tabs, Sync, Menü, Datei-Upload, Kamera/Mikrofon
  ServiceHost.kt    eine WebView je Dienst (Profil, Shim, Popups, Downloads)
  FerdiumJsBridge.kt  window.FerdiumNative für die Rezepte
  RecipeRepository.kt Android-Hülle um core/RecipeStore (Speicherort, Einstellungen)
  ScreenshotHelper.kt Bildschirmfoto (PixelCopy), Teilen (FileProvider), Speichern
  IconLoader.kt     lädt/zeichnet Tab-Icons (PNG, Rezept-SVG via AndroidSVG)
  DownloadSaver.kt  speichert blob:-Downloads (MediaStore bzw. App-Ordner)
  Notifications.kt, KeepAliveService.kt, SettingsStore.kt, Dialogs.kt
js-tests/  Node-Tests der Rezept-Laufzeit inkl. echter Rezepte als Fixtures
```

### Wie ein Rezept läuft
1. Beim Dokumentstart wird `ferdium-shim.js` eingeschleust
   (`WebViewCompat.addDocumentStartJavaScript`). Es stellt `Ferdium.loop`,
   `setBadge`, `injectCSS`, `onNotify`, `require('path')`, `__dirname` … bereit
   und ersetzt `window.Notification`.
2. Nach dem Laden wird `webview.js` des Rezepts wie ein Node-Modul ausgeführt:
   `module.exports(Ferdium, settings)`.
3. Der Shim ruft die Loop-Funktion jede Sekunde auf (wie Ferdiums Poll) und
   meldet Zähler über `FerdiumNative.setBadge` nur bei Änderung.
4. `injectCSS` nutzt konstruierbare Stylesheets, `injectJSUnsafe` läuft über
   `evaluateJavascript` – beides funktioniert auch bei strenger CSP.
5. Dark Mode: Der Shim fragt beim Start `FerdiumNative.isDarkMode()` ab und
   ruft nach dem Rezeptstart den `handleDarkMode`-Handler mit demselben
   Config-Objekt wie der Desktop auf (`injectDarkModeStyle`,
   `removeDarkModeStyle`, `isDarkModeStyleInjected`, `enable`/`disableDarkMode`),
   sonst bindet er `darkmode.css` ein. Umschalten: `__ferdiumSetDark(an)`.
6. Die Brücke liest Rezeptdateien nur von der Platte. Fehlt eine (älterer
   Cache), wird sie im Hintergrund nachgeladen und wirkt ab dem nächsten
   Laden der Seite – die Seite wartet nie auf das Netz.

## Grenzen (ehrlich)
- Die Desktop-Teile der Rezepte (`index.js`, Electron-Hooks wie
  `overrideUserAgent`) laufen nicht. Stattdessen gibt es einen globalen
  Desktop-User-Agent je Dienst, umschaltbar.
- Dienste mit eigener Android-App (WhatsApp, Telegram, Signal) erlauben ihr
  Web-Angebot teils nur im Desktop-Modus; die Darstellung auf kleinen Displays
  ist dann gezoomt. Im Querformat/Tablet am besten.
- Hintergrund-Benachrichtigungen funktionieren nur, solange der Prozess lebt
  (→ „Im Hintergrund aktiv halten“). Echtes Push wie die nativen Apps gibt es
  nicht.
- Getrennte Sitzungen je Dienst benötigen ein aktuelles „Android System
  WebView“ (Version 110+). Auf älteren Geräten teilen sich alle Dienste die
  Cookies.
- `blob:`/`data:`-Downloads (z. B. Anhänge in WhatsApp Web) werden in der
  Seite ausgelesen und gespeichert, höchstens 25 MB je Datei (größere: im
  Browser öffnen). Der Dateiname kommt aus dem Link (`<a download>`), sonst
  `download.<endung>`.
- Downloads landen ab Android 10 in „Download“, auf Android 8/9 im
  App-Ordner `Android/data/io.github.ferdiumandroid/files/Download` (der
  öffentliche Ordner bräuchte dort eine Speicherberechtigung). Öffnen über die
  Download-Benachrichtigung.
- Die App baut lokal und in GitHub Actions und ließ sich auf einem Handy
  installieren; ein Funktionstest der einzelnen Dienste steht noch aus
  (`TODO.md`, Prüfliste).

## Lizenz und Hinweise
Eigenständiges Projekt, nicht mit dem Ferdium-Team verbunden. Ferdium und die
Rezepte stehen unter Apache-2.0 bzw. MIT; die Test-Fixtures in
`js-tests/fixtures/` sind unveränderte Kopien aus `ferdium/ferdium-recipes`
(MIT). Das App-Symbol ist ein eigenes, schlichtes Motiv.
Rezept-Icons (SVG) zeichnet die Bibliothek AndroidSVG (Apache-2.0), QR-Codes
erkennt ZXing (Apache-2.0).
