package io.github.ferdiumandroid

import android.content.Context
import androidx.annotation.WorkerThread
import io.github.ferdiumandroid.core.HttpTransport
import io.github.ferdiumandroid.core.RecipeConfig
import io.github.ferdiumandroid.core.RecipeStore
import java.io.File
import java.util.concurrent.Executors

/**
 * Android-Hülle um [RecipeStore] (core): legt die Rezepte im privaten Speicher
 * (`files/recipes/<id>/`) ab und holt Server-Anmeldung und Rezeptquelle aus
 * den [SettingsStore]. Die eigentliche Logik (Quellen, Sperren, Nachladen)
 * steckt im core-Modul und ist dort getestet.
 */
class RecipeRepository(
    context: Context,
    settings: SettingsStore,
    transport: HttpTransport,
) {
    private val store = RecipeStore(
        root = File(context.filesDir, "recipes"),
        transport = transport,
        serverLogin = { settings.token?.takeIf { it.isNotBlank() }?.let { settings.serverUrl to it } },
        recipeBaseUrl = { settings.recipeBaseUrl },
        // Ein Thread genügt: Nachladen fehlender Rezeptdateien ist selten.
        background = Executors.newSingleThreadExecutor { r -> Thread(r, "recipe-fetch").apply { isDaemon = true } },
    )

    /** Kurz, ohne Netz – auch auf dem Main-Thread erlaubt. */
    fun config(id: String): RecipeConfig? = store.config(id)

    /** Kurz, ohne Netz – auch auf dem Main-Thread erlaubt. */
    fun webviewJs(id: String): String? = store.webviewJs(id)

    /** Liegt die Datei im installierten Rezept (z. B. `darkmode.css`)? Kurz, ohne Netz. */
    fun hasFile(id: String, name: String): Boolean = store.hasFile(id, name)

    /** Liefert die Konfiguration; installiert das Rezept bei Bedarf. Blockiert! */
    @WorkerThread
    fun ensure(id: String): RecipeConfig = store.ensure(id)

    /** Erzwingt Neu-Download (z. B. nach „Rezepte aktualisieren“). Blockiert! */
    @WorkerThread
    fun install(id: String) = store.install(id)

    /** Für die JS-Brücke: geht nie ins Netz, fehlende Dateien kommen im Hintergrund. */
    fun readText(id: String, relativePath: String): String? = store.readText(id, relativePath)

    /** Wie [readText], lädt Fehlendes aber sofort. Blockiert (Netz)! Für das Rezept-Icon. */
    @WorkerThread
    fun readTextOrFetch(id: String, relativePath: String): String? = store.readTextOrFetch(id, relativePath)

    fun clearCache() = store.clearCache()
}
