package io.github.ferdiumandroid

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.View
import androidx.annotation.WorkerThread
import androidx.core.content.FileProvider
import io.github.ferdiumandroid.core.Screenshots
import java.io.File
import java.io.IOException

/**
 * Bildschirmfoto des sichtbaren Dienstes – zum Teilen (Messenger, Mail,
 * Quick Share …) oder Speichern unter „Bilder/Ferdium“. Hauptzweck: einen
 * QR-Code an einen PC geben und dort mit der Ziel-App auf DIESEM Handy scannen.
 *
 * Aufnahme per [PixelCopy] (ab API 26): kopiert die tatsächlich angezeigten
 * Pixel des Fensters. `View.draw()` auf eine Bitmap würde bei der
 * hardwarebeschleunigten WebView Canvas-/WebGL-Inhalte (WhatsApp zeichnet
 * seinen QR-Code in ein `<canvas>`) teils leer lassen.
 */
object ScreenshotHelper {

    /** Nimmt den sichtbaren Bereich von [view] auf; [done] im Main-Thread (`null` = Fehler). */
    fun capture(activity: Activity, view: View, done: (Bitmap?) -> Unit) {
        if (view.width <= 0 || view.height <= 0 || !view.isAttachedToWindow) return done(null)
        val loc = IntArray(2).also { view.getLocationInWindow(it) }
        val rect = android.graphics.Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(activity.window, rect, bmp, { result ->
                done(if (result == PixelCopy.SUCCESS) bmp else null.also { bmp.recycle() })
            }, Handler(Looper.getMainLooper()))
        } catch (e: IllegalArgumentException) {
            // Fenster noch ohne Oberfläche (z. B. gerade im Aufbau).
            bmp.recycle()
            done(null)
        }
    }

    /**
     * Legt das Bild im geteilten Cache-Ordner ab und liefert den Teilen-Intent.
     * Räumt dabei geteilte Bilder älter als [Screenshots.SHARE_MAX_AGE_MS] weg
     * (sie enthalten Chat-Inhalte bzw. einen Anmeldecode).
     */
    @WorkerThread
    fun prepareShare(ctx: Context, bmp: Bitmap, fileName: String): Intent {
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val existing = dir.listFiles().orEmpty().associate { it.name to it.lastModified() }
        Screenshots.stale(existing, now).forEach { File(dir, it).delete() }
        val file = File(dir, fileName)
        file.outputStream().use { if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG") }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            // ClipData sorgt dafür, dass die Leseberechtigung auch über den Chooser hinweg gilt.
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, null)
    }

    /**
     * Speichert als PNG: Android 10+ in „Bilder/Ferdium“ (MediaStore, ohne
     * Berechtigung, sofort in der Galerie); Android 8/9 im App-Bilderordner
     * (öffentlich bräuchte dort eine Speicherberechtigung).
     * @return angezeigter Speicherort. Wirft [IOException].
     */
    @WorkerThread
    fun save(ctx: Context, bmp: Bitmap, fileName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            val relative = Environment.DIRECTORY_PICTURES + "/" + Screenshots.FOLDER
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, relative)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("MediaStore hat keinen Eintrag angelegt")
            try {
                resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    ?: throw IOException("Ausgabe nicht offen")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e as? IOException ?: IOException(e)
            }
            return "$relative/$fileName"
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: throw IOException("Kein Speicher"), Screenshots.FOLDER)
        dir.mkdirs()
        val file = File(dir, fileName)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }
}
