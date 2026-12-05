package io.github.ferdiumandroid.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QrCodesTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    /** Bildschirm [w]×[h] mit Rauschen, darin ein QR-Code mit [text] an ([x],[y]). */
    private fun screen(text: String?, w: Int = 400, h: Int = 700, x: Int = 80, y: Int = 200): IntArray {
        val rnd = Random(1)
        // „Seite“ mit Text-ähnlichem Rauschen oben, damit der Finder suchen muss.
        val px = IntArray(w * h) { i -> if (i / w < 150 && rnd.nextInt(10) == 0) black else white }
        if (text != null) {
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 240, 240)
            for (row in 0 until m.height) for (col in 0 until m.width) {
                px[(y + row) * w + x + col] = if (m.get(col, row)) black else white
            }
        }
        return px
    }

    @Test
    fun findsQrCodeOnAScreen() {
        val url = "https://discord.com/ra/abcDEF123_-xyz"
        assertEquals(url, QrCodes.decode(screen(url), 400, 700))
    }

    @Test
    fun findsInvertedQrCode() {
        val text = "tg://login?token=AQIDBAUGBwgJ"
        // Ganze Seite invertiert (Dark Mode): helle Module auf dunklem Grund.
        val px = screen(text).map { if (it == black) white else black }.toIntArray()
        assertEquals(text, QrCodes.decode(px, 400, 700))
    }

    @Test
    fun returnsNullWithoutQrCode() {
        assertNull(QrCodes.decode(screen(null), 400, 700))
    }

    @Test
    fun classifiesPayloads() {
        assertEquals(
            QrAction.OpenLink("https://discord.com/ra/abc", "discord.com"),
            QrCodes.actionFor(" https://discord.com/ra/abc "),
        )
        assertEquals(QrAction.OpenLink("tg://login?token=AQID", "tg:"), QrCodes.actionFor("tg://login?token=AQID"))
        // WhatsApp-Login-QR: Kommagetrennte Schlüsseldaten, kein Link.
        assertTrue(QrCodes.actionFor("2@abc,def+/=,ghi=,jkl=") is QrAction.Opaque)
        // Gefährliche Schemata nie als Link anbieten.
        assertTrue(QrCodes.actionFor("javascript:alert(1)") is QrAction.Opaque)
        assertTrue(QrCodes.actionFor("file:///sdcard/x") is QrAction.Opaque)
        assertTrue(QrCodes.actionFor("https:///kein-host") is QrAction.Opaque)
        assertTrue(QrCodes.actionFor("einfach Text") is QrAction.Opaque)
    }
}
