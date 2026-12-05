# Änderungen

## 0.1.0 – 2026-11-29
Erste Version.

### Neu
- Native Android-App (Kotlin, minSdk 26, targetSdk 35) mit einem Tab je Dienst.
- Betriebsart „Beides“: lokale Dienste ohne Konto **und** optionaler Login am
  Ferdium-Server (api.ferdium.org oder selbst gehostet) mit Dienst-Sync.
- Ausführung der originalen Ferdium-Rezepte (`webview.js`) über eine
  nachgebaute Rezept-API (`ferdium-shim.js`): `loop`, `setBadge`,
  `setDialogTitle`, `injectCSS`, `injectJSUnsafe`, `onNotify`,
  `handleDarkMode`, `releaseServiceWorkers`, `require('path')`, `__dirname`.
- Rezept-Download vom Ferdium-Server (tar.gz) mit Fallback auf GitHub,
  inklusive Mitladen referenzierter CSS/JS-Dateien.
- Benachrichtigungen aus `Notification` und Service-Workern, Tippen öffnet den
  passenden Tab; Ungelesen-Zähler in den Tabs.
- Eigenes WebView-Profil je Dienst (getrennte Cookies), wenn unterstützt.
- Externe Links im Browser, OAuth-Popups im Vollbilddialog, Datei-Upload,
  Kamera/Mikrofon auf Anfrage, HTTP-Downloads über den DownloadManager.
- Optionaler Vordergrunddienst „Im Hintergrund aktiv halten“.
- WebViews überleben das Schließen der Activity (Application-Kontext).
- GitHub-Actions-Workflow: Tests + Debug-/Release-APK als Artefakt.
- Tests: 30 Kotlin-Unit-Tests (core), 11 Node-Tests der JS-Laufzeit inkl.
  echter Rezepte (WhatsApp, Telegram, Slack, Discord).

### Behoben während der Entwicklung
- Telegram-Rezept ruft `window.onload(...)` direkt auf und brach ohne
  Electron-Umgebung mit `TypeError` ab → Shim stellt einen No-op-Handler bereit.
- Service-Platzhalter standen auch im Kommentarkopf des Shims; ein Dienstname
  mit `*/` hätte den Kommentar beendet → Platzhalter aus dem Kommentar entfernt.
- Passwortfeld: `setSingleLine()` nach `inputType` hätte die Maskierung
  aufgehoben → Reihenfolge korrigiert.

## 2026-11-29 11:27 – Integration in den ferdium-app-Fork
Prompt: "integriere die androind App aus dem Zip File ~/Downloads/ferdium-android-0.1.0.zip in diesen fork des ferdium repositories. Bitte achte dabei darauf daß an der original app so wenig Änderungen wie möglich gemacht werden. die neue android app soll so weit möglich in einem eigenen Unterverzeichnis entstehen und bleiben."

- Inhalt von `ferdium-android-0.1.0.zip` nach `android/` übernommen (Branch
  `feature/android-app`), Quelltext unverändert. `gradle-wrapper.jar` gegen die
  Prüfsumme von services.gradle.org (Gradle 8.14.3) geprüft: gleich.
- Workflow von `android/.github/workflows/` nach `.github/workflows/android.yml`
  verschoben (nur dort führt GitHub Workflows aus): `working-directory: android`,
  Artefakt-Pfade angepasst, Auslöser auf `android/**` und den Workflow selbst
  beschränkt, `permissions: contents: read`.
- Desktop-App: nur je ein Ignore-Eintrag `android` in `.eslintignore` (gilt
  auch für `pnpm reformat-files`/Prettier), `biome.json` und `.codespellrc`.
  Ohne sie würden `pnpm lint` in CI die JS-Dateien unter `android/` prüfen und
  Codespell die deutschen Texte als Tippfehler melden (167 Treffer).
- Neu `android/.gitattributes`: Die Wurzel-`.gitattributes` setzt `* text
  eol=lf` für alles; damit wäre `gradle-wrapper.jar` als Text behandelt
  (Zeilenenden-Umwandlung beschädigt das Archiv) und `gradlew.bat` auf LF
  gezwungen. Jetzt `*.jar binary`, `*.bat eol=crlf`, `gradlew`/`*.sh eol=lf`.
  Geprüft: der eingecheckte Blob der JAR hat die offizielle Prüfsumme.
- README: Abschnitt „Lage im Repository“, Hinweis JDK 17 statt 25.
- Verifikation auf rechner-a (Linux): `node --test js-tests/shim.test.mjs` 11/11
  grün; `./gradlew :core:test` mit JDK 17 30/30 grün; `codespell .` meldet unter
  `android/` nichts mehr. NICHT geprüft: `:app:assembleDebug` (kein Android-SDK
  auf rechner-a, der Android-Teil ist damit weiter unkompiliert), ESLint/Biome der
  Desktop-App (kein `node_modules`), Windows/Cygwin.

## 2026-11-29 11:55 – Installationsskript für JDK 17 und Android-SDK
Prompt: "mach mir daraus ein Installationsskript für die Entwicklungsumgebung und lege das nach ~/git/ferdium-app/ in das android Unterverzeichnis"

- Neu `scripts/setup-dev-env.sh`: installiert per apt `openjdk-17-jdk`,
  `google-android-cmdline-tools-<neueste>-installer`,
  `google-android-platform-<compileSdk>-installer` (compileSdk aus
  `app/build.gradle.kts`), `google-android-build-tools-<V>-installer`
  (V = `buildToolsVersion` aus `app/build.gradle.kts`, ohne Eintrag 34.0.0,
  die Vorgabe von AGP 8.7) und
  `google-android-platform-tools-installer`; schreibt
  `/etc/profile.d/ferdium-android-dev.sh` (`JAVA_HOME`, `ANDROID_HOME`) und
  `sdk.dir` in `local.properties`; ruft bei fehlender Lizenzdatei
  `sdkmanager --licenses`. Optionen `--check`, `--dry-run`, `--build-tools`,
  `--platform`, `--no-profile`, `--verify`, `--help`, `--man`.
  Bereits installierte Pakete werden übersprungen; fehlt ein Paket im Repo,
  Abbruch vor jeder Änderung.
