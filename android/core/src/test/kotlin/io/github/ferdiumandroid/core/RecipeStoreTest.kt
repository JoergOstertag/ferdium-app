package io.github.ferdiumandroid.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

class RecipeStoreTest {
    private val root: File = Files.createTempDirectory("recipes").toFile()
    private val base = "https://raw.example/ferdium-recipes/main"

    /** URL → Antworttext; alles andere 404. Zeichnet alle Anfragen auf. */
    private val pages = HashMap<String, String>()
    private val binary = HashMap<String, ByteArray>()
    private val requests = mutableListOf<String>()
    private val transport = HttpTransport { req ->
        synchronized(requests) { requests += req.url }
        binary[req.url]?.let { return@HttpTransport HttpResponse(200, it) }
        pages[req.url]?.let { HttpResponse(200, it.toByteArray()) } ?: HttpResponse(404, ByteArray(0))
    }

    /** Hält Hintergrund-Aufträge fest, damit der Test sie gezielt ausführt. */
    private val queued = mutableListOf<Runnable>()
    private val manualExecutor = Executor { queued += it }

    private var login: Pair<String, String>? = null

    private fun store(executor: Executor = manualExecutor, t: HttpTransport = transport) =
        RecipeStore(root, t, { login }, { base }, executor)

    private fun publishOnGitHub(id: String, webview: String, extra: Map<String, String> = emptyMap()) {
        pages["$base/recipes/$id/package.json"] = """{"id":"$id","name":"${id.uppercase()}","config":{"serviceURL":"https://$id.example"}}"""
        pages["$base/recipes/$id/webview.js"] = webview
        extra.forEach { (f, text) -> pages["$base/recipes/$id/$f"] = text }
    }

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun installsFromGitHubIncludingReferencedAssets() {
        publishOnGitHub("slack", "module.exports = F => F.injectCSS('service.css');", mapOf("service.css" to "a{}"))
        val s = store()
        val cfg = s.ensure("slack")
        assertEquals("https://slack.example", cfg.serviceURL)
        assertTrue(s.webviewJs("slack")!!.contains("injectCSS"))
        // service.css wurde beim Installieren mitgenommen → readText ohne Netz und ohne Nachladen.
        requests.clear()
        assertEquals("a{}", s.readText("slack", "service.css"))
        assertEquals(emptyList<String>(), requests)
        assertTrue(queued.isEmpty())
    }

    @Test
    fun readTextNeverTouchesNetworkAndFetchesMissingInBackground() {
        publishOnGitHub("wa", "module.exports = F => {};")
        val s = store()
        s.ensure("wa")
        pages["$base/recipes/wa/extra.css"] = "b{}"
        requests.clear()

        // Erster Aufruf: sofort null, kein Netz im aufrufenden Thread, genau ein Auftrag.
        assertNull(s.readText("wa", "extra.css"))
        assertNull(s.readText("wa", "extra.css")) // läuft schon → kein zweiter Auftrag
        assertEquals(emptyList<String>(), requests)
        assertEquals(1, queued.size)

        // Auftrag ausführen → Datei liegt danach im Rezeptordner.
        queued.removeAt(0).run()
        assertEquals(listOf("$base/recipes/wa/extra.css"), requests)
        assertEquals("b{}", s.readText("wa", "extra.css"))
    }

    @Test
    fun missingFileIsNotRequestedAgainButNetworkErrorsAre() {
        publishOnGitHub("wa", "x")
        var offline = false
        val flaky = HttpTransport { req -> if (offline) throw java.io.IOException("offline") else transport.execute(req) }
        val s = store(t = flaky)
        s.ensure("wa")
        // 404: gibt es nicht → bis zum nächsten Installieren nicht erneut fragen.
        assertNull(s.readText("wa", "gibtsnicht.css"))
        queued.removeAt(0).run()
        assertNull(s.readText("wa", "gibtsnicht.css"))
        assertTrue("nach 404 kein neuer Auftrag", queued.isEmpty())
        // Netzfehler: beim nächsten Mal erneut versuchen.
        offline = true
        assertNull(s.readText("wa", "netz.css"))
        queued.removeAt(0).run()
        assertNull(s.readText("wa", "netz.css"))
        assertEquals("nach Netzfehler neuer Versuch", 1, queued.size)
        // Neu installieren leert die 404-Liste.
        offline = false
        s.install("wa")
        queued.clear()
        assertNull(s.readText("wa", "gibtsnicht.css"))
        assertEquals(1, queued.size)
    }

