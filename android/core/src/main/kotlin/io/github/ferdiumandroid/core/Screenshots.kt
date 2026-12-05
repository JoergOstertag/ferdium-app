package io.github.ferdiumandroid.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Bildschirmfoto eines Dienstes zum Teilen oder Speichern – vor allem, um einen
 * QR-Code (WhatsApp, Discord …) über einen anderen Messenger oder als Datei an
 * einen PC zu geben und dort mit der Ziel-App auf demselben Handy zu scannen.
 *
 * Plattformneutral: Dateiname und Aufräumregel; Aufnahme (PixelCopy),
 * Speichern (MediaStore) und Teilen (FileProvider) macht die App.
 */
object Screenshots {
    /** Unterordner in „Bilder“ (Android 10+) bzw. im App-Bilderordner. */
    const val FOLDER = "Ferdium"

    /**
     * Geteilte Bilder liegen im App-Cache, damit die Ziel-App sie per
     * content://-Adresse lesen kann. Sie enthalten Chat-Inhalte bzw. einen
     * Anmeldecode → nach dieser Zeit beim nächsten Teilen löschen. Eine Stunde
     * reicht jeder Ziel-App zum Lesen.
     */
    const val SHARE_MAX_AGE_MS: Long = 60 * 60 * 1000

    private val UNSAFE = Regex("[^\\p{L}\\p{N}_-]+")

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

    /** `Ferdium_<Dienst>_2026-12-05_14-03-07.png`, Dienstname dateisystemsicher. */
    fun fileName(serviceName: String, epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        // Nur Buchstaben/Ziffern/_/- (auch Umlaute); alles andere wird zu „_“.
        val name = serviceName.replace(UNSAFE, "_").trim('_').take(40).trimEnd('_').ifEmpty { "Dienst" }
        return "Ferdium_${name}_${STAMP.format(Instant.ofEpochMilli(epochMs).atZone(zone))}.png"
    }

    /** Welche der Dateien ([name] → Änderungszeit) sind alt genug zum Löschen? */
    fun stale(files: Map<String, Long>, nowMs: Long, maxAgeMs: Long = SHARE_MAX_AGE_MS): List<String> =
        files.filter { (_, modified) -> nowMs - modified > maxAgeMs }.keys.sorted()
}