- README „Variante B: lokal“: Aufruf und Grenzen des Skripts.
- Verifikation auf rechner-a (Ubuntu 26.04): `bash -n`, `shellcheck` ohne Befund;
  `--help`/`--man`/unbekannte Option (Rückgabe 2) geprüft; `--check` und
  `--dry-run` gelaufen: JDK 17, cmdline-tools 19.0, platform-35,
  platform-tools, build-tools 35.0.0 und Lizenzdatei waren schon installiert.
  `./gradlew :app:assembleDebug` mit JDK 17 auf dem eingecheckten Stand (ohne
  `buildToolsVersion`) scheitert an „Failed to install … build-tools;34.0.0“
  – bestätigt, dass AGP 8.7 ohne Eintrag 34.0.0 verlangt und Gradle in das
  root-eigene `/usr/lib/android-sdk` nicht nachladen kann. Beide Fälle von
  `--check` geprüft: mit dem (noch nicht eingecheckten) Pin
  `buildToolsVersion = "35.0.0"` der parallelen Sitzung → 35.0.0, alles
  installiert; mit dem HEAD-Stand der Builddatei (Kopie im Scratchpad) →
  34.0.0. Dieser Commit enthält `app/build.gradle.kts` NICHT. NICHT
  ausgeführt: die Installation selbst (sudo), ein erfolgreicher App-Build;
  Cygwin/Windows (Skript bricht dort nach Aktenlage mit Hinweis ab).

## 2026-11-29 11:58 – App baut lokal: build-tools auf 35.0.0 festgelegt
Prompt: "schau noch mal es wurde einiges nach installiert"

- Ursache: `./gradlew :app:assembleDebug` brach mit „Failed to install …
  build-tools;34.0.0 … licences have not been accepted“ ab. AGP 8.7.3 verlangt
  ohne Angabe build-tools 34.0.0; installiert ist unter `/usr/lib/android-sdk`
  (root-eigen, Gradle kann dort nicht nachladen) nur 35.0.0.
- Fix: `buildToolsVersion = "35.0.0"` in `app/build.gradle.kts` (passend zu
  `compileSdk = 35`). `scripts/setup-dev-env.sh` liest diesen Wert und
  installiert dieselbe Version.
- Verifikation auf rechner-a mit `/usr/lib/jvm/java-17-openjdk-amd64` und
  `ANDROID_HOME=/usr/lib/android-sdk`:
  `./gradlew :core:test :app:assembleDebug :app:assembleRelease` →
  BUILD SUCCESSFUL. `app-debug.apk` 6,1 MB, `app-release.apk` 2,2 MB (R8),
  `aapt2 dump badging`: io.github.ferdiumandroid 0.1.0, minSdk 26,
  compileSdk 35; `apksigner verify`: Release mit Debug-Schlüssel signiert
  (wie in `app/build.gradle.kts` vorgesehen). Damit ist der Android-Teil
  erstmals kompiliert. NICHT geprüft: Lauf auf Gerät/Emulator, GitHub Actions.
- Korrektur: In den Einträgen von 11:27 stand fälschlich „rechner-b“, gearbeitet
  wurde auf rechner-a (`uname -n`); dort berichtigt.

## 2026-11-29 12:41 – Erster GitHub-Actions-Build erfolgreich
Prompt: "kannst du auf ssh umstellen?"

- `origin` von HTTPS (keine Zugangsdaten auf rechner-a) auf SSH umgestellt:
  `git@github.com:JoergOstertag/ferdium-app.git`; `feature/android-app`
  gepusht.
- Lauf „Android-Build“ 46263291363: alle Schritte grün (JS-Tests,
  `:core:test`, `:app:assembleDebug :app:assembleRelease`); Artefakte
  `ferdium-android-apk` (6,4 MB) und `test-reports`. Die Desktop-Workflows
  liefen nicht mit (sie reagieren nur auf `develop`).
- TODO-Punkt „Ersten GitHub-Actions-Build prüfen“ erledigt und entfernt.

## 2026-11-29 12:55 – Erste Installation auf einem Handy; Installationshinweis
Prompt: "über den Dateimanager hat es geklappt, App installiert ..."

- `app-release.apk` (rechner-a-Bau) auf dem Smartphone des Nutzers installiert.
  Öffnen aus der Download-Rückfrage („mit Paketinstallation“) tat nichts;
  über den Dateimanager → Downloads ging es.
- README: Abschnitt „Installieren auf dem Handy“ (Dateimanager, adb,
  verschiedene Debug-Schlüssel je Bau-Rechner).
- Noch offen (TODO): Funktionstest der Dienste auf dem Gerät.


## 2026-11-29 14:04 – Anmeldehinweise; Login-Wege dokumentiert; TODO mit Übersicht
Prompt: "erledige das alles" / "und danach pushe" (bezogen auf den Vorschlag:
Telefonnummer-Hinweis für WhatsApp/Telegram, Autofill und Google-Login
prüfen, Passkeys)

- Neu `core/.../LoginHints.kt`: ordnet Rezept-IDs einem Anmeldehinweis zu
  (WhatsApp → „Mit Telefonnummer verknüpfen“, Telegram → Code per App,
  Gmail/Google-*/Hangouts Chat → Hinweis auf Googles Sperre für eingebettete
  Ansichten). `Dialogs.configureService` zeigt den Text über den Eingabefeldern,
  Texte in `res/values/strings.xml`. 3 neue Unit-Tests (`LoginHintsTest`).
- Autofill: nichts zu ändern – die WebView unterstützt das Autofill-Framework
  ab Android 8, und die App schaltet es nirgends ab (`grep -ri autofill`
  leer). Prüfung auf dem Gerät als TODO 18.
