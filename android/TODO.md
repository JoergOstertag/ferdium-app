# TODO

Nummern bleiben stehen: erledigte Punkte werden entfernt, ohne die Nummer neu
zu vergeben und ohne die übrigen Punkte umzunummerieren.

## Übersicht

2. Reihenfolge per Drag & Drop, lokale Dienste hochladen – nicht begonnen
3. Arbeitsbereiche (Workspaces) vom Server – nicht begonnen
6. WebViews nach Prozessneustart ohne Activity starten – nicht begonnen
8. App-Sperre (Biometrie) – nicht begonnen
9. Token verschlüsselt ablegen (Keystore) – nicht begonnen
10. JS-Brücke auf `addWebMessageListener` umstellen – nicht begonnen
11. Instrumentierte Tests (Espresso) – nicht begonnen
12. Rezept-Updates automatisch prüfen – nicht begonnen
13. Release-Keystore + F-Droid-Metadaten – Code fertig, Secrets fehlen (siehe 32)
14. Lint-Fehler `RestrictedApi` in `ServiceHost.kt:175` – Wirkung unbestätigt
15. Google-Anmeldung, falls in der WebView blockiert – wartet auf Prüfpunkt 19

## PRÜFLISTE – Übersicht

Handy (echtes Gerät):
16. Dienste im Alltag: Login, Badges, Benachrichtigungen, Upload, Anrufe
17. api.ferdium.org akzeptiert `X-Franz-Source: android`
18. Autofill eines Passwort-Managers in den Login-Formularen
19. Google-Anmeldung (Gmail, Kalender) in der WebView
20. Anmeldehinweise WhatsApp/Telegram sichtbar und zutreffend
25. Korrekturen aus dem Logik-Check vom 2026-11-30 auf dem Gerät
26. Rezept-Nachladen, Benachrichtigungsgruppen, abgelaufenes Token auf dem Gerät
27. blob:-Downloads (WhatsApp-Anhänge, Sprachnachrichten) auf dem Gerät
28. Dark Mode: Umschalten, Rezept-Design, algorithmisches Abdunkeln
29. Ruhezustand: Laden beim Öffnen, Einschlafen nach 5 Min., Login bleibt
30. Dienst-Icons in den Tabs (Rezept-SVG, eigenes Icon, Favicon)
31. Anmeldung bei gleichzeitig installierter Ziel-App
32. Signierschlüssel als GitHub-Secrets anlegen, Update-Installation prüfen
33. Bildschirmfoto / QR-Code: Direkt öffnen, Teilen, Speichern

## Funktionen

- [ ] 2. Reihenfolge per Drag & Drop; lokale Dienste optional zum Server
      hochladen (`POST /v1/service`).
- [ ] 3. Arbeitsbereiche (Workspaces) vom Server übernehmen.
- [ ] 6. Nach Prozessneustart durch den Vordergrunddienst die WebViews ohne
      geöffnete Activity wieder starten.
- [ ] 8. App-Sperre (Biometrie), wie Ferdiums Passwortsperre.
- [ ] 9. Token verschlüsselt ablegen (Android Keystore).

## Technik

- [ ] 10. JS-Brücke auf `WebViewCompat.addWebMessageListener` mit Origin-Regeln
      umstellen, damit Werbe-iframes die Brücke nicht nutzen können
      (dann `readRecipeFile` asynchron).
- [ ] 11. Instrumentierte Tests (Espresso) für Tabs und Dialoge.
- [ ] 12. Rezept-Updates automatisch prüfen (`/v1/recipes/update` mit Versionen).
- [ ] 13. Eigener Release-Keystore + F-Droid-Metadaten. Umgesetzt: Signatur aus
      Secrets, Wegwerf-Schlüssel ohne Secrets, Release `android-latest`,
      fastlane-Metadaten, fdroiddata-Vorlage. Offen: Secrets anlegen (32),
      F-Droid einreichen nach dem Gerätetest.
- [ ] 14. `./gradlew :app:lintDebug` meldet einen Fehler `RestrictedApi`:
      `WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST` in
      `app/src/main/java/io/github/ferdiumandroid/ServiceHost.kt:175` darf laut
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
- [ ] 25. Korrekturen aus dem Logik-Check vom 2026-11-30 auf dem Gerät prüfen:
      (a) Download auf Android 8/9 stürzt nicht ab, Datei landet unter
      `Android/data/io.github.ferdiumandroid/files/Download`;
      (b) Messenger (messenger.com) – Login-Weiterleitung zu facebook.com
      bleibt in der App; (c) Dienst entfernen, App beenden (Wischen aus der
      Übersicht), neu starten → erneut hinzufügen verlangt neue Anmeldung
      (altes Profil gelöscht); (d) Badges einiger Dienste stimmen weiterhin.
- [ ] 26. Änderungen vom 2026-12-01 auf dem Gerät prüfen:
      (a) zwei Nachrichten desselben Dienstes erscheinen gebündelt unter dem
      Dienstnamen, es klingelt nur einmal je Nachricht; (b) Token am Server
      ungültig machen (am Desktop abmelden bzw. Passwort ändern), App neu
      starten → einmal „Anmeldung abgelaufen“, beim nächsten Start nicht mehr;
      Menü → Ferdium-Konto zeigt den Login mit „Abmelden“, das die
      Server-Dienste entfernt; (c) Rezept mit `injectCSS` (z. B. Slack) läuft
      nach „Rezepte aktualisieren“ ohne Hänger.
