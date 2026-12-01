package io.github.ferdiumandroid

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.widget.Toast
import io.github.ferdiumandroid.core.Badge
import io.github.ferdiumandroid.core.Badges
import io.github.ferdiumandroid.core.Downloads
import java.util.Base64

/**
 * Native Gegenstelle zu `ferdium-shim.js` (`window.FerdiumNative`).
 *
 * Sicherheit: Jede WebView bekommt ihre eigene Brücke, gebunden an genau
 * einen Dienst – die Webseite kann keine fremde Service-ID angeben. Alle
 * Eingaben stammen aus Webseiten-JS und werden begrenzt/geprüft.
 * Die Methoden laufen auf einem WebView-Hintergrundthread; UI-Arbeit wird
 * daher auf den Main-Thread verlagert.
 */
class FerdiumJsBridge(private val host: ServiceHost) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun setBadge(direct: String?, indirect: String?) {
        val badge = Badge(Badges.safeParseInt(direct), Badges.safeParseInt(indirect))
        main.post { host.onBadge(badge) }
    }

    @JavascriptInterface
    fun setDialogTitle(title: String?) {
        val t = title?.take(MAX_TITLE)
        main.post { host.dialogTitle = t }
    }

    @JavascriptInterface
    fun showNotification(title: String?, body: String?, tag: String?) {
        val t = title.orEmpty().take(MAX_TITLE)
        val b = body.orEmpty().take(MAX_BODY)
        val g = tag.orEmpty().take(MAX_TITLE)
        main.post { host.onNotification(t, b, g) }
    }

    /**
     * Synchron: Inhalt einer Rezeptdatei (CSS) oder Leerstring. Geht nie ins Netz
     * (blockiert sonst den JS-Thread der Seite); fehlt die Datei, lädt
     * [RecipeRepository] sie im Hintergrund für das nächste Laden nach.
     */
    @JavascriptInterface
    fun readRecipeFile(path: String?): String =
        runCatching { host.app.recipes.readText(host.recipe.id, path.orEmpty()) }.getOrNull().orEmpty()

    /** Rezept-Skript im Seitenkontext ausführen (evaluateJavascript umgeht Inline-CSP). */
    @JavascriptInterface
    fun evalRecipeFile(path: String?) {
        val code = readRecipeFile(path)
        if (code.isNotEmpty()) main.post { host.webView.evaluateJavascript(code, null) }
    }

    @JavascriptInterface
    fun openExternal(url: String?) {
        main.post { host.openExternal(url) }
    }

    /**
     * Ergebnis von `Downloads.inPageFetchScript` (blob:/data:-Download).
     * Nur mit gültigem Einmal-Token; Dekodieren und Schreiben laufen auf
     * [FerdiumApp.ioExecutor], damit die Seite nicht auf die Platte wartet.
     */
    @JavascriptInterface
    fun saveDownload(nonce: String?, base64: String?, mime: String?, name: String?, error: String?) {
        if (nonce.isNullOrEmpty() || !host.consumeDownloadNonce(nonce)) return
        val app = host.app
        if (!error.isNullOrEmpty()) {
            val msg = if (error == "too_large") R.string.download_too_large else R.string.download_failed
            main.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
            return
        }
        // Base64-Länge grob vorprüfen, bevor etwas dekodiert wird (4 Zeichen → 3 Bytes).
        val data = base64.orEmpty()
        if (data.isEmpty() || data.length / 4L * 3 > Downloads.MAX_BYTES + 3) {
            main.post { Toast.makeText(app, R.string.download_too_large, Toast.LENGTH_LONG).show() }
            return
        }
        val fileName = Downloads.sanitizeFileName(name, mime)
        app.ioExecutor.execute {
            val result = runCatching { DownloadSaver.save(app, fileName, mime, Base64.getDecoder().decode(data)) }
            main.post {
                // Android 8/9 speichert im App-Ordner (siehe DownloadSaver) → anderer Hinweis.
                val savedText = if (android.os.Build.VERSION.SDK_INT >= 29) R.string.download_saved else R.string.download_saved_app
                result.onSuccess { Toast.makeText(app, app.getString(savedText, it), Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(app, R.string.download_failed, Toast.LENGTH_LONG).show() }
            }
        }
    }

    /** Synchron beim Start des Shims: soll die Seite dunkel sein? */
    @JavascriptInterface
    fun isDarkMode(): Boolean = host.darkMode

    /** `config.enableDarkMode()`/`disableDarkMode()` eines Rezept-Handlers. */
    @JavascriptInterface
    fun setAlgorithmicDarkening(on: Boolean) {
        main.post { host.onRecipeAlgorithmicDarkening(on) }
    }

    @JavascriptInterface
    fun clearStorage() {
        main.post { host.clearStorage() }
    }

    private companion object {
        const val MAX_TITLE = 200
        const val MAX_BODY = 1000
    }
}
