package io.github.ferdiumandroid.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Ein einfacher, plattformneutraler HTTP-Request. */
data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
)

/** Antwort mit Statuscode und rohem Body (auch bei Fehlern befüllt). */
class HttpResponse(val code: Int, val body: ByteArray) {
    val ok: Boolean get() = code in 200..299
    fun text(): String = body.toString(Charsets.UTF_8)
}

/**
 * Abstraktion über den HTTP-Client.
 *
 * Damit lässt sich [FerdiumApi] in Unit-Tests ohne Netzwerk prüfen
 * (Fake-Transport), während auf Android [UrlConnectionTransport] läuft.
 */
fun interface HttpTransport {
    fun execute(request: HttpRequest): HttpResponse
}

/**
 * Transport auf Basis von [HttpURLConnection] – auf JVM und Android vorhanden,
 * daher keine zusätzliche Bibliothek (OkHttp o. Ä.) nötig.
 *
 * Wichtig: Muss auf Android außerhalb des Main-Threads aufgerufen werden.
 */
class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    /** Obergrenze gegen Speicherprobleme bei unerwartet großen Antworten. */
    private val maxBodyBytes: Int = 20 * 1024 * 1024,
) : HttpTransport {

    override fun execute(request: HttpRequest): HttpResponse {
        val conn = URI(request.url).toURL().openConnection() as HttpURLConnection
        try {
            conn.requestMethod = request.method
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = true
            request.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (request.body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(request.body) }
            }
            val code = conn.responseCode
            // Bei Fehlercodes liefert getInputStream eine Exception – der Body steckt im errorStream.
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val bytes = stream?.use { readLimited(it) } ?: ByteArray(0)
            return HttpResponse(code, bytes)
        } finally {
            conn.disconnect()
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBodyBytes) throw IllegalStateException("Antwort größer als $maxBodyBytes Bytes")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
