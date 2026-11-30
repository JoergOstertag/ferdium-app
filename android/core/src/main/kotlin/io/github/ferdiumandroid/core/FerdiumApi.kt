package io.github.ferdiumandroid.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Fehler vom Ferdium-Server mit HTTP-Code und (falls vorhanden) Server-Meldung. */
class FerdiumApiException(val code: Int, message: String) : Exception(message)

/**
 * Minimaler Client für die Ferdium-Server-API (`/v1`), kompatibel zu
 * api.ferdium.org und selbst gehosteten ferdium-server-Instanzen.
 *
 * Verwendete Endpunkte (wie ferdium-app `src/api/server/ServerApi.ts`):
 *  - `POST /v1/auth/login`        Basic-Auth `email:sha256b64(pw)` → `{token}`
 *  - `GET  /v1/me/services`       Dienstliste des Kontos (Bearer-Token)
 *  - `GET  /v1/recipes`           verfügbare Rezepte
 *  - `GET  /v1/recipes/download/{id}` Rezept als `.tar.gz`
 *
 * Alle Methoden blockieren → auf Android nur aus einem Hintergrund-Thread aufrufen.
 */
class FerdiumApi(
    serverUrl: String,
    private val transport: HttpTransport,
    var token: String? = null,
    private val appVersion: String = "0.1.0",
) {
    /** Basis inkl. `/v1`, ohne abschließenden Slash. */
    val apiBase: String = normalizeApiBase(serverUrl)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Meldet an und gibt das Token zurück (wird zusätzlich in [token] gespeichert). */
    fun login(email: String, password: String): String {
        val res = send(
            HttpRequest(
                method = "POST",
                url = "$apiBase/auth/login",
                headers = baseHeaders() + ("Authorization" to PasswordHash.basicAuthHeader(email.trim(), password)),
                body = ByteArray(0),
            ),
        )
        val obj = json.parseToJsonElement(res.text()) as? JsonObject
        val t = obj?.str("token") ?: throw FerdiumApiException(res.code, "Server lieferte kein Token")
        token = t
        return t
    }

    /** Dienste des angemeldeten Kontos. */
    fun services(): List<ServiceConfig> =
        ServiceJson.parseServerList(send(authed("GET", "$apiBase/me/services")).text())

    /** Alle Rezepte des Servers (für die Auswahl „Dienst hinzufügen“). */
    fun recipes(): List<RecipePreview> =
        RecipePreviews.parse(send(authed("GET", "$apiBase/recipes")).text())

    /** Rezeptpaket als rohe `.tar.gz`-Bytes. */
    fun downloadRecipe(recipeId: String): ByteArray {
        require(RECIPE_ID.matches(recipeId)) { "Ungültige Rezept-ID: $recipeId" }
        return send(authed("GET", "$apiBase/recipes/download/$recipeId")).body
    }

    private fun authed(method: String, url: String): HttpRequest {
        val t = token ?: throw FerdiumApiException(401, "Nicht angemeldet")
        return HttpRequest(method, url, baseHeaders() + ("Authorization" to "Bearer $t"))
    }

    /** Header wie die Desktop-App, damit der Server die Anfrage gleich behandelt. */
    private fun baseHeaders() = mapOf(
        "Content-Type" to "application/json",
        "Accept" to "application/json",
        "X-Franz-Source" to "android",
        "X-Franz-Version" to appVersion,
        "X-Franz-platform" to "android",
    )

    private fun send(req: HttpRequest): HttpResponse {
        val res = transport.execute(req)
        if (!res.ok) throw FerdiumApiException(res.code, errorMessage(res))
        return res
    }

    /** Liest `message` aus einer JSON-Fehlerantwort, sonst einen generischen Text. */
    private fun errorMessage(res: HttpResponse): String {
        val msg = runCatching { (json.parseToJsonElement(res.text()) as? JsonObject)?.str("message") }.getOrNull()
        return when {
            msg != null -> msg
            res.code == 401 -> "Anmeldung fehlgeschlagen (E-Mail oder Passwort falsch)"
            else -> "Serverfehler HTTP ${res.code}"
        }
    }

    companion object {
        const val DEFAULT_SERVER = "https://api.ferdium.org"

        /** Rezept-IDs: Buchstaben, Ziffern, `-`, `_`, `.` (nicht am Anfang) – schützt vor Pfad-Tricks. */
        val RECIPE_ID = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$")

        /**
         * `https://srv/` → `https://srv/v1`; `https://srv/v1/` → `https://srv/v1`.
         * Ohne Schema wird `https://` ergänzt.
         */
        fun normalizeApiBase(serverUrl: String): String {
            var u = RecipeConfig.normalizeUrl(serverUrl.ifBlank { DEFAULT_SERVER }).trimEnd('/')
            if (!u.endsWith("/v1")) u = "$u/v1"
            return u
        }
    }
}
