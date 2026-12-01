package io.github.ferdiumandroid.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * Hilfen für Downloads, die nicht über den DownloadManager gehen können:
 * `blob:`- und `data:`-URLs existieren nur im Speicher der Webseite (z. B.
 * Anhänge in WhatsApp Web). Die App liest sie deshalb per JavaScript in der
 * Seite aus (`fetch` → `FileReader` → Base64) und reicht sie über die Brücke
 * an die native Seite, die sie speichert (TODO 5).
 *
 * Plattformneutral, damit Dateinamen-Logik und Skript ohne Android testbar sind.
 */
object Downloads {

    /** Obergrenze je Datei. Base64 über die Brücke kostet etwa das 2,7-Fache an Speicher. */
    const val MAX_BYTES: Long = 25L * 1024 * 1024

    /** Häufige MIME-Typen → Endung, falls der Name keine hat. */
    private val EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "application/json" to "json",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "audio/mpeg" to "mp3",
        "audio/ogg" to "ogg",
        "audio/mp4" to "m4a",
        "audio/webm" to "weba",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "text/plain" to "txt",
        "text/csv" to "csv",
        "text/html" to "html",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "video/quicktime" to "mov",
    )

    /** In Dateinamen unzulässig (Android/FAT/Windows-kompatibel) oder Pfadtrenner. */
    private val FORBIDDEN = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** Endung zu einem MIME-Typ (Parameter wie `; codecs=opus` werden ignoriert) oder `null`. */
    fun extensionFor(mime: String?): String? =
        mime?.substringBefore(';')?.trim()?.lowercase()?.let { EXTENSIONS[it] }

    /**
     * Macht aus einem von der Webseite gelieferten Namen einen sicheren Dateinamen:
     * nur der letzte Pfadteil, keine Steuer-/Sonderzeichen, keine führenden Punkte
     * (versteckte Dateien, `..`), höchstens [maxLength] Zeichen bei erhaltener
     * Endung. Fehlt eine Endung, wird sie aus [mime] ergänzt; leer → `download`.
     */
    fun sanitizeFileName(name: String?, mime: String?, maxLength: Int = 120): String {
        var n = (name ?: "").replace('\\', '/').substringAfterLast('/')
        n = n.replace(FORBIDDEN, "_").trim().trimStart('.').trim()
        if (n.isEmpty()) n = "download"
        if (!n.contains('.')) extensionFor(mime)?.let { n = "$n.$it" }
        if (n.length > maxLength) {
            val ext = n.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 10 }
            n = if (ext != null) n.dropLast(ext.length + 1).take(maxLength - ext.length - 1) + "." + ext else n.take(maxLength)
        }
        return n
    }

    /**
     * Freier Name nach dem Muster `name (1).ext`, `name (2).ext` … – für Android 8/9,
     * wo die App selbst in ihren Ordner schreibt (MediaStore nummeriert ab Android 10 selbst).
     */
    fun uniqueName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        for (i in 1..9999) {
            val candidate = "$stem ($i)$ext"
            if (!exists(candidate)) return candidate
        }
        return "$stem (${System.currentTimeMillis()})$ext"
    }

    /** Nur blob:/data:-URLs gehen über das Skript; http(s) bleibt beim DownloadManager. */
    fun needsInPageFetch(url: String): Boolean {
        val u = url.trimStart().lowercase()
        return u.startsWith("blob:") || u.startsWith("data:")
    }

    /**
     * JavaScript, das [url] in der Seite ausliest und das Ergebnis an
     * `window[bridge].saveDownload(nonce, base64, mime, name, error)` gibt.
     *
     * Der Dateiname stammt – falls vorhanden – aus dem `download`-Attribut des
     * zuletzt angeklickten Links (vom Shim in `__ferdiumDownloadNames` gemerkt).
     * [nonce] ist ein Einmal-Token: Nur Antworten auf eine von der App
     * angestoßene Anfrage werden gespeichert. Alle Werte JSON-kodiert eingesetzt.
     */
    fun inPageFetchScript(url: String, nonce: String, bridgeName: String, maxBytes: Long = MAX_BYTES): String =
        template
            .replace("__BRIDGE__", JsonPrimitive(bridgeName).toString())
            .replace("__MAX__", maxBytes.toString())
            .replace("__NONCE__", JsonPrimitive(nonce).toString())
            // URL zuletzt: sie stammt von der Webseite und darf keine Platzhalter treffen.
            .replace("__URL__", JsonPrimitive(url).toString())

    private val template: String by lazy {
        Downloads::class.java.getResourceAsStream("/ferdium-download.js")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("ferdium-download.js fehlt im Klassenpfad")
    }
}