- Passkeys: nach Aktenlage nicht machbar, daher kein Code. androidx.webkit
  1.12.1 hat `WebSettingsCompat.setWebAuthenticationSupport` (mit `javap` in
  der AAR nachgesehen), aber „FOR_APP“ setzt eine Digital-Asset-Links-Zuordnung
  des Dienstes zu dieser App voraus, „FOR_BROWSER“ ist zugelassenen Browsern
  vorbehalten. In README „Anmeldung bei den Diensten“ begründet.
- Google-Login: kein Code, bis feststeht, ob er in der WebView scheitert
  (TODO 19 → 15).
- README: neuer Abschnitt „Anmeldung bei den Diensten“; veralteter Satz „ohne
  Gerät erstellt“ in „Grenzen“ ersetzt; `LoginHints.kt` im Projektaufbau.
- TODO.md nach den globalen Regeln umgebaut: Übersicht im Kopf, feste Nummern
  1–20, Gerätetests in der PRÜFLISTE (Handy). Neu: 14 (Lint-Fehler
  `RestrictedApi` in `ServiceHost.kt:120`, schon vorher vorhanden, beim
  `lintDebug`-Lauf aufgefallen), 15, 18, 19, 20.
- Verifikation auf rechner-a, JDK 17: `./gradlew :core:test :app:assembleDebug
  :app:assembleRelease :app:lintDebug` → BUILD SUCCESSFUL, 33/33 Tests grün;
  Lint: 1 Fehler (= TODO 14, nicht neu). Auf dem Gerät NICHT geprüft:
  Darstellung der Hinweise im Dialog.

## 2026-11-30 10:14 – Logik-Check der Android-App, gefundene Fehler behoben
Prompt: "Bitte kompletten logik ckeck der android Version"

Gesamten Code unter `android/` durchgesehen (core, app, JS-Laufzeit, Tests,
Manifest, Build) und mit der Desktop-App verglichen (`src/jsUtils.ts`,
`src/models/Service.ts`, `src/webview/notifications.ts`). Behoben:

- **Badge-Zahlen falsch** (`ferdium-shim.js`): `safeParseInt` entfernte vor
  dem Parsen alle Nicht-Ziffern. Aus „2 von 10“ wurde 210, aus „1.5“ 15.
  Ferdium nimmt `Number.parseInt(text, 10)` (führende Zahl). Jetzt identisch.
- **Absturz durch Webseite** (`ServiceHost.openExternal`): Über
  `Ferdium.openNewWindow`/`shell.openExternal` konnte jede Seite eine
  `file://`-URL an Android geben; ein `file://`-Intent wirft ab Android 7
  `FileUriExposedException` → App-Absturz. Neu `LinkPolicy.isAllowedExternalUrl`
  (sperrt file/content/javascript/data/blob/about), außerdem werden alle
  Laufzeitfehler beim Starten des Ziels abgefangen.
- **Absturz beim Download auf Android 8/9** (`ServiceHost.startDownload`):
  `setDestinationInExternalPublicDir` verlangt dort `WRITE_EXTERNAL_STORAGE`,
  das die App nicht hat → `SecurityException`. Unter API 29 jetzt der
  App-eigene Download-Ordner; `enqueue` abgesichert, neuer Text
  `download_failed`.
- **Abmelden wurde rückgängig gemacht** (`MainActivity.syncWithServer`): Lief
  ein Sync, während man sich abmeldete, schrieb er die Server-Dienste danach
  wieder in die Liste. Außerdem las und schrieb der IO-Thread die Dienstliste
  und konnte eine gleichzeitige Änderung (Dienst hinzugefügt/umbenannt)
  überschreiben. Jetzt: nur Abruf im IO-Thread, Zusammenführen auf dem
  Main-Thread und nur, wenn das Token noch dasselbe ist.
- **Logins entfernter Dienste blieben liegen**: `ProfileStore.deleteProfile`
  scheitert, solange die gerade zerstörte WebView das Profil hält
  (`runCatching` verschluckte das). Neu `core/Profiles.kt` +
  `ServiceHost.deleteOrphanProfiles`: beim Start eines frischen Prozesses
  werden `svc-*`-Profile ohne Dienst gelöscht.
- **IP-Adressen als gleiche Domain** (`LinkPolicy`): Die Zwei-Label-Regel
  machte aus `10.0.1.10` und `203.0.113.21` beide „1.10“. IP-Adressen werden
  jetzt exakt verglichen (selbst gehostete Dienste im LAN).
- **Login-Weiterleitungen im Browser** (`LinkPolicy.shouldOpenExternally`):
  Auch Server-Weiterleitungen (keine Klicks) auf eine fremde Domain gingen in
  den System-Browser, z. B. messenger.com → facebook.com mitten im Login.
  Weiterleitungen (`WebResourceRequest.isRedirect`) bleiben jetzt im Dienst,
  wie Navigationen am Desktop. `javascript:` wird nicht mehr nach außen gereicht.
- **Rezept-URL-Änderung ohne Wirkung** („Rezepte aktualisieren“): Es wurde nur
  `reload()` aufgerufen; eine geänderte `serviceURL` kam nie an. Jetzt erst
  `reloadServices()` (baut geänderte Dienste neu auf), dann `reload()` der
  übrigen.
- **Popup-Leck im Hintergrund** (`ServiceHost.createPopup`): Ohne Activity
  blieb ein internes Popup als unsichtbare WebView bestehen; wird verworfen.
- **Platzhalter im Dienstnamen** (`WebviewShim.shim`): `__DARK__` wurde nach
  den Settings ersetzt und konnte so den Dienstnamen verändern. Settings
  (Nutzerdaten) werden jetzt zuletzt eingesetzt.
- Server-Dienstliste: `isNotificationEnabled`, `isBadgeEnabled`, `order` fallen
  wie `isEnabled`/`isMuted` auf `settings` zurück.
