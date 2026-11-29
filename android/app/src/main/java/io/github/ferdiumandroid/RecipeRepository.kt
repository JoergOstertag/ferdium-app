package io.github.ferdiumandroid

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import io.github.ferdiumandroid.core.FerdiumApi
import io.github.ferdiumandroid.core.HttpRequest
import io.github.ferdiumandroid.core.HttpTransport
import io.github.ferdiumandroid.core.RecipeConfig
import io.github.ferdiumandroid.core.RecipeFiles
import io.github.ferdiumandroid.core.TarGz
import java.io.File
import java.io.IOException

/**
 * Lädt Ferdium-Rezepte und hält sie im privaten Speicher (`files/recipes/<id>/`).
 *
 * Bezugsquellen in dieser Reihenfolge:
 *  1. angemeldeter Ferdium-Server: `GET /v1/recipes/download/<id>` (tar.gz) –
 *     identisch zu dem, was die Desktop-App installiert
 *  2. GitHub-Rohdateien des Repos ferdium-recipes (ohne Konto nutzbar)
 */
class RecipeRepository(
    context: Context,
    private val settings: SettingsStore,
    private val transport: HttpTransport,
) {
    private val root = File(context.filesDir, "recipes")

    private fun dir(id: String): File {
        require(FerdiumApi.RECIPE_ID.matches(id)) { "Ungültige Rezept-ID: $id" }
        return File(root, id)
    }

    fun config(id: String): RecipeConfig? =
        runCatching { RecipeConfig.parse(File(dir(id), "package.json").readText()) }.getOrNull()

    fun webviewJs(id: String): String? =
        runCatching { File(dir(id), "webview.js").takeIf { it.exists() }?.readText() }.getOrNull()

    /** Liefert die Konfiguration; installiert das Rezept bei Bedarf. Blockiert! */
    @WorkerThread
    @Synchronized
    fun ensure(id: String): RecipeConfig {
        config(id)?.let { return it }
        install(id)
        return config(id) ?: throw IOException("Rezept '$id' konnte nicht geladen werden")
    }

    /** Erzwingt Neu-Download (z. B. nach „Rezepte aktualisieren“). */
    @WorkerThread
    @Synchronized
    fun install(id: String) {
        val files = downloadFromServer(id) ?: downloadFromGitHub(id)
        writeAll(id, files)
    }

    private fun downloadFromServer(id: String): Map<String, ByteArray>? {
        val token = settings.token ?: return null
        return try {
            val files = TarGz.extract(FerdiumApi(settings.serverUrl, transport, token).downloadRecipe(id))
            files.takeIf { it.containsKey("package.json") }
        } catch (e: Exception) {
            Log.i(TAG, "Server-Download von $id fehlgeschlagen, nutze GitHub: ${e.message}")
            null
        }
    }

    private fun downloadFromGitHub(id: String): Map<String, ByteArray> {
        val base = settings.recipeBaseUrl.trimEnd('/') + "/recipes/$id"
        val pkg = get("$base/package.json") ?: throw IOException("Rezept '$id' nicht gefunden")
        RecipeConfig.parse(pkg) // validiert, bevor etwas gespeichert wird
        val files = linkedMapOf("package.json" to pkg.toByteArray())
        get("$base/webview.js")?.let { js ->
            files["webview.js"] = js.toByteArray()
            // Von webview.js nachgeladene Dateien gleich mitnehmen.
            RecipeFiles.referencedAssets(js).forEach { f -> get("$base/$f")?.let { files[f] = it.toByteArray() } }
        }
        return files
    }

    /**
     * Liest eine Rezeptdatei für `injectCSS`/`injectJSUnsafe`. Wird aus dem
     * JS-Brücken-Thread aufgerufen (nicht Main-Thread), daher ist ein
     * Nach-Download hier zulässig. Pfade außerhalb des Rezeptordners → `null`.
     */
    @WorkerThread
    fun readText(id: String, relativePath: String): String? {
        val clean = TarGz.sanitize(relativePath) ?: return null
        val d = dir(id)
        val f = File(d, clean)
        if (!f.canonicalPath.startsWith(d.canonicalPath + File.separator)) return null
        if (f.exists()) return f.readText()
        val text = get(settings.recipeBaseUrl.trimEnd('/') + "/recipes/$id/$clean") ?: return null
        f.parentFile?.mkdirs()
        f.writeText(text)
        return text
    }

    fun clearCache() {
        root.deleteRecursively()
    }

    /** Erst in Temp-Ordner schreiben, dann tauschen → nie ein halb installiertes Rezept. */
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

    private fun get(url: String): String? = runCatching {
        val res = transport.execute(HttpRequest("GET", url))
        if (res.ok) res.text() else null
    }.getOrNull()

    private companion object {
        const val TAG = "RecipeRepository"
    }
}
