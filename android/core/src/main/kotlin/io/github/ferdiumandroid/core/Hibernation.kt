package io.github.ferdiumandroid.core

/**
 * Ruhezustand von Diensten (TODO 7) – wie „Hibernation“ in ferdium-app:
 * Ein schlafender Dienst hat keine WebView (spart RAM und Akku), sein Tab
 * bleibt sichtbar; Antippen weckt ihn. Er meldet in der Zeit keine Badges und
 * keine Benachrichtigungen.
 *
 * Regeln:
 *  - Dienste mit Ruhezustand werden beim Start nicht geladen, erst beim Öffnen
 *    (der zuletzt geöffnete Dienst wird sofort geladen).
 *  - Ein Dienst mit Ruhezustand, der [TIMEOUT_MS] lang nicht im Vordergrund war,
 *    wird schlafen gelegt (Desktop-Standard `hibernationStrategy: '300'` Sekunden).
 *  - Der angezeigte Dienst schläft nie automatisch.
 */
object Hibernation {

    /** Wie `hibernationStrategy` in ferdium-app `src/config.ts` (300 s). */
    const val TIMEOUT_MS: Long = 5 * 60 * 1000L

    /** Wie oft die App prüft, ob ein Dienst schlafen soll. */
    const val CHECK_INTERVAL_MS: Long = 60 * 1000L

    /** Geräte-Einstellung, sonst der Wert vom Server bzw. aus der lokalen Anlage. */
    fun isEnabled(service: ServiceConfig): Boolean = service.hibernateOnDevice ?: service.isHibernationEnabled

    /**
     * Soll für [service] beim Abgleich gleich eine WebView entstehen?
     * Nein, wenn er schläft; sonst ja, außer er hat Ruhezustand und wird gerade
     * nicht angezeigt (dann erst beim Öffnen).
     */
    fun loadNow(service: ServiceConfig, isCurrent: Boolean, isSleeping: Boolean): Boolean = when {
        isCurrent -> true
        isSleeping -> false
        else -> !isEnabled(service)
    }

    /**
     * Ist [service] fällig zum Schlafenlegen? [lastActiveMs] = Zeitpunkt, an dem
     * er zuletzt angezeigt bzw. geladen wurde (`null` = unbekannt → nicht anfassen).
     */
    fun dueForSleep(
        service: ServiceConfig,
        isCurrent: Boolean,
        lastActiveMs: Long?,
        nowMs: Long,
        timeoutMs: Long = TIMEOUT_MS,
    ): Boolean = isEnabled(service) && !isCurrent && lastActiveMs != null && nowMs - lastActiveMs >= timeoutMs

    /** Neuer Gerätewert beim Umschalten im Menü: Gegenteil des wirksamen Werts. */
    fun toggled(service: ServiceConfig): ServiceConfig = service.copy(hibernateOnDevice = !isEnabled(service))
}
