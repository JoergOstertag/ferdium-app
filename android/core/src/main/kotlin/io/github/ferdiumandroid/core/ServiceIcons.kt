package io.github.ferdiumandroid.core

import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

/** Woher das Tab-Icon eines Dienstes kommt (TODO 1). */
sealed class IconSource {
    /** Bild aus dem Netz: eigenes Icon vom Server (`iconUrl`) oder Favicon. PNG/JPG/ICO… */
    data class Remote(val url: String) : IconSource()

    /** `icon.svg` des installierten Rezepts. */
    data class Recipe(val recipeId: String) : IconSource()
}

/**
 * Auswahl und Zwischenspeicher der Dienst-Icons.
 *
 * Reihenfolge wie `Service.icon` in der Desktop-App:
 *  1. „Favicon verwenden“ (`useFavicon`) → Favicon-Dienst von Google, wie am Desktop
 *  2. eigenes Icon (`iconUrl`, am Desktop hochgeladen, vom Server ausgeliefert)
 *  3. sonst das Rezept-Icon `icon.svg`
 *
 * Plattformneutral: Entscheidung und Dateicache sind ohne Android testbar,
 * nur das Dekodieren (Bitmap/SVG) passiert in der App.
 */
object ServiceIcons {
    /** Dateiname des Rezept-Icons im Rezeptordner. */
    const val RECIPE_ICON = "icon.svg"

    /** Obergrenze je heruntergeladenem Icon – ein Tab-Icon braucht keine Megabytes. */
    const val MAX_BYTES = 512 * 1024

    /** Gleiche Adresse wie `getFaviconUrl` in `src/helpers/favicon-helpers.ts`. */
    fun faviconUrl(serviceUrl: String, size: Int = 128): String =
        "https://www.google.com/s2/favicons?sz=$size&domain_url=" + URLEncoder.encode(serviceUrl, "UTF-8")

    /**
     * Wählt die Icon-Quelle. [serviceUrl] ist die aufgelöste Dienst-Adresse
     * (für das Favicon); fehlt sie oder ist eine Adresse kein http(s), greift
     * die nächste Stufe – schlimmstenfalls das Rezept-Icon.
     */
    fun sourceFor(service: ServiceConfig, serviceUrl: String?): IconSource {
        if (service.useFavicon && serviceUrl != null && isHttp(serviceUrl)) return IconSource.Remote(faviconUrl(serviceUrl))
        service.iconUrl?.trim()?.takeIf { isHttp(it) }?.let { return IconSource.Remote(it) }
        return IconSource.Recipe(service.recipeId)
    }

    /** Nur absolute http(s)-Adressen werden geladen (kein `file:`, `content:`, `javascript:` …). */
    fun isHttp(url: String): Boolean = runCatching {
        val u = URI(url.trim())
        (u.scheme.equals("http", true) || u.scheme.equals("https", true)) && !u.host.isNullOrBlank()
    }.getOrDefault(false)

    /** Stabiler, dateisystemsicherer Cache-Name für eine Adresse (SHA-256, hex). */
    fun cacheName(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".img"

    /**
     * Erkennt gängige Bildformate an den ersten Bytes. Schützt davor, eine
     * HTML-Fehlerseite („200 OK“ eines Captive-Portals) als Icon zu cachen.
     */
    fun looksLikeImage(b: ByteArray): Boolean {
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        return (at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47) || // PNG
            (at(0) == 0xFF && at(1) == 0xD8) || // JPEG
            (at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46) || // GIF
            (at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 && at(8) == 0x57) || // RIFF…WEBP
            (at(0) == 0x00 && at(1) == 0x00 && at(2) == 0x01 && at(3) == 0x00) || // ICO
            (at(0) == 0x42 && at(1) == 0x4D) // BMP
    }
}

/**
 * Dateicache für Icons aus dem Netz (`<root>/<sha256>.img`).
 *
 * Einmal geladen, bleibt ein Icon, bis [clear] aufgerufen wird (z. B. bei
 * „Cache leeren“): Am Desktop hochgeladene Icons bekommen bei einer Änderung
 * eine neue ID und damit eine neue Adresse – ein Ablaufdatum ist unnötig.
 */
class IconCache(private val root: File, private val transport: HttpTransport) {

    /** Bereits gespeichertes Icon oder `null`. Kurz, kein Netz. */
    fun cached(url: String): ByteArray? =
        File(root, ServiceIcons.cacheName(url)).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }

    /**
     * Liefert das Icon aus dem Cache oder lädt es (blockiert, Netz!).
     * `null` bei Netzfehler, HTTP-Fehler, zu großer Datei oder Nicht-Bild.
     */
    fun load(url: String): ByteArray? {
        if (!ServiceIcons.isHttp(url)) return null
        cached(url)?.let { return it }
        val res = runCatching { transport.execute(HttpRequest("GET", url)) }.getOrNull() ?: return null
        val body = res.body.takeIf { res.ok && it.isNotEmpty() && it.size <= ServiceIcons.MAX_BYTES } ?: return null
        if (!ServiceIcons.looksLikeImage(body)) return null
        // Erst Temp-Datei, dann umbenennen → nie eine halbe Datei im Cache.
        runCatching {
            root.mkdirs()
            val target = File(root, ServiceIcons.cacheName(url))
            val tmp = File(root, target.name + ".tmp")
            tmp.writeBytes(body)
            if (!tmp.renameTo(target)) tmp.delete()
        }
        return body
    }

    /**
     * Löscht alle Icons, deren Adresse nicht mehr in [urls] vorkommt (z. B. nach
     * einem Sync, wenn am Desktop ein neues Icon hochgeladen wurde). Plattenarbeit!
     */
    fun retainOnly(urls: Collection<String>) {
        val keep = urls.mapTo(HashSet()) { ServiceIcons.cacheName(it) }
        root.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    fun clear() {
        root.deleteRecursively()
    }
}
