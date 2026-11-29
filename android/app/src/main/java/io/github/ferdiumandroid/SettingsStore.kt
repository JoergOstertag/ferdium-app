package io.github.ferdiumandroid

import android.content.Context
import androidx.core.content.edit
import io.github.ferdiumandroid.core.FerdiumApi
import io.github.ferdiumandroid.core.RecipePreview
import io.github.ferdiumandroid.core.RecipePreviews
import io.github.ferdiumandroid.core.ServiceConfig
import io.github.ferdiumandroid.core.ServiceJson
import java.io.File

/**
 * Persistente Einstellungen (SharedPreferences) und die Dienstliste
 * (`services.json` im privaten App-Speicher).
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ferdium", Context.MODE_PRIVATE)
    private val servicesFile = File(context.filesDir, "services.json")
    private val serverRecipesFile = File(context.filesDir, "server_recipes.json")

    var serverUrl: String
        get() = prefs.getString("serverUrl", null) ?: FerdiumApi.DEFAULT_SERVER
        set(v) = prefs.edit { putString("serverUrl", v) }

    /** Ferdium-API-Token; `null` = nur lokaler Modus. */
    var token: String?
        get() = prefs.getString("token", null)
        set(v) = prefs.edit { putString("token", v) }

    var email: String?
        get() = prefs.getString("email", null)
        set(v) = prefs.edit { putString("email", v) }

    val isLoggedIn: Boolean get() = !token.isNullOrBlank()

    /** Hintergrunddienst für zuverlässige Benachrichtigungen. */
    var keepAlive: Boolean
        get() = prefs.getBoolean("keepAlive", false)
        set(v) = prefs.edit { putBoolean("keepAlive", v) }

    /** Quelle für Rezepte ohne Server (Rohdateien des ferdium-recipes-Repos). */
    var recipeBaseUrl: String
        get() = prefs.getString("recipeBaseUrl", null) ?: DEFAULT_RECIPE_BASE
        set(v) = prefs.edit { putString("recipeBaseUrl", v) }

    var lastServiceId: String?
        get() = prefs.getString("lastServiceId", null)
        set(v) = prefs.edit { putString("lastServiceId", v) }

    fun loadServices(): List<ServiceConfig> =
        runCatching { ServiceJson.fromJson(servicesFile.readText()) }.getOrDefault(emptyList())

    /** Atomar schreiben: erst Temp-Datei, dann umbenennen – kein halbes JSON bei Absturz. */
    @Synchronized
    fun saveServices(list: List<ServiceConfig>) = writeAtomic(servicesFile, ServiceJson.toJson(list))

    fun cachedServerRecipes(): List<RecipePreview> =
        runCatching { RecipePreviews.parse(serverRecipesFile.readText()) }.getOrDefault(emptyList())

    fun cacheServerRecipes(list: List<RecipePreview>) {
        val json = list.joinToString(",", "[", "]") {
            """{"id":${quote(it.id)},"name":${quote(it.name)}}"""
        }
        writeAtomic(serverRecipesFile, json)
    }

    private fun quote(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString()

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    companion object {
        const val DEFAULT_RECIPE_BASE = "https://raw.githubusercontent.com/ferdium/ferdium-recipes/main"
    }
}
