package io.github.ferdiumandroid.core

/**
 * Wie ein Dienst dunkel dargestellt wird – dieselbe Reihenfolge wie
 * ferdium-app `src/webview/recipe.ts`:
 *  1. [RECIPE_HANDLER]: Das Rezept registriert `Ferdium.handleDarkMode(fn)` und
 *     schaltet selbst um (z. B. per Klasse am `<body>`).
 *  2. [RECIPE_CSS]: Das Rezept bringt eine `darkmode.css` mit.
 *  3. [ALGORITHMIC]: Sonst nutzt der Desktop „Dark Reader“; auf Android
 *     übernimmt das algorithmische Abdunkeln der WebView
 *     (`WebSettingsCompat.setAlgorithmicDarkeningAllowed`). Seiten mit eigenem
 *     dunklem Farbschema (`prefers-color-scheme`) lässt Chromium dabei in Ruhe.
 */
enum class DarkStrategy { RECIPE_HANDLER, RECIPE_CSS, ALGORITHMIC }

object DarkMode {

    /** Name der Dark-Mode-Datei im Rezeptordner (wie am Desktop). */
    const val CSS_FILE = "darkmode.css"

    private val HANDLER_CALL = Regex("""\bhandleDarkMode\s*\(""")

    /**
     * Wählt die Strategie. Ob ein Rezept einen Handler registriert, zeigt sich
     * erst beim Ausführen; für die native Seite genügt ein Blick in den Code –
     * er entscheidet nur, ob zusätzlich algorithmisch abgedunkelt werden darf
     * (sonst würde ein Rezept-Design doppelt abgedunkelt).
     */
    fun strategy(webviewJs: String?, hasDarkModeCss: Boolean): DarkStrategy = when {
        webviewJs != null && HANDLER_CALL.containsMatchIn(webviewJs) -> DarkStrategy.RECIPE_HANDLER
        hasDarkModeCss -> DarkStrategy.RECIPE_CSS
        else -> DarkStrategy.ALGORITHMIC
    }

    /** Soll [service] gerade dunkel sein? System im Nachtmodus und Dienst nicht ausgenommen. */
    fun isActive(systemNight: Boolean, service: ServiceConfig): Boolean = systemNight && service.darkModeOnDevice

    /** Algorithmisches Abdunkeln nur, wenn dunkel gewünscht und das Rezept nichts Eigenes hat. */
    fun allowAlgorithmic(active: Boolean, strategy: DarkStrategy): Boolean = active && strategy == DarkStrategy.ALGORITHMIC
}
