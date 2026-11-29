package io.github.ferdiumandroid.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Minimaler `.tar.gz`-Entpacker für Ferdium-Rezeptpakete.
 *
 * Android hat GZIP an Bord, aber keinen TAR-Leser; eine komplette Bibliothek
 * (commons-compress) wäre für ein paar KB Rezeptdaten überdimensioniert.
 * Unterstützt: ustar-Dateien, `prefix`-Feld, GNU-Langnamen (`L`),
 * PAX-Header (`x`/`g`, `path=`). Verzeichnisse/Links werden übersprungen.
 *
 * Sicherheit: Einträge mit absoluten Pfaden oder `..` werden verworfen
 * („Zip-Slip“), Größenlimits verhindern Speicherprobleme.
 */
object TarGz {
    private const val BLOCK = 512

    /** @return relativer Pfad → Dateiinhalt */
    fun extract(gz: ByteArray, maxTotalBytes: Long = 10L * 1024 * 1024): Map<String, ByteArray> =
        extractTar(GZIPInputStream(ByteArrayInputStream(gz)), maxTotalBytes)

    fun extractTar(input: InputStream, maxTotalBytes: Long = 10L * 1024 * 1024): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        val header = ByteArray(BLOCK)
        var total = 0L
        var pendingLongName: String? = null
        var pendingPaxPath: String? = null

        while (true) {
            if (!readFully(input, header)) break
            if (header.all { it == 0.toByte() }) break // Ende-Markierung

            val size = parseOctal(header, 124, 12)
            if (size < 0 || size > maxTotalBytes) throw IllegalArgumentException("Ungültige Eintragsgröße $size")
            val type = header[156].toInt().toChar()
            val data = readData(input, size)
            total += size
            if (total > maxTotalBytes) throw IllegalArgumentException("Archiv zu groß")

            when (type) {
                'L' -> { pendingLongName = cString(data, 0, data.size); continue }
                'x' -> { pendingPaxPath = parsePaxPath(data); continue }
                'g' -> continue
            }

            val name = pendingLongName ?: pendingPaxPath ?: run {
                val n = cString(header, 0, 100)
                val prefix = cString(header, 345, 155)
                if (prefix.isNotEmpty()) "$prefix/$n" else n
            }
            pendingLongName = null
            pendingPaxPath = null

            // Nur reguläre Dateien ('0' oder altes NUL).
            if (type != '0' && type != '\u0000') continue
            val clean = sanitize(name) ?: continue
            files[clean] = data
        }
        return files
    }

    /**
     * Normalisiert einen Archivpfad; `null` = unsicher/leer → verwerfen.
     * Ferdium-Pakete enthalten Dateien teils als `./webview.js`.
     */
    fun sanitize(path: String): String? {
        val p = path.replace('\\', '/').removePrefix("./").trim('/')
        if (p.isEmpty() || path.startsWith("/")) return null
        val parts = p.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." } || parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    private fun readData(input: InputStream, size: Long): ByteArray {
        val out = ByteArray(size.toInt())
        if (!readFully(input, out)) throw EOFException("Archiv abgeschnitten")
        val pad = ((BLOCK - (size % BLOCK)) % BLOCK).toInt()
        if (pad > 0) readFully(input, ByteArray(pad))
        return out
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) {
                if (off == 0) return false
                throw EOFException("Archiv abgeschnitten")
            }
            off += n
        }
        return true
    }

    private fun parseOctal(b: ByteArray, off: Int, len: Int): Long {
        val s = cString(b, off, len).trim()
        if (s.isEmpty()) return 0
        return s.toLongOrNull(8) ?: -1
    }

    private fun cString(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && end < b.size && b[end] != 0.toByte()) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    /** PAX-Datensätze haben die Form `"<len> key=value\n"`. */
    private fun parsePaxPath(data: ByteArray): String? =
        String(data, Charsets.UTF_8).lineSequence()
            .map { it.substringAfter(' ', "") }
            .firstOrNull { it.startsWith("path=") }
            ?.removePrefix("path=")

    /** Nur für Tests: erzeugt ein einfaches ustar-Archiv (unkomprimiert). */
    internal fun buildTar(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val h = ByteArray(BLOCK)
            name.toByteArray().copyInto(h, 0)
            "0000644".toByteArray().copyInto(h, 100)
            String.format("%011o", data.size).toByteArray().copyInto(h, 124)
            h[156] = '0'.code.toByte()
            "ustar".toByteArray().copyInto(h, 257)
            // Prüfsumme: Feld zunächst mit Leerzeichen, dann Summe aller Bytes.
            for (i in 148 until 156) h[i] = ' '.code.toByte()
            val sum = h.sumOf { it.toInt() and 0xff }
            String.format("%06o\u0000 ", sum).toByteArray().copyInto(h, 148)
            out.write(h)
            out.write(data)
            val pad = (BLOCK - data.size % BLOCK) % BLOCK
            out.write(ByteArray(pad))
        }
        out.write(ByteArray(BLOCK * 2))
        return out.toByteArray()
    }
}
