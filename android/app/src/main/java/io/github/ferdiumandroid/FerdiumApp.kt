package io.github.ferdiumandroid

import android.app.Application
import io.github.ferdiumandroid.core.Badge
import io.github.ferdiumandroid.core.Badges
import io.github.ferdiumandroid.core.UrlConnectionTransport

/**
 * Anwendungsweiter Zustand.
 *
 * Die WebViews ([hosts]) hängen bewusst an der Application und nicht an der
 * Activity: Wird die Activity zerstört (Zurück-Taste, Drehen, Speicher),
 * laufen die Messenger-Sitzungen weiter und empfangen Nachrichten – genau wie
 * Ferdium am Desktop im Hintergrund. Zugriff nur aus dem Main-Thread.
 */
class FerdiumApp : Application() {

    lateinit var settings: SettingsStore
        private set
    lateinit var recipes: RecipeRepository
        private set

    val transport = UrlConnectionTransport()

    /** Für Plattenarbeit, die weder Main- noch Brücken-Thread blockieren darf (Downloads speichern). */
    val ioExecutor: java.util.concurrent.ExecutorService =
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "ferdium-io").apply { isDaemon = true } }

    /** Service-ID → laufende WebView samt Brücke. */
    val hosts = LinkedHashMap<String, ServiceHost>()

    /** Letzte gemeldete Ungelesen-Zähler je Service-ID. */
    val badges = HashMap<String, Badge>()

    /** Sichtbarer Dienst, solange die Activity im Vordergrund ist (sonst `null`). */
    var foregroundServiceId: String? = null

    /** Wird bei Badge-Änderungen aufgerufen (Activity aktualisiert Tabs). */
    var onBadgesChanged: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        recipes = RecipeRepository(this, settings, transport)
        Notifications.createChannels(this)
        if (settings.keepAlive) KeepAliveService.start(this)
    }

    /**
     * Ist das System im Nachtmodus? Bewusst über die System-Ressourcen: Die der
     * Application werden beim Umschalten nicht in jedem Fall vor dem Neuaufbau
     * der Activity aktualisiert, die App selbst legt keinen eigenen Modus fest.
     */
    fun isSystemNightMode(): Boolean =
        (android.content.res.Resources.getSystem().configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** Von [ServiceHost] aufgerufen, wenn ein Rezept einen neuen Zähler meldet. */
    fun updateBadge(serviceId: String, badge: Badge) {
        if (badges[serviceId] == badge) return
        badges[serviceId] = badge
        onBadgesChanged?.invoke()
        if (settings.keepAlive) KeepAliveService.update(this, totalUnread())
    }

    fun totalUnread(): Int = Badges.totalDirect(hosts.values.map { it.service }, badges)

    companion object {
        lateinit var instance: FerdiumApp
            private set
    }
}
