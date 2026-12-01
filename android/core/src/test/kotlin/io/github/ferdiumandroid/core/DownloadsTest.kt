package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsTest {
    @Test
    fun sanitizeKeepsNormalNames() {
        assertEquals("Rechnung 2026.pdf", Downloads.sanitizeFileName("Rechnung 2026.pdf", "application/pdf"))
    }

    @Test
    fun sanitizeStripsPathsAndDangerousCharacters() {
        assertEquals("passwd", Downloads.sanitizeFileName("../../etc/passwd", null))
        assertEquals("x.txt", Downloads.sanitizeFileName("C:\\Users\\x.txt", null))
        assertEquals("a_b_c.png", Downloads.sanitizeFileName("a:b*c.png", null))
        assertEquals("versteckt.jpg", Downloads.sanitizeFileName("..versteckt.jpg", null))
        assertEquals("zeile_umbruch.txt", Downloads.sanitizeFileName("zeile\numbruch.txt", null))
    }

    @Test
    fun sanitizeAddsExtensionFromMime() {
        assertEquals("download.jpg", Downloads.sanitizeFileName(null, "image/jpeg"))
        assertEquals("download.ogg", Downloads.sanitizeFileName("", "audio/ogg; codecs=opus"))
        assertEquals("Sprachnachricht.ogg", Downloads.sanitizeFileName("Sprachnachricht", "audio/ogg"))
        assertEquals("download", Downloads.sanitizeFileName("  ", "application/x-unbekannt"))
        assertEquals("download", Downloads.sanitizeFileName("..", null))
    }

    @Test
    fun sanitizeLimitsLengthButKeepsExtension() {
        val n = Downloads.sanitizeFileName("a".repeat(300) + ".pdf", null, maxLength = 50)
        assertEquals(50, n.length)
        assertTrue(n.endsWith(".pdf"))
    }

    @Test
    fun uniqueNameCountsUp() {
        val taken = setOf("bild.jpg", "bild (1).jpg", "ohne")
        assertEquals("bild (2).jpg", Downloads.uniqueName("bild.jpg") { it in taken })
        assertEquals("neu.jpg", Downloads.uniqueName("neu.jpg") { it in taken })
        assertEquals("ohne (1)", Downloads.uniqueName("ohne") { it in taken })
    }

    @Test
    fun onlyBlobAndDataGoThroughThePage() {
        assertTrue(Downloads.needsInPageFetch("blob:https://web.whatsapp.com/abc"))
        assertTrue(Downloads.needsInPageFetch("DATA:text/plain,hi"))
        assertFalse(Downloads.needsInPageFetch("https://x.de/a.pdf"))
    }

    @Test
    fun scriptEmbedsValuesSafelyAndReplacesAllPlaceholders() {
        val evil = "blob:https://x/\"); alert(1); (\"__NONCE__"
        val js = Downloads.inPageFetchScript(evil, "n-1", "FerdiumNative", maxBytes = 99)
        for (p in listOf("__URL__", "__BRIDGE__", "__MAX__")) assertFalse(p, js.contains(p))
        assertTrue(js.contains("\"n-1\", \"FerdiumNative\", 99)"))
        // URL JSON-kodiert, ihr Inhalt „__NONCE__“ unverändert (URL wird zuletzt eingesetzt).
        assertTrue(js.contains("\"blob:https://x/\\\"); alert(1); (\\\"__NONCE__\""))
    }
}
