package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HibernationTest {
    private val plain = ServiceConfig("a", "x", "A")
    private val hib = plain.copy(isHibernationEnabled = true)

    @Test
    fun deviceSettingOverridesServerValue() {
        assertFalse(Hibernation.isEnabled(plain))
        assertTrue(Hibernation.isEnabled(hib))
        assertFalse(Hibernation.isEnabled(hib.copy(hibernateOnDevice = false)))
        assertTrue(Hibernation.isEnabled(plain.copy(hibernateOnDevice = true)))
    }

    @Test
    fun toggleFlipsEffectiveValueOnDevice() {
        assertEquals(false, Hibernation.toggled(hib).hibernateOnDevice)
        assertEquals(true, Hibernation.toggled(plain).hibernateOnDevice)
        assertTrue("Server-Wert bleibt unberührt", Hibernation.toggled(hib).isHibernationEnabled)
    }

    @Test
    fun loadNowOnlyForCurrentOrServicesWithoutHibernation() {
        assertTrue(Hibernation.loadNow(plain, isCurrent = false, isSleeping = false))
        assertFalse("Ruhezustand → erst beim Öffnen", Hibernation.loadNow(hib, isCurrent = false, isSleeping = false))
        assertTrue("angezeigter Dienst immer", Hibernation.loadNow(hib, isCurrent = true, isSleeping = true))
        assertFalse("schlafend bleibt schlafend", Hibernation.loadNow(plain, isCurrent = false, isSleeping = true))
    }

    @Test
    fun dueForSleepAfterTimeoutOnlyInBackground() {
        val t0 = 1_000_000L
        val later = t0 + Hibernation.TIMEOUT_MS
        assertTrue(Hibernation.dueForSleep(hib, isCurrent = false, lastActiveMs = t0, nowMs = later))
        assertFalse("zu früh", Hibernation.dueForSleep(hib, false, t0, later - 1))
        assertFalse("angezeigter Dienst nie", Hibernation.dueForSleep(hib, true, t0, later))
        assertFalse("ohne Ruhezustand nie", Hibernation.dueForSleep(plain, false, t0, later))
        assertFalse("unbekannt → nicht anfassen", Hibernation.dueForSleep(hib, false, null, later))
    }

    @Test
    fun hibernationSettingsInJsonServerAndSync() {
        // Server liefert isHibernationEnabled direkt oder unter settings.
        val fromServer = ServiceJson.parseServerList(
            """[{"id":"1","recipeId":"slack","isHibernationEnabled":true},{"id":"2","recipeId":"x","settings":{"isHibernationEnabled":"true"}}]""",
        )
        assertTrue(fromServer.all { it.isHibernationEnabled })
        // Speichern: null (= folgen) bleibt null, gesetzter Wert bleibt erhalten.
        val list = listOf(hib, plain.copy(id = "b", hibernateOnDevice = false))
        val back = ServiceJson.fromJson(ServiceJson.toJson(list))
        assertNull(back[0].hibernateOnDevice)
        assertTrue(back[0].isHibernationEnabled)
        assertEquals(false, back[1].hibernateOnDevice)
        // Sync behält die Geräte-Einstellung.
        val server = ServiceConfig("s", "x", "S", origin = ServiceOrigin.SERVER, hibernateOnDevice = true)
        val merged = ServiceMerge.mergeServerServices(listOf(server), listOf(ServiceConfig("s", "x", "S")))
        assertEquals(true, merged[0].hibernateOnDevice)
    }

    @Test
    fun sleepingTabHasMarkAndNoCounter() {
        assertEquals("A ${Badges.SLEEP_MARK}", Badges.tabLabel(plain, Badge(5), sleeping = true))
        assertEquals("A (5)", Badges.tabLabel(plain, Badge(5)))
    }
}