- [ ] 27. blob:-Downloads auf dem Gerät: in WhatsApp Web ein Bild, ein PDF
      und eine Sprachnachricht herunterladen. Erwartet: Hinweis „Download
      wird vorbereitet“, danach „Gespeichert …“ mit sinnvollem Dateinamen;
      Datei im Dateimanager unter „Download“ (Android 10+) bzw. über die
      Download-Benachrichtigung (Android 8/9). Datei über 25 MB → Hinweis
      „zu groß“. Offen ist, ob WhatsApp den Namen per `<a download>` liefert;
      sonst heißt die Datei `download.<endung>`.
- [ ] 28. Dark Mode auf dem Gerät: (a) System auf dunkel stellen, während die
      App läuft → Toolbar wird dunkel, Dienste schalten um, ohne neu zu laden
      (Login bleibt, Chat-Position bleibt); (b) Dienst mit eigenem
      Dark-Mode-Rezept (Handler oder `darkmode.css`, z. B. Telegram, Discord,
      Slack) sieht aus wie am Desktop und wird nicht doppelt abgedunkelt;
      (c) Dienst ohne Rezept-Design wird algorithmisch abgedunkelt (nur mit
      aktueller System-WebView / Android 13+); (d) Langdruck → „Dunkles Design
      für diesen Dienst aus“ wirkt sofort; (e) offen: ob die WebView nach dem
      Neuaufbau der Activity `prefers-color-scheme` mitwechselt, oder erst
      nach Neuladen.
- [ ] 29. Ruhezustand auf dem Gerät: (a) Langdruck → „Ruhezustand an“, App
      beenden und neu starten → Tab zeigt 💤, Dienst lädt erst beim Antippen,
      Login bleibt erhalten; (b) anderen Tab öffnen, 5–6 Min. warten → Tab
      zeigt 💤, Zähler verschwindet; (c) „Jetzt schlafen legen“ beim gerade
      angezeigten Dienst wechselt auf einen anderen Tab; (d) Speicherbedarf
      mit/ohne Ruhezustand bei vielen Diensten vergleichen
      (Einstellungen → Apps → Ferdium → Speicher).
- [ ] 30. Dienst-Icons auf dem Gerät: (a) Tabs zeigen links das Rezept-Icon
      in Originalfarben, scharf (keine Pixel); (b) am Desktop ein eigenes Icon
      hochladen, in der App „Mit Server abgleichen“ → neues Icon erscheint;
      (c) am Desktop „Favicon verwenden“ → Favicon erscheint; (d) schlafende
      Dienste zeigen ein blasses Icon, nach dem Aufwecken wieder kräftig;
      (e) Flugmodus, App neu starten → Icons kommen aus dem Cache;
      (f) viele Dienste: Tab-Leiste bleibt bedienbar (Breite mit Icon + Name).
- [ ] 31. Anmeldung mit installierter Ziel-App (2026-12-03): (a) WhatsApp
      hinzufügen, „Mit Telefonnummer verknüpfen“, Hinweis „App öffnen“ →
      WhatsApp, Code eingeben, zurück: verknüpft? Benachrichtigung „aktiv“
      verschwindet nach 10 Min. (wenn Dauerbetrieb aus); (b) dasselbe im
      geteilten Bildschirm; (c) Teams und Slack bei installierter App
      anmelden: kein Sprung in die Ziel-App, stattdessen Hinweis „wollte eine
      andere App öffnen“; (d) bewusst angetippter `mailto:`/`tel:`-Link geht
      weiterhin raus; (e) Telegram: Code aus der Telegram-App, Anmeldung klappt.
- [ ] 32. Signierschlüssel (README → „Signierschlüssel einrichten“) als
      Secrets anlegen. Dann: (a) Build-Protokoll „Signatur prüfen“ zeigt
      den eigenen Schlüssel, Release `android-latest` erscheint; (b) APK von
      der festen Adresse auf dem Handy laden – EINMAL die alte Version
      deinstallieren; (c) nach dem nächsten Build erneut laden: installiert
      sich als Update, Anmeldungen bleiben.
- [ ] 33. Menü → Bildschirmfoto / QR-Code auf dem Gerät: (a) Discord-Login
      (Desktop-Ansicht) → „QR-Code erkannt“ → „Direkt öffnen
      (discord.com)“ öffnet die Discord-App mit der Login-Bestätigung?
      (b) Telegram Web, „Log in by QR Code“ → „Direkt öffnen (tg:)“: nimmt
      die Telegram-App den Link an? (laut Doku nicht vorgesehen – Ergebnis
      notieren); (c) WhatsApp-QR: wird erkannt, aber ohne „Direkt öffnen“;
      „Teilen“ an Telegram/Signal am PC, dort mit WhatsApp scannen – reicht
      die Zeit? (d) QR-Code im Bild sichtbar (nicht schwarz, PixelCopy);
      (e) „In Bilder speichern“ → Galerie, Ordner Ferdium.
