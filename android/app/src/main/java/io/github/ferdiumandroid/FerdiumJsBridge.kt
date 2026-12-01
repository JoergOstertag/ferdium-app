package io.github.ferdiumandroid

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import io.github.ferdiumandroid.core.Badge
import io.github.ferdiumandroid.core.Badges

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

    @JavascriptInterface
    fun clearStorage() {
        main.post { host.clearStorage() }
    }

    private companion object {
        const val MAX_TITLE = 200
        const val MAX_BODY = 1000
    }
}
