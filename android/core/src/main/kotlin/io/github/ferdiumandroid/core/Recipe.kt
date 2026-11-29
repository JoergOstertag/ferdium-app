package io.github.ferdiumandroid.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Die für Android relevanten Teile einer Ferdium-Rezept-`package.json`.
 *
 * Format: https://github.com/ferdium/ferdium-recipes/blob/main/docs/configuration.md
 * Die Desktop-spezifischen Teile (`index.js` mit Electron-Hooks) werden
 * bewusst nicht ausgewertet; nur `config` und Metadaten.
 */
data class RecipeConfig(
    val id: String,
    val name: String,
    val version: String,
    val serviceURL: String?,
    val hasTeamId: Boolean = false,
    val hasCustomUrl: Boolean = false,
    val hasHostedOption: Boolean = false,
    val urlInputPrefix: String? = null,
    val urlInputSuffix: String? = null,
    val hasNotificationSound: Boolean = false,
    val hasDirectMessages: Boolean = true,
    val hasIndirectMessages: Boolean = false,
    val message: String? = null,
    val defaultIcon: String? = null,
) {
    /** Benötigt das Hinzufügen eine Team-ID bzw. eine eigene URL? */
    val needsUserInput: Boolean get() = hasTeamId || hasCustomUrl || serviceURL.isNullOrBlank()

    /**
     * Ermittelt die zu ladende URL – gleiche Reihenfolge wie `Service.url`
     * in ferdium-app:
     *  1. eigene URL (On-Premise, z. B. Mattermost), falls erlaubt und gesetzt
     *  2. `serviceURL` mit eingesetzter Team-ID (`https://{teamId}.slack.com`)
     *  3. sonst die feste `serviceURL`
     *
     * @return `null`, wenn keine gültige URL gebildet werden kann.
     */
    fun resolveUrl(team: String?, customUrl: String?): String? {
        if ((hasCustomUrl || hasHostedOption) && !customUrl.isNullOrBlank()) {
            return normalizeUrl(customUrl)
        }
        val base = serviceURL?.takeIf { it.isNotBlank() } ?: return null
        if (hasTeamId) {
            if (team.isNullOrBlank()) return if (base.contains("{teamId}")) null else base
            return base.replace("{teamId}", team.trim())
        }
        return base
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Parst eine `package.json`; wirft [IllegalArgumentException] bei fehlender ID. */
        fun parse(packageJson: String): RecipeConfig {
            val root = json.parseToJsonElement(packageJson).jsonObject
            val cfg = root.obj("config") ?: JsonObject(emptyMap())
            val id = root.str("id") ?: throw IllegalArgumentException("Rezept ohne 'id'")
            return RecipeConfig(
                id = id,
                name = root.str("name") ?: id,
                version = root.str("version") ?: "0.0.0",
                serviceURL = cfg.str("serviceURL"),
                hasTeamId = cfg.bool("hasTeamId", false),
                hasCustomUrl = cfg.bool("hasCustomUrl", false),
                hasHostedOption = cfg.bool("hasHostedOption", false),
                urlInputPrefix = cfg.str("urlInputPrefix"),
                urlInputSuffix = cfg.str("urlInputSuffix"),
                hasNotificationSound = cfg.bool("hasNotificationSound", false),
                hasDirectMessages = cfg.bool("hasDirectMessages", true),
                hasIndirectMessages = cfg.bool("hasIndirectMessages", false),
                message = cfg.str("message"),
                defaultIcon = root.str("defaultIcon"),
            )
        }

        /** Ergänzt fehlendes Schema (`chat.firma.de` → `https://chat.firma.de`). */
        fun normalizeUrl(url: String): String {
            val t = url.trim()
            return if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
        }
    }
}

/** Eintrag in der Rezeptauswahl (vom Server oder aus der mitgelieferten Liste). */
data class RecipePreview(val id: String, val name: String, val iconUrl: String? = null)

object RecipePreviews {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Parst die Antwort von `GET /v1/recipes` bzw. die mitgelieferte
     * `popular_recipes.json` (gleiches Format: Array aus `{id, name, icons:{svg}}`).
     * Ungültige Einträge werden übersprungen, Ergebnis nach Name sortiert.
     */
    fun parse(text: String): List<RecipePreview> =
        json.parseToJsonElement(text).asArrayOrEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { o ->
                val id = o.str("id") ?: return@mapNotNull null
                RecipePreview(id, o.str("name") ?: id, o.obj("icons")?.str("svg"))
            }
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
}

/** Hilfen rund um die Dateien eines Rezepts. */
object RecipeFiles {
    private val ASSET = Regex("""['"`]([A-Za-z0-9_./-]+\.(?:css|js))['"`]""")

    /**
     * Findet Dateinamen, die `webview.js` per `injectCSS`/`injectJSUnsafe`
     * nachlädt (z. B. `'service.css'`, `'webview-unsafe.js'`). Beim Download von
     * GitHub (kein Tarball) werden diese gleich mitgeladen, damit die JS-Brücke
     * später nicht blockierend nachladen muss.
     */
    fun referencedAssets(webviewJs: String): Set<String> =
        ASSET.findAll(webviewJs)
            .map { it.groupValues[1].removePrefix("./") }
            .filter { !it.contains("..") && !it.startsWith("/") && !it.contains("://") }
            .filter { it != "webview.js" && it != "index.js" }
            .toSortedSet()
}
