package io.github.ferdiumandroid.core

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Tests für Icon-Auswahl und -Cache (TODO 1). */
class ServiceIconsTest {
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)
    private val root: File = Files.createTempDirectory("icons").toFile()
    private val pages = HashMap<String, HttpResponse>()
    private val requests = mutableListOf<String>()
    private val transport = HttpTransport { req ->
        requests += req.url
        pages[req.url] ?: HttpResponse(404, ByteArray(0))
    }

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun svc(iconUrl: String? = null, useFavicon: Boolean = false) =
        ServiceConfig(id = "1", recipeId = "slack", name = "Slack", iconUrl = iconUrl, useFavicon = useFavicon)

    @Test
    fun sourceFollowsDesktopOrder() {
        // Ohne alles: Rezept-Icon.
        assertEquals(IconSource.Recipe("slack"), ServiceIcons.sourceFor(svc(), "https://x.slack.com"))
        // Eigenes Icon schlägt Rezept-Icon.
        assertEquals(IconSource.Remote("https://srv/v1/icon/9"), ServiceIcons.sourceFor(svc("https://srv/v1/icon/9"), null))
        // useFavicon schlägt eigenes Icon.
        val fav = ServiceIcons.sourceFor(svc("https://srv/v1/icon/9", useFavicon = true), "https://x.slack.com")
        assertEquals(IconSource.Remote("https://www.google.com/s2/favicons?sz=128&domain_url=https%3A%2F%2Fx.slack.com"), fav)
        // useFavicon ohne gültige Dienst-Adresse → nächste Stufe.
        assertEquals(IconSource.Remote("https://srv/v1/icon/9"), ServiceIcons.sourceFor(svc("https://srv/v1/icon/9", true), null))
    }

    @Test
    fun onlyHttpUrlsAreLoaded() {
        assertTrue(ServiceIcons.isHttp("https://a.b/c.png"))
        assertTrue(ServiceIcons.isHttp(" HTTP://a.b "))
        assertFalse(ServiceIcons.isHttp("file:///data/data/x"))
        assertFalse(ServiceIcons.isHttp("javascript:alert(1)"))
        assertFalse(ServiceIcons.isHttp("/v1/icon/1"))
        assertFalse(ServiceIcons.isHttp("kaputt url"))
        assertEquals(IconSource.Recipe("slack"), ServiceIcons.sourceFor(svc("content://evil"), null))
    }

    @Test
    fun cacheNameIsStableAndSafe() {
        val a = ServiceIcons.cacheName("https://a/../b?x=1")
        assertEquals(a, ServiceIcons.cacheName("https://a/../b?x=1"))
        assertTrue(a.matches(Regex("[0-9a-f]{64}\\.img")))
        assertFalse(a == ServiceIcons.cacheName("https://a/b"))
    }

    @Test
    fun recognizesImagesButNotHtml() {
        assertTrue(ServiceIcons.looksLikeImage(png))
        assertTrue(ServiceIcons.looksLikeImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0)))
        assertTrue(ServiceIcons.looksLikeImage(byteArrayOf(0, 0, 1, 0, 1)))
        assertFalse(ServiceIcons.looksLikeImage("<html>Login</html>".toByteArray()))
        assertFalse(ServiceIcons.looksLikeImage(ByteArray(0)))
    }

    @Test
    fun cacheLoadsOnceAndRejectsBadResponses() {
        val c = IconCache(root, transport)
        pages["https://srv/i.png"] = HttpResponse(200, png)
        assertNull(c.cached("https://srv/i.png"))
        assertArrayEquals(png, c.load("https://srv/i.png"))
        assertArrayEquals(png, c.load("https://srv/i.png"))
        assertEquals("zweites Laden kommt aus dem Cache", 1, requests.size)
        assertArrayEquals(png, IconCache(root, transport).cached("https://srv/i.png"))

        // HTML-Seite, 404, zu groß, Nicht-http → nichts gecacht.
        pages["https://srv/html"] = HttpResponse(200, "<html>".toByteArray())
        pages["https://srv/big"] = HttpResponse(200, png + ByteArray(ServiceIcons.MAX_BYTES))
        assertNull(c.load("https://srv/html"))
        assertNull(c.load("https://srv/404"))
        assertNull(c.load("https://srv/big"))
        assertNull(c.load("file:///etc/passwd"))
        assertNull(c.cached("https://srv/html"))
        assertEquals("nur die Bilddatei liegt im Cache", 1, root.listFiles()!!.size)

        // Netzfehler: null, kein Absturz.
        assertNull(IconCache(root, { throw java.io.IOException("offline") }).load("https://srv/neu"))
        // Aufräumen: nur noch benötigte Icons behalten.
        pages["https://srv/j.png"] = HttpResponse(200, png)
        c.load("https://srv/j.png")
        c.retainOnly(listOf("https://srv/j.png"))
        assertNull(c.cached("https://srv/i.png"))
        assertArrayEquals(png, c.cached("https://srv/j.png"))
        c.clear()
        assertNull(c.cached("https://srv/i.png"))
    }

    @Test
    fun serverIconFieldsAreParsedPersistedAndRefreshedOnSync() {
        val list = ServiceJson.parseServerList(
            """[{"id":"a","recipeId":"slack","name":"S","iconUrl":"https://srv/v1/icon/1","settings":{"useFavicon":true}},
                {"id":"b","recipeId":"wa","name":"W","iconUrl":""}]""",
        )
        assertEquals("https://srv/v1/icon/1", list[0].iconUrl)
        assertTrue(list[0].useFavicon)
        assertNull("leere iconUrl = kein eigenes Icon", list[1].iconUrl)
        assertEquals(list, ServiceJson.fromJson(ServiceJson.toJson(list)))
        // Neues Icon am Desktop → nächster Sync übernimmt es.
        val fresh = list.map { if (it.id == "a") it.copy(iconUrl = "https://srv/v1/icon/2", useFavicon = false) else it }
        val merged = ServiceMerge.mergeServerServices(list, fresh)
        assertEquals("https://srv/v1/icon/2", merged.first { it.id == "a" }.iconUrl)
        assertFalse(merged.first { it.id == "a" }.useFavicon)
    }
}
