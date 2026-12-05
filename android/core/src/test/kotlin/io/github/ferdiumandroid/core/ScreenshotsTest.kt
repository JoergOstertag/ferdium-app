package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class ScreenshotsTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun fileNameIsReadableAndSafe() {
        // 2026-12-05 14:03:07 UTC
        val t = 1_796_479_387_000L
        assertEquals("Ferdium_WhatsApp_2026-12-05_14-03-07.png", Screenshots.fileName("WhatsApp", t, utc))
        assertEquals("Ferdium_Slack_Firma_2026-12-05_14-03-07.png", Screenshots.fileName("Slack Firma", t, utc))
        val evil = Screenshots.fileName("../../a/b:c*?", t, utc)
        assertFalse(evil.contains('/'))
        assertFalse(evil.contains(':'))
        assertTrue(evil.startsWith("Ferdium_") && evil.endsWith(".png"))
        assertTrue(Screenshots.fileName("x".repeat(200), t, utc).length < 80)
        assertEquals("Ferdium_Dienst_2026-12-05_14-03-07.png", Screenshots.fileName("...", t, utc))
    }

    @Test
    fun onlyOldSharedFilesAreRemoved() {
        val now = 10 * Screenshots.SHARE_MAX_AGE_MS
        val files = mapOf("alt.png" to 0L, "neu.png" to now - 1000, "grenze.png" to now - Screenshots.SHARE_MAX_AGE_MS)
        assertEquals(listOf("alt.png"), Screenshots.stale(files, now))
    }
}
