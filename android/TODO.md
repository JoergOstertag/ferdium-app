# TODO

Nummern bleiben stehen: erledigte Punkte werden entfernt, ohne die Nummer neu
zu vergeben und ohne die übrigen Punkte umzunummerieren.

## Übersicht

1. Dienst-Icons in den Tabs – nicht begonnen
2. Reihenfolge per Drag & Drop, lokale Dienste hochladen – nicht begonnen
3. Arbeitsbereiche (Workspaces) vom Server – nicht begonnen
4. Dark Mode an die Rezepte weitergeben – nicht begonnen
5. `blob:`-Downloads – nicht begonnen
6. WebViews nach Prozessneustart ohne Activity starten – nicht begonnen
7. Dienste erst beim Öffnen laden – nicht begonnen
8. App-Sperre (Biometrie) – nicht begonnen
9. Token verschlüsselt ablegen (Keystore) – nicht begonnen
10. JS-Brücke auf `addWebMessageListener` umstellen – nicht begonnen
11. Instrumentierte Tests (Espresso) – nicht begonnen
12. Rezept-Updates automatisch prüfen – nicht begonnen
13. Release-Keystore + F-Droid-Metadaten – nicht begonnen
14. Lint-Fehler `RestrictedApi` in `ServiceHost.kt:120` – Wirkung unbestätigt
15. Google-Anmeldung, falls in der WebView blockiert – wartet auf Prüfpunkt 19

## PRÜFLISTE – Übersicht

Handy (echtes Gerät):
16. Dienste im Alltag: Login, Badges, Benachrichtigungen, Upload, Anrufe
17. api.ferdium.org akzeptiert `X-Franz-Source: android`
18. Autofill eines Passwort-Managers in den Login-Formularen
19. Google-Anmeldung (Gmail, Kalender) in der WebView
20. Anmeldehinweise WhatsApp/Telegram sichtbar und zutreffend

## Funktionen

- [ ] 1. Dienst-Icons (Server `iconUrl` / Rezept-`icon.svg`) in den Tabs.
- [ ] 2. Reihenfolge per Drag & Drop; lokale Dienste optional zum Server
      hochladen (`POST /v1/service`).
- [ ] 3. Arbeitsbereiche (Workspaces) vom Server übernehmen.
- [ ] 4. Dark Mode: Systemeinstellung an `handleDarkMode` der Rezepte
      weitergeben bzw. algorithmisches Abdunkeln.
- [ ] 5. `blob:`-Downloads über eine JS-Brücke (FileReader → Base64 → Datei).
- [ ] 6. Nach Prozessneustart durch den Vordergrunddienst die WebViews ohne
      geöffnete Activity wieder starten.
- [ ] 7. Pro Dienst „erst beim Öffnen laden“ (spart RAM bei vielen Diensten).
- [ ] 8. App-Sperre (Biometrie), wie Ferdiums Passwortsperre.
- [ ] 9. Token verschlüsselt ablegen (Android Keystore).

## Technik

- [ ] 10. JS-Brücke auf `WebViewCompat.addWebMessageListener` mit Origin-Regeln
      umstellen, damit Werbe-iframes die Brücke nicht nutzen können
      (dann `readRecipeFile` asynchron).
- [ ] 11. Instrumentierte Tests (Espresso) für Tabs und Dialoge.
- [ ] 12. Rezept-Updates automatisch prüfen (`/v1/recipes/update` mit Versionen).
- [ ] 13. Eigener Release-Keystore + F-Droid-Metadaten.
- [ ] 14. `./gradlew :app:lintDebug` meldet einen Fehler `RestrictedApi`:
      `WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST` in
      `app/src/main/java/io/github/ferdiumandroid/ServiceHost.kt:120` darf laut
      androidx.webkit 1.12.1 nur innerhalb der Bibliothek benutzt werden. Der
      Build läuft (`abortOnError = false`). Unbestätigt: ob der Aufruf zur
      Laufzeit wirkt oder in einer späteren webkit-Version wegfällt. Ansatz:
      Release-Notes von androidx.webkit prüfen; webkit-Version heben, wo die
      API öffentlich ist, sonst den Aufruf entfernen (dann sehen Dienste
      wieder den Header `X-Requested-With: io.github.ferdiumandroid`).
- [ ] 15. Google-Anmeldung, falls Prüfpunkt 19 „Dieser Browser ist nicht
      sicher“ ergibt. Ein Custom Tab teilt seine Cookies nicht mit der WebView,
      die Sitzung lässt sich also nicht einfach übernehmen. Wartet auf das
      Ergebnis von 19; vorher keine Arbeit.

## PRÜFLISTE

### Handy (echtes Gerät)

- [ ] 16. Auf echtem Gerät testen: WhatsApp, Telegram, Slack, Discord, Teams,
      Gmail (Login, Badges, Benachrichtigungen, Datei-Upload, Anrufe).
      Installation selbst geklappt am 2026-11-29 (über den Dateimanager).
- [ ] 17. Test, ob api.ferdium.org `X-Franz-Source: android` akzeptiert
      (sonst in `FerdiumApi.baseHeaders()` auf `desktop` umstellen).
- [ ] 18. Autofill: In ein Login-Formular (z. B. Slack, Discord) tippen – bietet
      der Passwort-Manager des Handys (Google, Bitwarden …) Zugangsdaten an?
      Die WebView unterstützt das Autofill-Framework ab Android 8; die App
      schaltet es nirgends ab (`grep -ri autofill app/src` leer).
- [ ] 19. Gmail oder Google Kalender hinzufügen und anmelden, einmal mit und
      einmal ohne Desktop-Ansicht. Ergebnis (geht / „Browser nicht sicher“)
      entscheidet Punkt 15.
- [ ] 20. WhatsApp und Telegram hinzufügen: erscheint der Anmeldehinweis im
      Dialog, und führt der beschriebene Weg (WhatsApp „Mit Telefonnummer
      verknüpfen“, Telegram Code per App) zur Anmeldung?
