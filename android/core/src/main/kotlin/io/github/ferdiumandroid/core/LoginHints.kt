package io.github.ferdiumandroid.core

/**
 * Hinweise zur Anmeldung, die beim Hinzufügen eines Dienstes angezeigt werden.
 *
 * Hintergrund: Die Sitzung der installierten Einzel-App (WhatsApp, Telegram …)
 * lässt sich nicht übernehmen – Android sperrt die Daten jeder App für alle
 * anderen. Auf demselben Handy kann man aber auch keinen QR-Code der eigenen
 * Anzeige scannen; die Dienste bieten dafür einen Code-Weg an, auf den der
 * Hinweis zeigt. Die App wählt anhand der Art den passenden Text.
 */
enum class LoginHint {
    /** WhatsApp Web: „Mit Telefonnummer verknüpfen“ statt QR-Code. */
    WHATSAPP_PHONE_LINK,

    /** Telegram Web: Anmeldung per Telefonnummer, Code kommt in der Telegram-App an. */
    TELEGRAM_PHONE_CODE,

    /** Google-Dienste blockieren eingebettete Ansichten teils („Browser nicht sicher“). */
    GOOGLE_EMBEDDED_LOGIN,
}

object LoginHints {
    /**
     * So lange hält die App nach dem Hinzufügen eines solchen Dienstes den
     * Vordergrunddienst, auch wenn „Im Hintergrund aktiv halten“ aus ist:
     * Während man in der Ziel-App den Code eingibt, liegt diese App im
     * Hintergrund, und Android friert Hintergrund-Apps nach wenigen Sekunden
     * ein (Cached-App-Freezer ab Android 12/14). WhatsApp Web muss die
     * Verknüpfung aber in genau diesem Moment abschließen.
     */
    const val LOGIN_KEEPALIVE_MS: Long = 10 * 60 * 1000

    /**
     * Paketnamen der Ziel-Apps, die zur Anmeldung geöffnet werden können
     * (nur Öffnen – lesen oder fernsteuern lässt Android nicht zu).
     */
    fun nativeApps(hint: LoginHint): List<String> = when (hint) {
        LoginHint.WHATSAPP_PHONE_LINK -> listOf("com.whatsapp", "com.whatsapp.w4b")
        LoginHint.TELEGRAM_PHONE_CODE -> listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram")
        LoginHint.GOOGLE_EMBEDDED_LOGIN -> emptyList()
    }

    /**
     * Braucht es den Vordergrunddienst noch? Dauerhaft eingeschaltet → ja;
     * sonst nur bis [untilMs] (vorübergehend für die Anmeldung).
     */
    fun keepAliveNeeded(permanent: Boolean, nowMs: Long, untilMs: Long): Boolean = permanent || nowMs < untilMs

    private val GOOGLE_IDS = setOf("gmail", "hangoutschat", "youtube", "youtube-music")

    fun forRecipe(recipeId: String): LoginHint? {
        val id = recipeId.lowercase()
        return when {
            id == "whatsapp" || id.startsWith("whatsapp-") -> LoginHint.WHATSAPP_PHONE_LINK
            id == "telegram" || id.startsWith("telegram-") -> LoginHint.TELEGRAM_PHONE_CODE
            id in GOOGLE_IDS || id.startsWith("google") -> LoginHint.GOOGLE_EMBEDDED_LOGIN
            else -> null
        }
    }
}