- `onNewIntent` ruft `setIntent`; Kommentar zu `RECIPE_ID` berichtigt
  (Großbuchstaben sind erlaubt).
- js-tests: Ersetzungen per Funktion, damit `$&`/`$'` in Rezeptcode oder
  Namen nicht als Ersetzungsmuster gelten (betraf nur die Tests, Kotlin
  ersetzt wörtlich).
- Gefunden, nicht behoben (TODO 21–24): synchroner Netzabruf im Brücken-Thread,
  Benachrichtigungsgruppe ohne Zusammenfassung, 401-Meldung bei jedem Start,
  Rezeptordner ohne Lesesperre. Zeilenverweis in TODO 14 auf
  `ServiceHost.kt:122` nachgeführt.
- Tests: 7 neue Kotlin-Tests (40 statt 33), 1 neuer JS-Test (12 statt 11),
  erweiterter safeParseInt-Test.
- Verifikation in der Cloud-Sitzung (Linux, JDK 21): `node --test
  js-tests/shim.test.mjs` 12/12 grün; `scripts/test-core-offline.sh` mit
  Gradle 8.14.3 → 40/40 grün. NICHT lokal geprüft: Kompilieren des
  App-Moduls (`./gradlew` scheitert hier, weil dl.google.com gesperrt ist).
  Das übernimmt GitHub Actions: Lauf „Android-Build“ 46398298982 auf
  `claude/compassionate-dijkstra-wnw5j8` grün (JS-Tests, `:core:test`,
  Debug- und Release-APK). Gerätetest offen (TODO 25).


## 2026-12-01 19:16 – Offene Punkte aus dem Logik-Check erledigt (TODO 21–24)
Prompt: "weiter"

- **TODO 21, Seite wartete auf das Netz:** `FerdiumJsBridge.readRecipeFile`
  lud eine fehlende Rezeptdatei synchron von GitHub und blockierte dabei den
  JS-Thread der Seite (bis 45 s). Jetzt liest die Brücke nur von der Platte;
  fehlt die Datei, kommt sofort „leer“ und sie wird über einen
  Hintergrund-Thread nachgeladen (je Datei höchstens ein Auftrag, nach
  Fehlschlag erneut). Normalfall unverändert: Beim Installieren werden alle
  von `webview.js` genannten Dateien mitgeladen bzw. stecken im Server-Tarball.
- **TODO 24, Rezeptordner ohne Sperre:** Lesen und Ordnertausch laufen jetzt
  unter derselben Sperre; der Download selbst außerhalb, damit der Main-Thread
  (`config()` in `reloadServices`) nie auf das Netz wartet. Vorher war
  `install` zwar `@Synchronized`, hielt die Sperre aber während des Downloads,
  und die Leser nahmen sie gar nicht.
- Dafür die Rezeptlogik aus `app/RecipeRepository.kt` als
  `core/RecipeStore.kt` ins core-Modul verschoben (ohne Android testbar);
  `RecipeRepository` ist nur noch die Android-Hülle (Speicherort,
  Einstellungen, Executor).
- **TODO 22, Benachrichtigungen bündelten nicht:** `setGroup` ohne
  Zusammenfassung wirkt nicht. Neu je Dienst eine Zusammenfassung
  (`setGroupSummary`, feste ID, `GROUP_ALERT_CHILDREN` → kein doppelter Ton).
- **TODO 23, „Anmeldung abgelaufen“ bei jedem Start:** Bei 401 verwirft der
  Sync das Token (nur wenn es noch das angefragte ist). Server-Dienste
  bleiben stehen; der Login-Dialog bietet „Abmelden“, solange Server-Dienste
  vorhanden sind, damit man sie auch ohne neue Anmeldung entfernen kann.
- README: Projektaufbau (`RecipeStore.kt`), Ablauf Rezept Schritt 5,
  Verhalten bei abgelaufener Anmeldung. TODO: 21–24 entfernt (Nummern
  bleiben vergeben), neuer Prüfpunkt 26 für das Gerät.
- Tests: neu `RecipeStoreTest` mit 7 Tests (GitHub-Installation inkl. Assets,
  Nachladen ohne Netz im Lesepfad, Wiederholung nach Fehlschlag, Pfad-Schutz,
  Server-Tarball mit GitHub-Fallback, vollständiger Ordnertausch, Leser
  warten nicht auf einen hängenden Download). Gesamt 47 Kotlin-Tests.
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  → 47/47 grün, `node --test js-tests/shim.test.mjs` → 12/12 grün. App-Modul:
  GitHub-Actions-Lauf „Android-Build“ 46724522590 (Commit b75779b) grün
  (JS-Tests, `:core:test`, Debug- und Release-APK). Gerätetest offen (TODO 26).

## 2026-12-01 19:45 – GitHub-Fehler geprüft; Gradle-Cache im Android-Workflow
Prompt: "checke die fehler auf github"

- Lauf „Android-Build“ 46725110417 (Commit 37b4ca7, nur Doku) fehlgeschlagen
  im Schritt „Kotlin-Tests (core)“: Maven Central antwortete beim Laden von
  `error_prone_annotations:2.3.1` mit **HTTP 429 Too Many Requests**. Kein
  Code-Fehler. Ursache dahinter: `gradle/actions/setup-gradle@v4` stand auf
  `cache-read-only: true` (Vorgabe außerhalb des Default-Branches `develop`,
  im Log sichtbar), der Cache wurde also nie geschrieben und jeder Lauf lud
  alle Abhängigkeiten neu.
- Fix in `.github/workflows/android.yml`: `cache-read-only: false`; den in v4
  nicht mehr bekannten Parameter `build-root-directory` (Warnung „Unexpected
  input“) entfernt.
