package io.github.ferdiumandroid.core

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Erzeugt das JavaScript, das in jede Dienst-WebView eingeschleust wird.
 *
 * 1. [shim]: stellt die Ferdium-Rezept-API nach (Datei `ferdium-shim.js`).
 * 2. [wrapRecipe]: führt das `webview.js` eines Rezepts wie ein Node-Modul aus.
 *
 * Alle eingesetzten Werte werden JSON-kodiert → keine Script-Injection über
 * Dienstnamen o. Ä. möglich.
 */
object WebviewShim {

    /** Name des per `addJavascriptInterface` registrierten Objekts. */
    const val BRIDGE_NAME = "FerdiumNative"

    private val template: String by lazy { resource("/ferdium-shim.js") }

    /**
     * Shim für einen konkreten Dienst. Der Dark Mode steckt bewusst NICHT im
     * Skript: Er wird beim Laden über die Brücke (`isDarkMode`) abgefragt und
     * live per `__ferdiumSetDark` umgeschaltet – das Skript ist beim Erzeugen der
     * WebView fest eingetragen und würde sonst einen veralteten Wert behalten.
     * [darkMode] landet nur als Startwert in `settings.isDarkModeEnabled`.
     */
    fun shim(service: ServiceConfig, url: String, darkMode: Boolean = false): String {
        val settings = buildJsonObject {
            put("id", service.id)
            put("name", service.name)
            put("recipeId", service.recipeId)
            put("url", url)
            service.team?.let { put("team", it) }
            service.customUrl?.let { put("customUrl", it) }
            put("isDarkModeEnabled", darkMode)
        }.toString()
        // __SETTINGS__ zuletzt: Die Settings enthalten Nutzerdaten (Dienstname).
        // Würde danach noch ersetzt, könnte ein Name wie „__BRIDGE__“ verändert werden.
        return template
            .replace("__BRIDGE__", JsonPrimitive(BRIDGE_NAME).toString())
            .replace("__SETTINGS__", settings)
    }

    /**
     * Verpackt `webview.js` so, dass `module.exports = Ferdium => {…}`,
     * `require` und `__dirname` funktionieren. Mehrfaches Ausführen (z. B. nach
     * Single-Page-Navigation) wird durch ein Flag verhindert.
     */
    fun wrapRecipe(recipeCode: String): String = wrapperTemplate.replace(RECIPE_MARKER, recipeCode)

    /** Marker im Wrapper-Template (`ferdium-recipe-wrapper.js`), auch von js-tests genutzt. */
    const val RECIPE_MARKER = "/*__RECIPE_CODE__*/"

    private val wrapperTemplate: String by lazy { resource("/ferdium-recipe-wrapper.js") }

    private fun resource(name: String): String =
        WebviewShim::class.java.getResourceAsStream(name)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("$name fehlt im Klassenpfad")
}
