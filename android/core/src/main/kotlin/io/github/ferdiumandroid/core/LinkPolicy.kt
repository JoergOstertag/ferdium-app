package io.github.ferdiumandroid.core

import java.net.URI

/** Ergebnis von [LinkPolicy.decide]. */
enum class LinkAction {
    /** In der WebView des Dienstes bleiben. */
    STAY,

    /** An Android übergeben (Browser bzw. zuständige App). */
    EXTERNAL,

    /**
     * Die Seite will ohne Antippen eine andere App öffnen (`slack://`,
     * `msteams:`, `intent://` …) → nicht ausführen, nur nachfragen.
     */
    BLOCKED_APP_LINK,
}

/**
 * Entscheidet, ob ein angeklickter Link im Dienst bleibt oder im
 * System-Browser geöffnet wird – das Gegenstück zu Ferdiums Verhalten,
 * externe Links nicht im Dienst-Tab zu öffnen.
 */
object LinkPolicy {

    /** Anmelde-Domains, die innerhalb des Dienstes bleiben müssen (OAuth/SSO). */
    private val LOGIN_HOSTS = listOf(
        "accounts.google.com", "login.microsoftonline.com", "login.live.com",
        "appleid.apple.com", "id.atlassian.com",
    )

    /**
     * Schemata, die nie an andere Apps gereicht werden dürfen: `file:`/`content:`
     * würden lokale Dateien preisgeben (und `file://` in einem Intent löst ab
     * Android 7 eine `FileUriExposedException` aus → Absturz), `javascript:`/
     * `data:`/`blob:`/`about:` sind nur innerhalb der Seite sinnvoll.
     */
    private val NEVER_EXTERNAL = setOf("file", "content", "javascript", "data", "blob", "about")

    /**
     * @param isRedirect `true`, wenn die Navigation eine Server-Weiterleitung ist
     *   (kein Klick des Nutzers). Weiterleitungen auf http(s) bleiben in der
     *   WebView – sonst landen Login-Abläufe über Fremd-Domains (z. B.
     *   messenger.com → facebook.com) mitten im Ablauf im System-Browser.
     *   Ferdium am Desktop lässt Navigationen im Dienst ebenfalls zu.
     * @return `true` → extern öffnen; `false` → in der WebView bleiben.
     */
    fun shouldOpenExternally(serviceUrl: String, targetUrl: String, isRedirect: Boolean = false): Boolean {
        val target = runCatching { URI(targetUrl) }.getOrNull() ?: return true
        val scheme = target.scheme?.lowercase() ?: return true
        // Nicht-Web-Schemata (mailto:, tel:, intent:, …) an Android übergeben;
        // seiteninterne Schemata bleiben in der WebView.
        if (scheme != "http" && scheme != "https") return scheme !in IN_PAGE
        if (isRedirect) return false
        val targetHost = target.host?.lowercase() ?: return true
        val serviceHost = runCatching { URI(serviceUrl).host?.lowercase() }.getOrNull() ?: return true

        if (sameSite(targetHost, serviceHost)) return false
        if (LOGIN_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) return false
        return true
    }

    /** Schemata, die nur innerhalb der Seite Sinn ergeben und in der WebView bleiben. */
    private val IN_PAGE = setOf("about", "blob", "data", "javascript")

    /**
     * Wie [shouldOpenExternally], unterscheidet aber Links in andere Apps.
     *
     * Hintergrund (gleichzeitig installierte Ziel-App): Viele Dienste versuchen
     * beim Laden bzw. nach dem Login von selbst ihre App zu starten – Teams
     * (`msteams:`), Slack (`slack://` auf `/ssb/redirect`), Zoom, WhatsApp
     * (`intent://` in der Mobil-Ansicht). Am Desktop läuft das ins Leere; auf
     * dem Handy ist die App aber installiert, und man landet mitten in der
     * Anmeldung in der Ziel-App statt in diesem Tab. Deshalb gehen Nicht-Web-
     * Schemata nur bei einer Nutzergeste ([hasGesture]) hinaus, sonst
     * [LinkAction.BLOCKED_APP_LINK].
     */
    fun decide(serviceUrl: String, targetUrl: String, isRedirect: Boolean = false, hasGesture: Boolean = true): LinkAction {
        val scheme = runCatching { URI(targetUrl).scheme?.lowercase() }.getOrNull()
            ?: targetUrl.substringBefore(':', "").lowercase().takeIf { it.isNotEmpty() && ':' in targetUrl }
        if (scheme != null && scheme != "http" && scheme != "https") {
            if (scheme in IN_PAGE) return LinkAction.STAY
            return if (hasGesture && isAllowedExternalUrl(targetUrl)) LinkAction.EXTERNAL else LinkAction.BLOCKED_APP_LINK
        }
        return if (shouldOpenExternally(serviceUrl, targetUrl, isRedirect)) LinkAction.EXTERNAL else LinkAction.STAY
    }

    /**
     * Darf [url] per Intent an eine andere App gehen? Schützt [NEVER_EXTERNAL]-
     * Schemata, die eine Webseite über `Ferdium.openNewWindow`/`shell.openExternal`
     * sonst beliebig an die native Seite reichen könnte.
     */
    fun isAllowedExternalUrl(url: String): Boolean {
        val scheme = url.trim().substringBefore(':', "").lowercase()
        if (scheme.isEmpty() || !Regex("^[a-z][a-z0-9+.-]*$").matches(scheme)) return false
        return scheme !in NEVER_EXTERNAL
    }

    /**
     * Gleiche „Site“? IP-Adressen werden exakt verglichen – die Zwei-Label-
     * Regel aus [registrableDomain] würde sonst `10.0.1.10` und
     * `192.168.1.10` (beide „1.10“) als dieselbe Domain werten.
     */
    fun sameSite(a: String, b: String): Boolean {
        if (isIpLiteral(a) || isIpLiteral(b)) return a.trimEnd('.') == b.trimEnd('.')
        return registrableDomain(a) == registrableDomain(b)
    }

    /** IPv4 (`1.2.3.4`) oder IPv6 (`[::1]` bzw. `::1`, wie `URI.host` sie liefert). */
    fun isIpLiteral(host: String): Boolean =
        host.contains(':') || Regex("^\\d{1,3}(\\.\\d{1,3}){3}\\.?$").matches(host)

    /**
     * Vereinfachte „registrierbare Domain“ (letzte zwei Labels, bzw. drei bei
     * bekannten Second-Level-Suffixen wie `co.uk`). Für die Link-Entscheidung
     * genügt das; eine vollständige Public-Suffix-Liste wäre Overkill.
     */
    fun registrableDomain(host: String): String {
        val labels = host.trimEnd('.').split('.')
        if (labels.size <= 2) return host
        val lastTwo = labels.takeLast(2).joinToString(".")
        val twoLevelSuffixes = setOf("co.uk", "com.au", "co.jp", "com.br", "co.nz", "org.uk", "gv.at", "co.at")
        return if (lastTwo in twoLevelSuffixes) labels.takeLast(3).joinToString(".") else lastTwo
    }
}

/** User-Agent-Helfer. */
object UserAgents {
    /**
     * Baut aus dem mobilen WebView-UA einen Desktop-Chrome-UA mit gleicher
     * Chrome-Version. Viele Web-Messenger (z. B. WhatsApp Web) verweigern
     * mobile Browser und verweisen auf ihre App.
     */
    fun desktopFrom(defaultUa: String): String {
        val version = Regex("Chrome/(\\d+)").find(defaultUa)?.groupValues?.get(1) ?: "131"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$version.0.0.0 Safari/537.36"
    }
}
