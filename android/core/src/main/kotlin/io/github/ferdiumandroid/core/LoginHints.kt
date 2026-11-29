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