- Läufe „Builds“ 46363036856 und 46662984510 (nächtlich, `develop`): Schritt
  „Checkout … 'nightly' branch“ scheitert mit „A branch or tag with the name
  'nightly' could not be found“. Der Workflow stammt aus dem Original
  (ferdium/ferdium-app) und erwartet dessen `nightly`-Branch samt
  Veröffentlichungs-Secrets. Betrifft die Desktop-App auf `develop`, nicht
  `android/`; hier NICHT geändert (Entscheidung des Nutzers, siehe Antwort).

## 2026-12-01 20:45 – blob:/data:-Downloads (TODO 5)
Prompt: "weiter"

- Bisher zeigten `blob:`- und `data:`-Downloads (z. B. Bilder, PDFs und
  Sprachnachrichten in WhatsApp Web) nur „wird nicht unterstützt“: Diese URLs
  existieren nur im Speicher der Seite, der DownloadManager kommt nicht heran.
- Ablauf jetzt: `ServiceHost.startDownload` erkennt sie
  (`Downloads.needsInPageFetch`) und führt in der Seite
  `ferdium-download.js` aus: `fetch(url)` → `FileReader.readAsDataURL` →
  `FerdiumNative.saveDownload(token, base64, mime, name, fehler)`.
  `FerdiumJsBridge.saveDownload` dekodiert und schreibt auf einem eigenen
  IO-Thread (`FerdiumApp.ioExecutor`), damit die Seite nicht wartet;
  `DownloadSaver` speichert ab Android 10 per MediaStore in „Download“
  (ohne Berechtigung, Datei erst nach dem Schreiben sichtbar), auf Android
  8/9 im App-Ordner mit Eintrag beim DownloadManager (Benachrichtigung zum
  Öffnen).
- Sicherheit: Die Brücke ist für jede Seite und jedes iframe erreichbar
  (TODO 10). Gespeichert wird deshalb nur mit einem Einmal-Token, das die
  App beim Start des Downloads selbst vergibt (höchstens 20 offene). Dateinamen
  der Seite werden gesäubert (`Downloads.sanitizeFileName`: nur letzter
  Pfadteil, keine Sonder-/Steuerzeichen, keine führenden Punkte, Länge
  begrenzt, Endung aus dem MIME-Typ ergänzt). Obergrenze 25 MB je Datei
  (Base64 über die Brücke kostet ein Mehrfaches an Speicher); Länge wird vor
  dem Dekodieren geprüft.
- Dateiname: Die WebView meldet bei blob:-Downloads keinen Namen. Der Shim
  merkt sich deshalb das `download`-Attribut angeklickter Links, auch bei
  per Skript erzeugten Links, die nie ins DOM kommen
  (`HTMLAnchorElement.prototype.click` umhüllt, Original läuft weiter).
- Neue Texte: `download_preparing`, `download_saved`, `download_saved_app`,
  `download_too_large`; `download_failed` lautet jetzt „konnte nicht
  gespeichert werden“. R8: `core.Downloads` behalten (lädt eine Ressource).
- README (Grenzen, Projektaufbau), TODO: Punkt 5 entfernt, neuer Prüfpunkt 27.
- Tests: neu `DownloadsTest` (7 Kotlin-Tests: Dateinamen, Endungen,
  Längenlimit, eindeutige Namen, Schema-Erkennung, sichere Einbettung im
  Skript) → 54 gesamt; 3 neue Node-Tests (Namensmerken per Klick und per
  `a.click()` ohne DOM, Skript mit nachgebautem `fetch`/`FileReader` inkl.
  Fehlerfällen) → 15 gesamt.
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  54/54 grün, `node --test js-tests/shim.test.mjs` 15/15 grün. App-Modul:
  GitHub-Actions-Lauf 46741347213 (Commit 990d923) grün, Debug- und
  Release-APK gebaut; der Gradle-Cache wurde dabei erstmals wiederverwendet
  (alle Abhängigkeiten aus dem Cache, kein Maven-Central-Abruf).
  Gerätetest offen (TODO 27).

## 2026-12-01 22:16 – Dark Mode (TODO 4)
Prompt: "Weiter"

- **Fehler behoben:** `Ferdium.handleDarkMode` rief den Handler des Rezepts
  mit einem leeren Objekt auf (`handler(true, {})`). Rezepte, die wie am
  Desktop `config.injectDarkModeStyle()` aufrufen, brachen mit `TypeError` ab.
  Außerdem wurde `darkmode.css` nie genutzt, und der Wert war beim Anlegen der
  WebView fest ins Skript geschrieben (nie gesetzt: immer hell).
- Umsetzung wie ferdium-app `src/webview/recipe.ts`: (1) Handler des Rezepts
  mit vollem Config-Objekt (`injectDarkModeStyle`, `removeDarkModeStyle`,
  `isDarkModeStyleInjected`, `enableDarkMode`/`disableDarkMode`), aufgerufen
  nach dem Rezeptstart (Wrapper) und beim Umschalten; (2) sonst
  `darkmode.css` des Rezepts; (3) sonst statt Dark Reader das algorithmische
  Abdunkeln der WebView (`WebSettingsCompat.setAlgorithmicDarkeningAllowed`),
  nur wenn das Rezept nichts Eigenes hat (`core/DarkMode.kt`), damit nichts
  doppelt abgedunkelt wird. `enable`/`disableDarkMode` eines Handlers steuern
  ebenfalls das algorithmische Abdunkeln (Brücke `setAlgorithmicDarkening`).
- Der Shim fragt den Modus beim Start über die Brücke ab (`isDarkMode`,
  Platzhalter `__DARK__` entfällt); `ServiceHost.refreshDarkMode` schaltet live
  per `__ferdiumSetDark` um. Quelle: System-Nachtmodus
  (`FerdiumApp.isSystemNightMode`) und neuer Geräte-Schalter je Dienst
  `ServiceConfig.darkModeOnDevice` (Standard an, übersteht den Server-Sync,
  Langdruck-Menü „Dunkles Design für diesen Dienst aus/an“).
