package io.github.ferdiumandroid.core

import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

/**
 * Lädt Ferdium-Rezepte und hält sie im Ordner [root] (`<root>/<id>/`).
 *
 * Bezugsquellen in dieser Reihenfolge:
 *  1. angemeldeter Ferdium-Server: `GET /v1/recipes/download/<id>` (tar.gz) –
 *     identisch zu dem, was die Desktop-App installiert
 *  2. Rohdateien des Repos ferdium-recipes (ohne Konto nutzbar)
 *
 * Nebenläufigkeit (TODO 24): Lesen ([config], [webviewJs], [readText]) und das
 * Austauschen eines Rezeptordners laufen unter derselben Sperre [lock]. Der
 * Download selbst läuft AUSSERHALB der Sperre – sonst müsste der Main-Thread,
 * der [config] liest, auf das Netz warten. So sieht ein Leser immer entweder
 * das alte oder das neue, vollständige Rezept, nie einen halb getauschten Ordner.
 *
 * Kein Netz im Lesepfad (TODO 21): [readText] wird aus der JS-Brücke synchron
 * aufgerufen und blockiert dabei den JS-Thread der Seite. Fehlt eine Datei,
 * liefert [readText] sofort `null` und lädt sie über [background] nach; beim
 * nächsten Laden der Seite ist sie da.
 *
 * Plattformneutral (nur `java.io`), damit ohne Android testbar.
 */
