package io.github.ferdiumandroid.core

import java.security.MessageDigest
import java.util.Base64

/**
 * Passwort-Hashing exakt wie in der Ferdium-Desktop-App.
 *
 * Ferdium schickt das Klartext-Passwort nie zum Server, sondern
 * `base64(sha256(passwort))` (siehe ferdium-app `src/helpers/password-helpers.ts`).
 * Beim Login wird daraus ein HTTP-Basic-Header `email:hash` gebaut
 * (siehe `ServerApi.login`). Nur wenn wir das byte-genau nachbauen, akzeptiert
 * ein bestehendes Ferdium-Konto die Anmeldung der Android-App.
 */
object PasswordHash {

    /** SHA-256 über die UTF-8-Bytes des Passworts, Base64-kodiert (mit Padding). */
    fun hash(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    /** Vollständiger Wert für den `Authorization`-Header des Login-Requests. */
    fun basicAuthHeader(email: String, password: String): String {
        val raw = "$email:${hash(password)}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.getEncoder().encodeToString(raw)
    }
}