- Manifest: `uiMode` aus `configChanges` entfernt. Beim Wechsel des
  Nachtmodus baut Android die Activity neu auf (Toolbar/Dialoge wechseln mit);
  die WebViews überleben das und schalten ohne Neuladen um.
- `RecipeStore`: lädt beim GitHub-Download `darkmode.css` mit (webview.js nennt
  sie nicht); `hasFile`. Neu: Dateien, die es an der Quelle nicht gibt (404),
  werden pro Prozess gemerkt und nicht bei jedem Seitenaufruf erneut
  angefragt; Netzfehler werden weiter wiederholt, Neu-Installieren leert die
  Liste. (Ohne das hätte jedes Rezept ohne darkmode.css bei jedem Laden bei
  GitHub angefragt.)
- README (Bedienung, Rezept-Ablauf Schritt 5, Projektaufbau), TODO: Punkt 4
  entfernt, neuer Prüfpunkt 28.
- Tests: neu `DarkModeTest` (4), `RecipeStoreTest` angepasst/erweitert (404
  vs. Netzfehler, darkmode.css bei GitHub-Installation) → 59 Kotlin-Tests;
  3 neue Node-Tests (darkmode.css ein/aus live, hell ohne CSS, Handler mit
  vollem Config-Objekt inkl. algorithmischem Schalter) → 18.
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  59/59 grün, `node --test js-tests/shim.test.mjs` 18/18 grün. App-Modul:
  GitHub-Actions-Lauf 46757989641 (Commit 1d38ffe) grün, Debug- und
  Release-APK gebaut. Gerätetest offen (TODO 28).

## 2026-12-02 19:56 – Ruhezustand / Dienste erst beim Öffnen laden (TODO 7)
Prompt: "weiter"

- Umgesetzt nach dem Vorbild von Ferdiums „Hibernation“ (`isHibernationEnabled`
  je Dienst, Desktop-Standard `hibernationStrategy: '300'` s in
  `src/config.ts`), statt einer reinen Android-Sonderlösung:
  - Dienste mit Ruhezustand bekommen beim Start keine WebView, nur einen Tab
    (💤); Antippen weckt sie. Der zuletzt geöffnete Dienst lädt immer.
  - Nach 5 Minuten im Hintergrund legt `FerdiumApp.checkHibernation`
    (Prüfung jede Minute) sie wieder schlafen: WebView zerstört, Zähler
    verworfen, Sitzung im WebView-Profil bleibt. Der zuletzt geöffnete Dienst
    schläft nie automatisch, auch nicht bei App im Hintergrund.
  - Langdruck-Menü: „Jetzt schlafen legen“ (für jeden wachen Dienst, solange
    es mehr als einen Tab gibt; beim angezeigten Dienst wird vorher auf einen
    anderen Tab gewechselt, sonst würde er sofort wieder geweckt) und
    „Ruhezustand an/aus“.
- `core/Hibernation.kt`: Regeln (`loadNow`, `dueForSleep`, `isEnabled`,
  `toggled`). `ServiceConfig`: `isHibernationEnabled` (vom Server, direkt oder
  unter `settings`) und Geräte-Override `hibernateOnDevice` (`null` = Server
  folgen; übersteht den Sync). `Badges.tabLabel(…, sleeping)` → „Name 💤“.
- `MainActivity`: Tabs jetzt aus `tabServices` (wach oder schlafend) statt
  nur aus laufenden WebViews; `createHost`/`wakeService`/`sleepService`;
  Ruhezustands-Uhr per `markActive` beim Verlassen/Öffnen eines Tabs.
  Nebeneffekt: Stürzt der Renderer eines Dienstes mit Ruhezustand ab, wird er
  nicht sofort neu geladen, sondern schläft bis zum nächsten Öffnen.
- Hinweis für den Alltag: Schlafende Dienste melden keine Nachrichten. Für
  Messenger, bei denen man Benachrichtigungen will, Ruhezustand aus lassen.
- README (Bedienung, Projektaufbau), TODO: Punkt 7 entfernt, Prüfpunkt 29.
- Tests: neu `HibernationTest` (6) → 65 Kotlin-Tests; Node 18 (unverändert).
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  65/65 grün, `node --test js-tests/shim.test.mjs` 18/18 grün. App-Modul:
  GitHub-Actions-Lauf 46957776056 (Commit 6b62a75) grün, Debug- und
  Release-APK gebaut. Gerätetest offen (TODO 29).

## 2026-12-02 22:45 – Dienst-Icons in den Tabs (TODO 1)
Prompt: "Weiter"

- Icon-Wahl wie `Service.icon` in der Desktop-App (`src/models/Service.ts`):
  „Favicon verwenden“ (`useFavicon`, Google-Favicon-Dienst wie
  `getFaviconUrl`) → eigenes Icon vom Server (`iconUrl`) → Rezept-`icon.svg`.
  Das Token hängt der Desktop nur an Adressen des eigenen lokalen Servers;
  `/v1/icon/<id>` am Ferdium-Server ist öffentlich → Abruf ohne Token.
- `core/ServiceIcons.kt`: `IconSource` (Remote/Recipe), `sourceFor`, nur
  absolute http(s)-Adressen, Bilderkennung an den ersten Bytes (keine
  HTML-Fehlerseite als Icon), Grenze 512 KB. `IconCache`: Dateicache
  `files/icons/<sha256>.img` (Temp-Datei + Umbenennen), `retainOnly` räumt
  nach dem Sync nicht mehr genutzte Icons weg.
- `ServiceConfig`: neue Server-Felder `iconUrl`, `useFavicon` (direkt oder
  unter `settings`), werden gespeichert und beim Sync aktualisiert.
- `RecipeStore`: GitHub-Installation lädt `icon.svg` mit (Server-Tarball hat
  es ohnehin). Für ältere Installationen ohne Icon: `readTextOrFetch` lädt
  die Datei im Hintergrund-Thread sofort (statt erst beim nächsten Start).