    @Test
    fun gitHubInstallTakesDarkModeCssAlong() {
        publishOnGitHub("tg", "module.exports = F => {};", mapOf("darkmode.css" to "body{background:#000}"))
        val s = store()
        s.ensure("tg")
        assertTrue(s.hasFile("tg", "darkmode.css"))
        assertFalse(s.hasFile("tg", "nicht/da.css"))
        assertEquals("body{background:#000}", s.readText("tg", "darkmode.css"))
    }

    @Test
    fun gitHubInstallTakesRecipeIconAlong() {
        publishOnGitHub("tg", "module.exports = F => {};", mapOf(ServiceIcons.RECIPE_ICON to "<svg/>"))
        val s = store()
        s.ensure("tg")
        assertTrue(s.hasFile("tg", ServiceIcons.RECIPE_ICON))
        assertEquals("<svg/>", s.readText("tg", ServiceIcons.RECIPE_ICON))
    }

    @Test
    fun readTextOrFetchLoadsMissingIconImmediately() {
        publishOnGitHub("old", "x")
        val s = store()
        s.ensure("old") // Installation ohne icon.svg (wie vor TODO 1)
        pages["$base/recipes/old/${ServiceIcons.RECIPE_ICON}"] = "<svg/>"
        requests.clear()
        assertEquals("<svg/>", s.readTextOrFetch("old", ServiceIcons.RECIPE_ICON))
        assertEquals(1, requests.size)
        assertEquals("danach aus der Datei", "<svg/>", s.readTextOrFetch("old", ServiceIcons.RECIPE_ICON))
        assertEquals(1, requests.size)
        assertTrue("kein Hintergrund-Auftrag nötig", queued.isEmpty())
        // 404 merken, Traversal und fremde Rezepte ablehnen.
        assertNull(s.readTextOrFetch("old", "fehlt.svg"))
        assertNull(s.readTextOrFetch("old", "fehlt.svg"))
        assertEquals(2, requests.size)
        assertNull(s.readTextOrFetch("old", "../../x"))
        assertNull(s.readTextOrFetch("nichtinstalliert", ServiceIcons.RECIPE_ICON))
    }

    @Test
    fun readTextRejectsTraversalAndUninstalledRecipes() {
        publishOnGitHub("wa", "x")
        val s = store()
        s.ensure("wa")
        assertNull(s.readText("wa", "../../services.json"))
        assertNull(s.readText("nichtinstalliert", "service.css"))
        assertTrue("für nicht installierte Rezepte wird nichts nachgeladen", queued.isEmpty())
    }

    @Test
    fun prefersServerTarballAndFallsBackToGitHub() {
        login = "https://srv.example" to "tok"
        val tar = TarGz.buildTar(
            mapOf(
                "./package.json" to """{"id":"teams","config":{"serviceURL":"https://server-variante"}}""".toByteArray(),
                "./webview.js" to "server".toByteArray(),
            ),
        )
        binary["https://srv.example/v1/recipes/download/teams"] = gzip(tar)
        publishOnGitHub("teams", "github")
        val s = store()
        assertEquals("https://server-variante", s.ensure("teams").serviceURL)
        assertEquals("server", s.webviewJs("teams"))

        // Server kennt das Rezept nicht (404) → GitHub.
        publishOnGitHub("discord", "github-discord")
        assertEquals("github-discord", s.also { it.ensure("discord") }.webviewJs("discord"))
    }

    @Test
    fun reinstallReplacesWholeFolder() {
        publishOnGitHub("x", "v1", mapOf("old.css" to "o"))
        pages["$base/recipes/x/webview.js"] = "F.injectCSS('old.css')"
        val s = store()
        s.ensure("x")
        assertNotNull(s.readText("x", "old.css"))
        publishOnGitHub("x", "v2")
        s.install("x")
        assertEquals("v2", s.webviewJs("x"))
        assertNull("alte Dateien dürfen nach dem Tausch nicht übrig bleiben", File(root, "x/old.css").takeIf { it.exists() })
    }

    @Test
    fun downloadRunsOutsideLockSoReadersDoNotWait() {
        publishOnGitHub("slow", "x")
        val s0 = store()
        s0.ensure("slow") // installiert, damit config() etwas liefert

        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val blocking = HttpTransport { req ->
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            transport.execute(req)
        }
        val s = store(t = blocking)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val install = pool.submit { s.install("slow") }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            // Während der Download hängt, muss config() sofort antworten (kein Warten auf die Sperre).
            val read = pool.submit<RecipeConfig?> { s.config("slow") }
            assertNotNull(read.get(2, TimeUnit.SECONDS))
            release.countDown()
            install.get(5, TimeUnit.SECONDS)
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }

    private fun gzip(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(b) }
        return out.toByteArray()
    }
}
