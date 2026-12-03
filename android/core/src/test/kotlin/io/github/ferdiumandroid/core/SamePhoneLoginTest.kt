package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anmeldung auf einem Handy, auf dem die Ziel-App (WhatsApp, Teams, Slack …)
 * gleichzeitig installiert ist.
 */
class SamePhoneLoginTest {
    private val teams = "https://teams.microsoft.com/"
    private val slack = "https://acme.slack.com/"

    @Test
    fun appLinksWithoutTapAreBlocked() {
        // Teams-Launcher und Slack /ssb/redirect starten die App von selbst → abfangen.
        assertEquals(LinkAction.BLOCKED_APP_LINK, LinkPolicy.decide(teams, "msteams:/l/meetup-join/1", hasGesture = false))
        assertEquals(LinkAction.BLOCKED_APP_LINK, LinkPolicy.decide(slack, "slack://open?team=T1", isRedirect = true, hasGesture = false))
        assertEquals(
            LinkAction.BLOCKED_APP_LINK,
            LinkPolicy.decide("https://web.whatsapp.com/", "intent://send/#Intent;scheme=whatsapp;package=com.whatsapp;end", hasGesture = false),
        )
    }

    @Test
    fun appLinksAfterTapStillWork() {
        assertEquals(LinkAction.EXTERNAL, LinkPolicy.decide(slack, "slack://open?team=T1", hasGesture = true))
        assertEquals(LinkAction.EXTERNAL, LinkPolicy.decide(slack, "mailto:a@b.de", hasGesture = true))
        assertEquals(LinkAction.EXTERNAL, LinkPolicy.decide(slack, "tel:+4912345", hasGesture = true))
        // Auch nach Antippen nie lokale Dateien an andere Apps geben.
        assertEquals(LinkAction.BLOCKED_APP_LINK, LinkPolicy.decide(slack, "file:///sdcard/x", hasGesture = true))
    }

    @Test
    fun webLinksBehaveAsBefore() {
        assertEquals(LinkAction.STAY, LinkPolicy.decide(slack, "https://app.slack.com/client", hasGesture = false))
        assertEquals(LinkAction.STAY, LinkPolicy.decide(slack, "https://slack.com/signin", isRedirect = true, hasGesture = false))
        assertEquals(LinkAction.EXTERNAL, LinkPolicy.decide(slack, "https://heise.de/", hasGesture = true))
        assertEquals(LinkAction.STAY, LinkPolicy.decide(slack, "javascript:void(0)", hasGesture = false))
        assertEquals(LinkAction.STAY, LinkPolicy.decide(slack, "about:blank", hasGesture = false))
    }

    @Test
    fun nativeAppsAndTemporaryKeepAlive() {
        assertTrue("com.whatsapp" in LoginHints.nativeApps(LoginHint.WHATSAPP_PHONE_LINK))
        assertTrue("com.whatsapp.w4b" in LoginHints.nativeApps(LoginHint.WHATSAPP_PHONE_LINK))
        assertTrue("org.telegram.messenger" in LoginHints.nativeApps(LoginHint.TELEGRAM_PHONE_CODE))
        assertTrue(LoginHints.nativeApps(LoginHint.GOOGLE_EMBEDDED_LOGIN).isEmpty())
        assertTrue(LoginHints.keepAliveNeeded(permanent = false, nowMs = 5, untilMs = 10))
        assertFalse(LoginHints.keepAliveNeeded(permanent = false, nowMs = 10, untilMs = 10))
        assertTrue("dauerhaft an bleibt an", LoginHints.keepAliveNeeded(permanent = true, nowMs = 99, untilMs = 0))
    }
}