- App: `IconLoader` (Netz + Dekodieren auf dem IO-Thread, Speicher-Cache mit
  64 Bitmaps à 24 dp, gleiche Anfragen gebündelt). SVG über die Bibliothek
  AndroidSVG 1.4 (Apache-2.0); fehlt die viewBox, wird sie aus Breite/Höhe
  gebildet. Tabs: Icon links neben dem Namen (`tabInlineLabel`), Originalfarben
  (`tabIconTint = null`), schlafende Dienste blass. Das Icon wird per
  Dienst-ID dem Tab zugeordnet, nicht am Tab-Objekt gemerkt – TabLayout
  verwendet Tab-Objekte nach `removeAllTabs` wieder, ein spätes Bild landete
  sonst im falschen Tab.
- README (Bedienung, Projektaufbau), TODO: Punkt 1 entfernt, Prüfpunkt 30.
- Tests: neu `ServiceIconsTest` (6), `RecipeStoreTest` +2 → 73 Kotlin-Tests;
  Node 18 (unverändert).
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  73/73 grün, `node --test js-tests/shim.test.mjs` 18/18 grün. App-Modul
  (inkl. AndroidSVG): GitHub-Actions-Lauf 46988176155 (Commit 6ecdc3b) grün,
  Debug- und Release-APK gebaut. Gerätetest offen (TODO 30).

## 2026-12-03 09:28 – Logik-Check: Anmeldung bei installierter Ziel-App
Prompt: "prüfe noch mal ob die registrierung logisch auch auf einem Smartphone funktioniert auf dem die Ziel App und usere gleichzeitig installiert ist." – Nachtrag: "Evtl. kann man die Ziel App auch direkt ansteuern/auslesen um das aufschalten auf den bestehenden Account zu vereinfachen"

Gefundene Probleme und Ursachen:
- **Sprung in die Ziel-App mitten in der Anmeldung:** Nicht-Web-Schemata
  (`slack://`, `msteams:`, `intent://`) gingen IMMER an Android – auch wenn
  die Seite sie von selbst aufruft (Teams-Launcher, Slack `/ssb/redirect`
  nach dem Login). Am Desktop läuft das ins Leere, auf dem Handy öffnet die
  installierte App. Behoben: `LinkPolicy.decide` lässt solche Links nur bei
  Nutzergeste hinaus (`WebResourceRequest.hasGesture`, bei Popups
  `isUserGesture` aus `onCreateWindow`); sonst Hinweis mit „Öffnen“.
  Nebenbei: `window.open("slack://…")` hinterließ vorher eine unsichtbare
  Popup-WebView – jetzt entschieden und zerstört.
- **Einfrieren während der Code-Eingabe:** Beim Wechsel zu WhatsApp, um den
  Code einzugeben, liegt diese App im Hintergrund; Android friert solche Apps
  ab 12/14 nach Sekunden ein (Cached-App-Freezer), der WebView-Renderer
  gehört dazu. WhatsApp Web muss die Verknüpfung aber genau dann
  abschließen. Behoben: Nach dem Hinzufügen von WhatsApp/Telegram läuft der
  Vordergrunddienst 10 Min. (`KeepAliveService.startForLogin`, beendet sich
  selbst, wenn Dauerbetrieb aus ist; nach Prozess-Neustart sofort).
- Hinweistext WhatsApp: Tipp „geteilter Bildschirm“.

Zum Nachtrag (Ziel-App ansteuern/auslesen):
- Auslesen geht nicht (App-Sandbox; Sitzungsschlüssel von WhatsApp/Telegram
  sind zudem an das Gerät gebunden). Fernsteuern ginge nur per
  Bedienungshilfe-Dienst – Sicherheitsrisiko, bei Google Play für diesen
  Zweck unzulässig → bewusst nicht.
- Umgesetzt ist das Mögliche: Hinweis mit „App öffnen“ (Start-Intent der
  installierten Ziel-App; `<queries>` für WhatsApp, WhatsApp Business,
  Telegram, Telegram (Web-APK), Telegram X). Direkt in „Verknüpfte Geräte“
  springen geht nicht – WhatsApp bietet dafür keinen öffentlichen Link.
- Tests: neu `SamePhoneLoginTest` (4) → 77 Kotlin-Tests; Node 18 unverändert.
- README (Anmeldung), TODO: Prüfpunkt 31.
- Verifikation in der Cloud-Sitzung (JDK 21): `scripts/test-core-offline.sh`
  77/77 grün, `node --test js-tests/shim.test.mjs` 18/18 grün. App-Modul:
  GitHub-Actions-Lauf 47076329736 (Commit abb3f60) grün, Debug- und
  Release-APK gebaut. Gerätetest offen (TODO 31).

## 2026-12-03 17:16 – Fester Signierschlüssel, Download-Adresse, F-Droid-Metadaten (TODO 13)
Prompt: "weiter mit den TODO"

- Ursache des Update-Problems: Release-APKs waren mit dem Debug-Schlüssel
  signiert, den jeder GitHub-Runner neu erzeugt → jede APK hatte eine andere
  Signatur, Android verweigert das Drüberinstallieren, nur Deinstallieren
  (Anmeldungen weg) half. Zudem war `versionCode` immer 1.
- `app/build.gradle.kts`: Release-Signatur aus Umgebungsvariablen
  (`FERDIUM_KEYSTORE`, `…_PASSWORD`, `FERDIUM_KEY_ALIAS`, `FERDIUM_KEY_PASSWORD`),
  sonst Debug-Schlüssel. `versionCode` aus `VERSION_CODE` (CI: Build-Nummer).
  Kein Schlüssel im Repository (öffentlich).
