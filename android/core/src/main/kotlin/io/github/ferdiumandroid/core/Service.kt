package io.github.ferdiumandroid.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Woher ein Dienst stammt. */
enum class ServiceOrigin {
    /** Nur auf diesem Gerät angelegt. */
    LOCAL,

    /** Vom Ferdium-Server synchronisiert (am Desktop verwaltet). */
    SERVER,
}

/**
 * Ein konfigurierter Dienst (= ein Tab), entspricht `Service` in ferdium-app.
 *
 * Die Felder [useDesktopUserAgent] und [hiddenOnDevice] sind reine
 * Geräte-Einstellungen; sie werden beim Server-Sync beibehalten
 * (siehe [ServiceMerge]).
 */
data class ServiceConfig(
    val id: String,
    val recipeId: String,
    val name: String,
    val team: String? = null,
    val customUrl: String? = null,
    val isEnabled: Boolean = true,
    val isMuted: Boolean = false,
    val isNotificationEnabled: Boolean = true,
    val isBadgeEnabled: Boolean = true,
    val order: Int = 0,
    val origin: ServiceOrigin = ServiceOrigin.LOCAL,
    val useDesktopUserAgent: Boolean = true,
    val hiddenOnDevice: Boolean = false,
    /** Benachrichtigungen nur auf diesem Gerät abschalten (Server-Wert bleibt unberührt). */
    val notificationsOnDevice: Boolean = true,
    /** Dunkles Design auf diesem Gerät: folgt dem System-Nachtmodus, wenn `true` (siehe [DarkMode]). */
    val darkModeOnDevice: Boolean = true,
    /** Ruhezustand laut Server bzw. lokaler Anlage (Ferdium `isHibernationEnabled`). */
    val isHibernationEnabled: Boolean = false,
    /** Abweichende Geräte-Einstellung zum Ruhezustand; `null` = [isHibernationEnabled] folgen. */
    val hibernateOnDevice: Boolean? = null,
    /** Eigenes Icon (am Desktop hochgeladen), vom Server als absolute Adresse geliefert. */
    val iconUrl: String? = null,
    /** Favicon der Seite statt Rezept-Icon verwenden (Desktop-Einstellung `useFavicon`). */
    val useFavicon: Boolean = false,
) {
    /** Soll der Dienst auf diesem Gerät überhaupt geladen werden? */
    val isVisible: Boolean get() = isEnabled && !hiddenOnDevice

    /** Sollen Nachrichten dieses Dienstes als Android-Benachrichtigung erscheinen? */
    val wantsNotifications: Boolean get() = isNotificationEnabled && notificationsOnDevice && !isMuted
}

