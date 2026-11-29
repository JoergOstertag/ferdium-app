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
- Verifikation auf rechner-b (Linux): `node --test js-tests/shim.test.mjs` 11/11
  grün; `./gradlew :core:test` mit JDK 17 30/30 grün; `codespell .` meldet unter
  `android/` nichts mehr. NICHT geprüft: `:app:assembleDebug` (kein Android-SDK
  auf rechner-b, der Android-Teil ist damit weiter unkompiliert), ESLint/Biome der
  Desktop-App (kein `node_modules`), Windows/Cygwin.