- Workflow: Schlüssel aus Secret `ANDROID_KEYSTORE_BASE64` (+ Passwörter,
  Alias); ohne Secret ein Wegwerf-Schlüssel, damit der Signierpfad in jedem
  Lauf mitgetestet wird. Neuer Schritt „Signatur prüfen“ (apksigner,
  SHA-256 des Zertifikats). Mit echtem Schlüssel und bei Push: Vorab-Release
  `android-latest` mit `ferdium-android.apk` → feste Download-Adresse ohne
  Anmeldung/ZIP. Dafür `permissions: contents: write`. Bei mehreren Branches
  überschreibt der jeweils letzte Build das Release.
- F-Droid: fastlane-Metadaten (de-DE, en-US: Titel, Kurz-/Langbeschreibung,
  Changelog 1), Vorlage `fdroid/io.github.ferdiumandroid.yml` (Anti-Feature
  NonFreeNet). Einreichen erst nach dem Gerätetest.
- Tests: neu `js-tests/metadata.test.mjs` (Längengrenzen von F-Droid,
  Changelog zum versionCode) → Node 20; CI führt jetzt alle
  `js-tests/*.test.mjs` aus. Kotlin 77 unverändert.
- README (APK bauen), TODO: 13 auf „Secrets fehlen“, Prüfpunkt 32.
- Verifikation: `scripts/test-core-offline.sh` 77/77, `node --test
  js-tests/*.test.mjs` 20/20 grün. GitHub-Actions-Lauf 47160420196 (Commit
  2c9f746) grün; „Signatur prüfen“ zeigt `CN=Wegwerf-Schluessel CI` – die
  Release-signingConfig aus den Umgebungsvariablen greift also (nicht der
  Debug-Schlüssel). Release-Schritt mangels Secret korrekt übersprungen.

## 2026-12-04 21:09 – Frage: QR-Anmeldung über Mail/PC
Prompt: "könnte man das registrieren mit den QR Codes auch über den Umweg einer mail (oder anderer Weg teilen) erledigen die dann an einem PC dargestellt und von der entsprechenden APP gescannt wird?"

- Bewertung statt Code: Mail ist zu langsam (QR-Codes gelten nur Sekunden bis
  wenige Minuten und wechseln). Empfohlen: Bildschirm live auf PC/TV übertragen
  und dort scannen; Bildschirmfoto per schnellem Kanal nur als Notlösung.
  Den Telegram-QR (`tg://login?token=…`) direkt an die Telegram-App auf
  demselben Handy zu geben, ist laut Telegram-Doku nicht vorgesehen und
  nicht belegt → nicht umgesetzt.
- README (Anmeldung) ergänzt.

## 2026-12-05 01:20 – Bildschirmfoto teilen/speichern, QR-Code direkt öffnen
Prompt: "Baue das Screenshoten und sharen über andere Messenger oder dadeisystem ein" – Nachtrag: "Recherchiere weiter ob dir zusätzlich noch bessere oder einfacher zu bedienende Möglichkeiten einfallen"

- Menü „Bildschirmfoto / QR-Code“: nimmt den sichtbaren Dienst per
  `PixelCopy` auf (nicht `View.draw`: WhatsApp zeichnet den QR-Code in ein
  `<canvas>`, das bei hardwarebeschleunigter WebView sonst leer bleiben
  kann). Aufnahme vor dem Dialog, damit er nicht mit im Bild ist.
- Teilen über das Android-Teilen-Menü (Messenger, Mail, Quick Share):
  FileProvider, nur `cache/shared/` freigegeben, Bilder älter als 1 Stunde
  werden beim nächsten Teilen gelöscht (enthalten Chats/Anmeldecodes).
  Speichern: Android 10+ unter „Bilder/Ferdium“ (MediaStore, ohne
  Berechtigung), Android 8/9 im App-Bilderordner.
- Ergebnis der Recherche, umgesetzt: **QR-Code direkt öffnen**. Laut
  Discord-Hilfe führt das Scannen des Login-QR mit jeder Kamera-App in die
  Discord-App zur Bestätigung – der Code ist also ein Link. Die App sucht
  deshalb im Bildschirmfoto mit ZXing (core, Apache-2.0) nach einem QR-Code;
  ist er ein http(s)- oder App-Link, bietet sie „Direkt öffnen“ an (über
  `openExternal`, mit Schema-Prüfung). Kein zweiter Bildschirm nötig.
  Telegram (`tg://login?token=…`) wird ebenfalls angeboten; ob die
  Telegram-App das auf demselben Handy annimmt, ist laut Doku nicht
  vorgesehen und offen (Prüfpunkt 33b). WhatsApp-QR enthält nur
  Schlüsseldaten → bleibt bei Teilen/Bildschirm übertragen bzw. Code-Login.
- Geprüft und verworfen: QR aus der Galerie in der Ziel-App einlesen
  (WhatsApp/Telegram bieten das im Verknüpfen-Dialog nicht an, laut
  Telegram-Bugtracker nur als Wunsch); Microsoft Phone Link spiegelt den
  Bildschirm nicht auf allen Geräten → scrcpy/Smart View bleiben die
  verlässliche Live-Variante.
- `core/QrCodes.kt` (decode inkl. invertierter Codes, `actionFor`),
  `core/Screenshots.kt` (Dateiname, Aufräumregel), `app/ScreenshotHelper.kt`.
  ZXing 3.5.3 (SHA-1 gegen Maven Central geprüft); Offline-Testskript nimmt
  es aus dem Gradle-Cache oder `ZXING_JAR`.
- Tests: neu `QrCodesTest` (4), `ScreenshotsTest` (2) → 83 Kotlin-Tests.
- README (Anmeldung, Projektaufbau, Lizenz), TODO: Prüfpunkt 33.

- Verifikation: `scripts/test-core-offline.sh` 83/83, `node --test
  js-tests/*.test.mjs` 20/20 grün. GitHub-Actions-Läufe 47460371829 (Commit
  9edb874, Teilen/Speichern) und 47460731398 (Commit 9d852bc, QR-Erkennung
  inkl. ZXing im Release-Build mit R8) grün. Gerätetest offen (TODO 33).