/** (De-)Serialisierung von Dienstlisten. */
object ServiceJson {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Parst `GET /v1/me/services`. Der Server liefert ein Array; Einstellungen
     * wie `team`/`customUrl` liegen je nach Server-Version direkt im Objekt oder
     * unter `settings` – beides wird unterstützt.
     */
    fun parseServerList(text: String): List<ServiceConfig> =
        json.parseToJsonElement(text).asArrayOrEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val settings = o.obj("settings")
            fun s(key: String) = o.str(key) ?: settings?.str(key)
            val id = s("id") ?: return@mapNotNull null
            val recipeId = s("recipeId") ?: return@mapNotNull null
            ServiceConfig(
                id = id,
                recipeId = recipeId,
                name = s("name") ?: recipeId,
                team = s("team"),
                customUrl = s("customUrl"),
                isEnabled = o.bool("isEnabled", settings?.bool("isEnabled", true) ?: true),
                isMuted = o.bool("isMuted", settings?.bool("isMuted", false) ?: false),
                // Wie isEnabled/isMuted: Wert direkt im Objekt, sonst unter `settings`.
                isNotificationEnabled = o.bool("isNotificationEnabled", settings?.bool("isNotificationEnabled", true) ?: true),
                isBadgeEnabled = o.bool("isBadgeEnabled", settings?.bool("isBadgeEnabled", true) ?: true),
                isHibernationEnabled = o.bool("isHibernationEnabled", settings?.bool("isHibernationEnabled", false) ?: false),
                order = o.int("order", settings?.int("order", 0) ?: 0),
                origin = ServiceOrigin.SERVER,
                iconUrl = s("iconUrl")?.takeIf { it.isNotBlank() },
                useFavicon = o.bool("useFavicon", settings?.bool("useFavicon", false) ?: false),
            )
        }

    /** Speichert die komplette Liste (lokal + Server-Kopie) als JSON. */
    fun toJson(services: List<ServiceConfig>): String = buildJsonArray {
        services.forEach { s ->
            add(buildJsonObject {
                put("id", s.id)
                put("recipeId", s.recipeId)
                put("name", s.name)
                s.team?.let { put("team", it) }
                s.customUrl?.let { put("customUrl", it) }
                put("isEnabled", s.isEnabled)
                put("isMuted", s.isMuted)
                put("isNotificationEnabled", s.isNotificationEnabled)
                put("isBadgeEnabled", s.isBadgeEnabled)
                put("order", s.order)
                put("origin", s.origin.name)
                put("useDesktopUserAgent", s.useDesktopUserAgent)
                put("hiddenOnDevice", s.hiddenOnDevice)
                put("notificationsOnDevice", s.notificationsOnDevice)
                put("darkModeOnDevice", s.darkModeOnDevice)
                put("isHibernationEnabled", s.isHibernationEnabled)
                s.hibernateOnDevice?.let { put("hibernateOnDevice", it) }
                s.iconUrl?.let { put("iconUrl", it) }
                put("useFavicon", s.useFavicon)
            })
        }
    }.toString()

    /** Gegenstück zu [toJson]; defekte Einträge werden ignoriert statt alles zu verwerfen. */
    fun fromJson(text: String): List<ServiceConfig> =
        json.parseToJsonElement(text).asArrayOrEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val recipeId = o.str("recipeId") ?: return@mapNotNull null
            ServiceConfig(
                id = id,
                recipeId = recipeId,
                name = o.str("name") ?: recipeId,
                team = o.str("team"),
                customUrl = o.str("customUrl"),
                isEnabled = o.bool("isEnabled", true),
                isMuted = o.bool("isMuted", false),
                isNotificationEnabled = o.bool("isNotificationEnabled", true),
                isBadgeEnabled = o.bool("isBadgeEnabled", true),
                order = o.int("order", 0),
                origin = runCatching { ServiceOrigin.valueOf(o.str("origin") ?: "LOCAL") }
                    .getOrDefault(ServiceOrigin.LOCAL),
                useDesktopUserAgent = o.bool("useDesktopUserAgent", true),
                hiddenOnDevice = o.bool("hiddenOnDevice", false),
                notificationsOnDevice = o.bool("notificationsOnDevice", true),
                darkModeOnDevice = o.bool("darkModeOnDevice", true),
                isHibernationEnabled = o.bool("isHibernationEnabled", false),
                hibernateOnDevice = if (o.containsKey("hibernateOnDevice")) o.bool("hibernateOnDevice", false) else null,
                iconUrl = o.str("iconUrl"),
                useFavicon = o.bool("useFavicon", false),
            )
        }
}

/**
 * Zusammenführung von lokalen und Server-Diensten („Beides“-Modus).
 */
object ServiceMerge {

    /**
     * Ersetzt alle bisherigen Server-Dienste durch [fresh], behält lokale Dienste.
     * Geräte-Einstellungen (Desktop-Ansicht, Ausblenden, Benachrichtigungen, Dark Mode)
     * bereits bekannter Server-Dienste (gleiche ID) bleiben
     * erhalten, damit ein Sync z. B. „auf diesem Gerät ausblenden“ nicht zurücksetzt.
     */
    fun mergeServerServices(current: List<ServiceConfig>, fresh: List<ServiceConfig>): List<ServiceConfig> {
        val previous = current.filter { it.origin == ServiceOrigin.SERVER }.associateBy { it.id }
        val local = current.filter { it.origin == ServiceOrigin.LOCAL }
        val server = fresh.map { s ->
            val old = previous[s.id]
            s.copy(
                origin = ServiceOrigin.SERVER,
                useDesktopUserAgent = old?.useDesktopUserAgent ?: s.useDesktopUserAgent,
                hiddenOnDevice = old?.hiddenOnDevice ?: false,
                notificationsOnDevice = old?.notificationsOnDevice ?: true,
                darkModeOnDevice = old?.darkModeOnDevice ?: true,
                hibernateOnDevice = old?.hibernateOnDevice,
            )
        }
        return sortForDisplay(server + local)
    }

    /** Entfernt alle Server-Dienste (z. B. nach dem Abmelden). */
    fun dropServerServices(current: List<ServiceConfig>): List<ServiceConfig> =
        current.filter { it.origin == ServiceOrigin.LOCAL }

    /**
     * Anzeigereihenfolge: Server-Reihenfolge (`order`) zuerst, lokale Dienste
     * dahinter; bei Gleichstand stabil nach Name.
     */
    fun sortForDisplay(list: List<ServiceConfig>): List<ServiceConfig> =
        list.sortedWith(compareBy<ServiceConfig>({ if (it.origin == ServiceOrigin.SERVER) 0 else 1 }, { it.order }, { it.name.lowercase() }))

    /** Nächste freie `order` für einen neuen lokalen Dienst. */
    fun nextLocalOrder(list: List<ServiceConfig>): Int =
        (list.filter { it.origin == ServiceOrigin.LOCAL }.maxOfOrNull { it.order } ?: -1) + 1
}
