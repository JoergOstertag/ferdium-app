package io.github.ferdiumandroid

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.WorkerThread
import io.github.ferdiumandroid.core.Downloads
import java.io.File
import java.io.IOException

/**
 * Speichert Bytes aus `blob:`/`data:`-Downloads (siehe [Downloads]) als Datei.
 *
 * - Android 10+: über MediaStore in den öffentlichen Ordner „Download“ – ohne
 *   Berechtigung; der Dateimanager zeigt die Datei sofort, gleichnamige Dateien
 *   nummeriert Android selbst.
 * - Android 8/9: in den App-Ordner `Android/data/<paket>/files/Download`
 *   (öffentlicher Ordner bräuchte WRITE_EXTERNAL_STORAGE) und beim
 *   DownloadManager als fertiger Download eintragen → Benachrichtigung zum Öffnen.
 */
object DownloadSaver {

    /** @return angezeigter Dateiname. Wirft [IOException] bei Fehlern. Nicht im Main-Thread aufrufen. */
    @WorkerThread
    fun save(ctx: Context, fileName: String, mime: String?, data: ByteArray): String {
        val type = mime?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveMediaStore(ctx, fileName, type, data)
        else saveLegacy(ctx, fileName, type, data)
    }

    private fun saveMediaStore(ctx: Context, fileName: String, type: String, data: ByteArray): String {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, type)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            // Bis zum Ende „ausstehend“: Andere Apps sehen keine halbe Datei.
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore hat keinen Eintrag angelegt")
        try {
            resolver.openOutputStream(uri)?.use { it.write(data) } ?: throw IOException("Ausgabe nicht offen")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) } // keine halbe Datei zurücklassen
            throw e as? IOException ?: IOException(e)
        }
        return fileName
    }

    @Suppress("DEPRECATION") // addCompletedDownload ist erst ab Android 10 veraltet; hier nur 8/9.
    private fun saveLegacy(ctx: Context, fileName: String, type: String, data: ByteArray): String {
        val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: throw IOException("Kein externer Speicher")
        dir.mkdirs()
        val name = Downloads.uniqueName(fileName) { File(dir, it).exists() }
        val file = File(dir, name)
        file.writeBytes(data)
        runCatching {
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager)
                .addCompletedDownload(name, name, true, type, file.absolutePath, file.length(), true)
        }
        return name
    }
}
