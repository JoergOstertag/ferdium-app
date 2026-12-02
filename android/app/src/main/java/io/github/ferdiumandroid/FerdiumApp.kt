package io.github.ferdiumandroid

import android.app.Application
import io.github.ferdiumandroid.core.Badge
import io.github.ferdiumandroid.core.Badges
import io.github.ferdiumandroid.core.Hibernation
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

    /** Tab-Icons der Dienste (TODO 1); 24 dp = Standardgröße eines Tab-Icons. */
    val icons: IconLoader by lazy {
        IconLoader(filesDir, recipes, transport, ioExecutor, (24 * resources.displayMetrics.density).toInt().coerceAtLeast(24))
    }

    /** Service-ID → laufende WebView samt Brücke. */
    val hosts = LinkedHashMap<String, ServiceHost>()

    /** Letzte gemeldete Ungelesen-Zähler je Service-ID. */
    val badges = HashMap<String, Badge>()

    /** Sichtbarer Dienst, solange die Activity im Vordergrund ist (sonst `null`). */
    var foregroundServiceId: String? = null

    /** Wird bei Badge-Änderungen aufgerufen (Activity aktualisiert Tabs). */
    var onBadgesChanged: (() -> Unit)? = null

    /** Dienste im Ruhezustand: Tab sichtbar, aber keine WebView (siehe [Hibernation]). */
    val sleeping = HashSet<String>()

    /** Wann ein Dienst zuletzt angezeigt bzw. geladen wurde (`SystemClock.elapsedRealtime`). */
    private val lastActive = HashMap<String, Long>()

    /** Wird aufgerufen, wenn ein Dienst eingeschlafen ist (Activity baut die Tabs neu). */
    var onHostsChanged: (() -> Unit)? = null

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Prüft regelmäßig, ob Dienste mit Ruhezustand schlafen gelegt werden sollen. */
    private val hibernationCheck = object : Runnable {
        override fun run() {
            checkHibernation()
            mainHandler.postDelayed(this, Hibernation.CHECK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        recipes = RecipeRepository(this, settings, transport)
        Notifications.createChannels(this)
        if (settings.keepAlive) KeepAliveService.start(this)
        mainHandler.postDelayed(hibernationCheck, Hibernation.CHECK_INTERVAL_MS)
    }

    /** Dienst gerade angezeigt bzw. geladen → Ruhezustands-Uhr neu starten. */
    fun markActive(serviceId: String) {
        lastActive[serviceId] = android.os.SystemClock.elapsedRealtime()
    }

    /**
     * Legt einen Dienst schlafen: WebView zerstören, Zähler verwerfen, Tab bleibt.
     * Die Sitzung (Cookies, Login) liegt im WebView-Profil und bleibt erhalten.
     * @return `false`, wenn der Dienst ohnehin keine WebView hatte.
     */
    fun sleepService(serviceId: String): Boolean {
        val host = hosts.remove(serviceId) ?: return false
        host.destroy()
        badges.remove(serviceId)
        lastActive.remove(serviceId)
        sleeping += serviceId
        onHostsChanged?.invoke()
        if (settings.keepAlive) KeepAliveService.update(this, totalUnread())
        return true
    }

    /**
     * Dienste mit Ruhezustand, die [Hibernation.TIMEOUT_MS] lang nicht angezeigt
     * wurden, schlafen legen. Der zuletzt geöffnete Dienst bleibt immer wach –
     * auch wenn die App im Hintergrund ist.
     */
    fun checkHibernation() {
        val now = android.os.SystemClock.elapsedRealtime()
        val current = settings.lastServiceId
        hosts.values
            .filter { Hibernation.dueForSleep(it.service, it.service.id == current, lastActive[it.service.id], now) }
            .map { it.service.id }
            .forEach { sleepService(it) }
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