class RecipeStore(
    private val root: File,
    private val transport: HttpTransport,
    /** Aktuelle Server-Anmeldung (`serverUrl` to `token`) oder `null` = nur GitHub. */
    private val serverLogin: () -> Pair<String, String>?,
    /** Basis der Rohdateien, z. B. `https://raw.githubusercontent.com/ferdium/ferdium-recipes/main`. */
    private val recipeBaseUrl: () -> String,
    /** Führt Nachlade-Aufträge im Hintergrund aus (Android: Einzel-Thread-Executor). */
    private val background: Executor,
) {
    private val lock = Any()

    /** Laufende Nachlade-Aufträge, damit dieselbe Datei nicht mehrfach geladen wird. */
    private val pendingFetches = HashSet<String>()

    /**
     * Dateien, die es an der Quelle nicht gibt (HTTP 404), für die Laufzeit des
     * Prozesses. Sonst fragte z. B. jedes Rezept ohne `darkmode.css` bei jedem
     * Seitenaufruf erneut bei GitHub an. Netzfehler landen NICHT hier (erneut
     * versuchen). Ein Neu-Installieren des Rezepts leert die Einträge.
     */
    private val knownMissing = HashSet<String>()

    private fun dir(id: String): File {
        require(FerdiumApi.RECIPE_ID.matches(id)) { "Ungültige Rezept-ID: $id" }
        return File(root, id)
    }

    /** `package.json` des installierten Rezepts oder `null`. Kurz, kein Netz. */
    fun config(id: String): RecipeConfig? = synchronized(lock) {
        runCatching { RecipeConfig.parse(File(dir(id), "package.json").readText()) }.getOrNull()
    }

    /** `webview.js` des installierten Rezepts oder `null`. Kurz, kein Netz. */
    fun webviewJs(id: String): String? = synchronized(lock) {
        runCatching { File(dir(id), "webview.js").takeIf { it.isFile }?.readText() }.getOrNull()
    }

    /** Liegt [name] im installierten Rezept? Kurz, kein Netz. */
    fun hasFile(id: String, name: String): Boolean {
        val clean = TarGz.sanitize(name) ?: return false
        return synchronized(lock) { File(dir(id), clean).isFile }
    }

    /** Liefert die Konfiguration; installiert das Rezept bei Bedarf. Blockiert (Netz)! */
    fun ensure(id: String): RecipeConfig {
        config(id)?.let { return it }
        install(id)
        return config(id) ?: throw IOException("Rezept '$id' konnte nicht geladen werden")
    }

    /**
     * Lädt das Rezept neu herunter und tauscht es aus. Blockiert (Netz)!
     * Download ohne Sperre, nur der Tausch des Ordners ist gesperrt.
     */
    fun install(id: String) {
        dir(id) // ID prüfen, bevor irgendetwas geladen wird
        val files = downloadFromServer(id) ?: downloadFromGitHub(id)
        synchronized(lock) {
            writeAll(id, files)
            knownMissing.removeAll { it.startsWith("$id/") } // neue Version, neue Chance
        }
    }

    /**
     * Liest eine Rezeptdatei für `injectCSS`/`injectJSUnsafe`. Geht NIE ins Netz:
     * fehlt die Datei, kommt `null` und sie wird im Hintergrund nachgeladen.
     * Pfade außerhalb des Rezeptordners → `null`.
     */
    fun readText(id: String, relativePath: String): String? {
        val clean = TarGz.sanitize(relativePath) ?: return null
        val d = dir(id)
        val f = File(d, clean)
        if (!f.canonicalPath.startsWith(d.canonicalPath + File.separator)) return null
        synchronized(lock) {
            if (f.isFile) return runCatching { f.readText() }.getOrNull()
            // Nur nachladen, wenn das Rezept überhaupt installiert ist.
            if (!File(d, "package.json").isFile) return null
            if ("$id/$clean" in knownMissing) return null
            if (!pendingFetches.add("$id/$clean")) return null
        }
        background.execute { fetchMissing(id, clean) }
        return null
    }

    /**
     * Wie [readText], lädt eine fehlende Datei aber SOFORT nach (blockiert, Netz!).
     * Nur für Hintergrund-Threads, z. B. das Rezept-Icon älterer Installationen
     * (TODO 1). Läuft für die Datei schon ein Nachladen, kommt `null`.
     */
    fun readTextOrFetch(id: String, relativePath: String): String? {
        val clean = TarGz.sanitize(relativePath) ?: return null
        val d = dir(id)
        val f = File(d, clean)
        if (!f.canonicalPath.startsWith(d.canonicalPath + File.separator)) return null
        synchronized(lock) {
            if (f.isFile) return runCatching { f.readText() }.getOrNull()
            if (!File(d, "package.json").isFile) return null
            if ("$id/$clean" in knownMissing) return null
            if (!pendingFetches.add("$id/$clean")) return null
        }
        fetchMissing(id, clean) // gibt den pendingFetches-Eintrag im finally wieder frei
        return synchronized(lock) { runCatching { f.takeIf { it.isFile }?.readText() }.getOrNull() }
    }

    /** Hintergrund-Teil von [readText]: Datei holen und (gesperrt) ablegen. */
    private fun fetchMissing(id: String, clean: String) {
        try {
            val res = fetch(recipeBaseUrl().trimEnd('/') + "/recipes/$id/$clean")
            if (res?.code == 404) {
                synchronized(lock) { knownMissing += "$id/$clean" }
                return
            }
            val text = res?.takeIf { it.ok }?.text() ?: return // Netzfehler: später erneut
            synchronized(lock) {
                val d = dir(id)
                // Rezept inzwischen entfernt/ersetzt und Datei schon da? Dann nichts tun.
                if (!File(d, "package.json").isFile) return
                File(d, clean).apply { parentFile?.mkdirs(); if (!isFile) writeText(text) }
            }
        } finally {
            synchronized(lock) { pendingFetches.remove("$id/$clean") }
        }
    }

    fun clearCache() {
        synchronized(lock) { root.deleteRecursively() }
    }

    private fun downloadFromServer(id: String): Map<String, ByteArray>? {
        val (serverUrl, token) = serverLogin() ?: return null
        return try {
            val files = TarGz.extract(FerdiumApi(serverUrl, transport, token).downloadRecipe(id))
            files.takeIf { it.containsKey("package.json") }
        } catch (e: Exception) {
            null // Server kennt das Rezept nicht oder ist nicht erreichbar → GitHub
        }
    }

    private fun downloadFromGitHub(id: String): Map<String, ByteArray> {
        val base = recipeBaseUrl().trimEnd('/') + "/recipes/$id"
        val pkg = get("$base/package.json") ?: throw IOException("Rezept '$id' nicht gefunden")
        RecipeConfig.parse(pkg) // validiert, bevor etwas gespeichert wird
        val files = linkedMapOf("package.json" to pkg.toByteArray())
        get("$base/webview.js")?.let { js ->
            files["webview.js"] = js.toByteArray()
            // Von webview.js nachgeladene Dateien gleich mitnehmen (siehe readText).
            RecipeFiles.referencedAssets(js).forEach { f -> get("$base/$f")?.let { files[f] = it.toByteArray() } }
        }
        // darkmode.css nennt webview.js nicht; der Desktop lädt sie selbst (siehe DarkMode).
        get("$base/${DarkMode.CSS_FILE}")?.let { files[DarkMode.CSS_FILE] = it.toByteArray() }
        // Tab-Icon (TODO 1); der Server-Tarball enthält es ohnehin.
        get("$base/${ServiceIcons.RECIPE_ICON}")?.let { files[ServiceIcons.RECIPE_ICON] = it.toByteArray() }
        return files
    }

    /** Erst in Temp-Ordner schreiben, dann tauschen → nie ein halb installiertes Rezept. Nur unter [lock]. */
    private fun writeAll(id: String, files: Map<String, ByteArray>) {
        val target = dir(id)
        val tmp = File(root, ".$id.tmp").apply { deleteRecursively(); mkdirs() }
        for ((name, data) in files) {
            val clean = TarGz.sanitize(name) ?: continue
            File(tmp, clean).apply { parentFile?.mkdirs(); writeBytes(data) }
        }
        target.deleteRecursively()
        if (!tmp.renameTo(target)) throw IOException("Rezept $id konnte nicht gespeichert werden")
    }

    private fun get(url: String): String? = fetch(url)?.takeIf { it.ok }?.text()

    /** Antwort oder `null` bei Netzfehler (Ausnahme im Transport). */
    private fun fetch(url: String): HttpResponse? = runCatching { transport.execute(HttpRequest("GET", url)) }.getOrNull()
}
