package io.github.ferdiumandroid.core

/** Ungelesen-Zähler eines Dienstes (direkt = an mich, indirekt = z. B. Kanal). */
data class Badge(val direct: Int = 0, val indirect: Int = 0)

object Badges {
    /** Kennzeichen schlafender Dienste in der Tab-Beschriftung. */
    const val SLEEP_MARK = "\uD83D\uDCA4"

    /**
     * Wie `safeParseInt` in ferdium-app: alles, was keine Zahl ist, wird 0;
     * negative Werte werden auf 0 gekappt. Eingaben kommen aus Webseiten-JS
     * und sind daher nicht vertrauenswürdig.
     */
    fun safeParseInt(text: String?): Int {
        if (text == null) return 0
        val n = text.trim().toDoubleOrNull() ?: return 0
        if (n.isNaN() || n <= 0) return 0
        return if (n >= Int.MAX_VALUE) Int.MAX_VALUE else n.toInt()
    }

    /** Summe der direkten Nachrichten aller sichtbaren, nicht stummgeschalteten Dienste. */
    fun totalDirect(services: List<ServiceConfig>, badges: Map<String, Badge>): Int =
        services.filter { it.isVisible && !it.isMuted && it.isBadgeEnabled }
            .sumOf { badges[it.id]?.direct ?: 0 }

    /**
     * Tab-Beschriftung: „Slack (3)“, „Slack •“ bei nur indirekten, sonst „Slack“.
     * Schlafende Dienste (siehe [Hibernation]) haben keinen Zähler: „Slack 💤“.
     */
    fun tabLabel(service: ServiceConfig, badge: Badge?, sleeping: Boolean = false): String {
        if (sleeping) return "${service.name} $SLEEP_MARK"
        if (badge == null || !service.isBadgeEnabled) return service.name
        return when {
            badge.direct > 0 -> "${service.name} (${if (badge.direct > 99) "99+" else badge.direct})"
            badge.indirect > 0 -> "${service.name} •"
            else -> service.name
        }
    }
}
