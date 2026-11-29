package io.github.ferdiumandroid.core

import java.net.URI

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
     * @return `true` → extern öffnen; `false` → in der WebView bleiben.
     */
    fun shouldOpenExternally(serviceUrl: String, targetUrl: String): Boolean {
        val target = runCatching { URI(targetUrl) }.getOrNull() ?: return true
        val scheme = target.scheme?.lowercase() ?: return true
        // Nicht-Web-Schemata (mailto:, tel:, intent:, …) immer an Android übergeben.
        if (scheme != "http" && scheme != "https") return scheme != "about" && scheme != "blob" && scheme != "data"
        val targetHost = target.host?.lowercase() ?: return true
        val serviceHost = runCatching { URI(serviceUrl).host?.lowercase() }.getOrNull() ?: return true

        if (registrableDomain(targetHost) == registrableDomain(serviceHost)) return false
        if (LOGIN_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) return false
        return true
    }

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
