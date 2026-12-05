package io.github.ferdiumandroid.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.net.URI

/** Was mit einem erkannten QR-Code möglich ist. */
sealed class QrAction {
    /**
     * Der Code ist ein Link. Auf demselben Handy direkt öffnen – z. B. führt
     * der Discord-Login-QR (`https://discord.com/ra/…`) laut Discord-Hilfe in
     * die Discord-App zur Bestätigung; ein zweiter Bildschirm entfällt.
     * [label] ist der Host bzw. das Schema zur Anzeige.
     */
    data class OpenLink(val url: String, val label: String) : QrAction()

    /** Kein Link (z. B. WhatsApp: verschlüsselte Schlüsseldaten) → nur per Kamera nutzbar. */
    data class Opaque(val text: String) : QrAction()
}

/**
 * QR-Erkennung im Bildschirmfoto eines Dienstes (mit ZXing, reines Java).
 * Plattformneutral: bekommt ARGB-Pixel, damit ohne Android testbar.
 */
object QrCodes {
    private val HINTS = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )

    /**
     * Sucht einen QR-Code in [argb] ([width]×[height], Zeilen hintereinander).
     * Versucht auch die invertierte Fassung (helle Module auf dunklem Grund,
     * wie bei manchen Dark-Mode-Seiten). Laufzeit: TRY_HARDER auf einem
     * Handy-Bildschirm grob 0,1–0,5 s → nicht im Main-Thread aufrufen.
     * @return Inhalt oder `null`, wenn keiner gefunden wurde.
     */
    fun decode(argb: IntArray, width: Int, height: Int): String? {
        require(argb.size >= width * height) { "Pixelpuffer zu klein" }
        val source = RGBLuminanceSource(width, height, argb)
        return tryDecode(source) ?: tryDecode(source.invert())
    }

    private fun tryDecode(source: LuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), HINTS).text
    } catch (e: ReaderException) {
        null // NotFound/Checksum/Format: kein lesbarer Code
    }

    /** Ordnet den Inhalt ein: öffnebarer Link oder nur Daten. */
    fun actionFor(payload: String): QrAction {
        val text = payload.trim()
        val uri = runCatching { URI(text) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        return when {
            scheme == null -> QrAction.Opaque(text)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank() -> QrAction.OpenLink(text, uri.host.lowercase())
            // App-Links wie tg://login?token=… – nur sichere Schemata (kein file:, javascript: …).
            scheme != "http" && scheme != "https" && LinkPolicy.isAllowedExternalUrl(text) -> QrAction.OpenLink(text, "$scheme:")
            else -> QrAction.Opaque(text)
        }
    }
}
