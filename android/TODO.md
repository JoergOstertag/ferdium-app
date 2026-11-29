# TODO

## Zuerst (vor dem Alltagseinsatz)
- [ ] Erster lokaler App-Build auf rechner-a: `./gradlew :app:assembleDebug` mit
      JDK 17. SDK laut `scripts/setup-dev-env.sh --check` vollständig, wenn
      `buildToolsVersion = "35.0.0"` gesetzt ist (Änderung der parallelen
      Sitzung, noch nicht eingecheckt); ohne sie fehlt build-tools 34.0.0.
- [ ] Ersten GitHub-Actions-Build prüfen; Android-Teil wurde ohne SDK erstellt
      und ist erst dort kompiliert.
- [ ] Auf echtem Gerät testen: WhatsApp, Telegram, Slack, Discord, Teams, Gmail
      (Login, Badges, Benachrichtigungen, Datei-Upload, Anrufe).
- [ ] Test, ob api.ferdium.org `X-Franz-Source: android` akzeptiert
      (sonst auf `desktop` umstellen).

## Funktionen
- [ ] Dienst-Icons (Server `iconUrl` / Rezept-`icon.svg`) in den Tabs.
- [ ] Reihenfolge per Drag & Drop; lokale Dienste optional zum Server hochladen
      (`POST /v1/service`).
- [ ] Arbeitsbereiche (Workspaces) vom Server übernehmen.
- [ ] Dark Mode: Systemeinstellung an `handleDarkMode` der Rezepte weitergeben
      bzw. algorithmisches Abdunkeln.
- [ ] `blob:`-Downloads über eine JS-Brücke (FileReader → Base64 → Datei).
- [ ] Nach Prozessneustart durch den Vordergrunddienst die WebViews ohne
      geöffnete Activity wieder starten.
- [ ] Pro Dienst „erst beim Öffnen laden“ (spart RAM bei vielen Diensten).
- [ ] App-Sperre (Biometrie), wie Ferdiums Passwortsperre.
- [ ] Token verschlüsselt ablegen (Android Keystore).

## Technik
- [ ] JS-Brücke auf `WebViewCompat.addWebMessageListener` mit Origin-Regeln
      umstellen, damit Werbe-iframes die Brücke nicht nutzen können
      (dann `readRecipeFile` asynchron).
- [ ] Instrumentierte Tests (Espresso) für Tabs und Dialoge.
- [ ] Rezept-Updates automatisch prüfen (`/v1/recipes/update` mit Versionen).
- [ ] Eigener Release-Keystore + F-Droid-Metadaten.
