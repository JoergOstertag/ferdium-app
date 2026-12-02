package io.github.ferdiumandroid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import com.caverock.androidsvg.SVG
import io.github.ferdiumandroid.core.IconCache
import io.github.ferdiumandroid.core.IconSource
import io.github.ferdiumandroid.core.ServiceConfig
import io.github.ferdiumandroid.core.ServiceIcons
import java.io.File
import java.util.concurrent.Executor

/**
 * Lädt die Tab-Icons der Dienste (TODO 1) – Auswahl siehe [ServiceIcons].
 *
 * - Netz und Dekodieren laufen auf [io] (nie im Main-Thread); das Ergebnis
 *   kommt per [load]-Callback im Main-Thread an.
 * - Fertige Bitmaps (klein, [sizePx]) liegen in einem Speicher-Cache; beim
 *   Neuaufbau der Tabs ist das Icon dadurch sofort da, ohne Flackern.
 * - Bilder aus dem Netz landen zusätzlich im Dateicache [IconCache]
 *   (`files/icons/`), damit sie offline und nach Neustart sofort erscheinen.
 * - Rezept-Icons sind SVG und werden mit AndroidSVG gezeichnet.
 */
class IconLoader(
    filesDir: File,
    private val recipes: RecipeRepository,
    transport: io.github.ferdiumandroid.core.HttpTransport,
    private val io: Executor,
    private val sizePx: Int,
) {
    private val files = IconCache(File(filesDir, "icons"), transport)
    private val memory = LruCache<IconSource, Bitmap>(64)
    private val main = Handler(Looper.getMainLooper())

    /** Quellen, die gerade geladen werden → Callbacks sammeln statt doppelt laden. */
    private val pending = HashMap<IconSource, MutableList<(Bitmap?) -> Unit>>()

    /** Icon-Quelle eines Dienstes; die Dienst-Adresse braucht nur die Favicon-Variante. */
    fun sourceFor(service: ServiceConfig): IconSource {
        val url = recipes.config(service.recipeId)?.resolveUrl(service.team, service.customUrl)
        return ServiceIcons.sourceFor(service, url)
    }

    /** Sofort verfügbares Icon aus dem Speicher-Cache oder `null`. */
    @MainThread
    fun cached(service: ServiceConfig): Bitmap? = memory.get(sourceFor(service))

    /**
     * Lädt das Icon und ruft [onLoaded] im Main-Thread auf (`null` = kein Icon).
     * Liegt es schon im Speicher, geschieht das sofort (synchron).
     */
    @MainThread
    fun load(service: ServiceConfig, onLoaded: (Bitmap?) -> Unit) {
        val src = sourceFor(service)
        memory.get(src)?.let { onLoaded(it); return }
        pending[src]?.let { it += onLoaded; return }
        pending[src] = mutableListOf(onLoaded)
        io.execute {
            val bmp = runCatching { decode(src) }.getOrNull()
            main.post {
                if (bmp != null) memory.put(src, bmp)
                pending.remove(src)?.forEach { it(bmp) }
            }
        }
    }

    /**
     * Entfernt Icons aus dem Dateicache, die keiner der [services] mehr nutzt
     * (z. B. nach einem Sync mit neuem Icon vom Desktop). Läuft auf [io].
     */
    @MainThread
    fun prune(services: List<ServiceConfig>) {
        val urls = services.map { sourceFor(it) }.filterIsInstance<IconSource.Remote>().map { it.url }
        io.execute { runCatching { files.retainOnly(urls) } }
    }

    @WorkerThread
    private fun decode(src: IconSource): Bitmap? = when (src) {
        is IconSource.Remote -> files.load(src.url)?.let { decodeBitmap(it) }
        is IconSource.Recipe -> recipes.readTextOrFetch(src.recipeId, ServiceIcons.RECIPE_ICON)?.let { renderSvg(it) }
    }

    /** PNG/JPG/ICO… auf [sizePx] verkleinert (spart Speicher bei großen Uploads). */
    private fun decodeBitmap(data: ByteArray): Bitmap? {
        val raw = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null
        if (raw.width == sizePx && raw.height == sizePx) return raw
        return Bitmap.createScaledBitmap(raw, sizePx, sizePx, true).also { if (it !== raw) raw.recycle() }
    }

    /** Zeichnet ein SVG quadratisch in [sizePx]. */
    private fun renderSvg(text: String): Bitmap? {
        val svg = SVG.getFromString(text)
        // Ohne viewBox ließe sich das Bild nicht skalieren → aus Breite/Höhe bilden.
        if (svg.documentViewBox == null && svg.documentWidth > 0 && svg.documentHeight > 0) {
            svg.setDocumentViewBox(0f, 0f, svg.documentWidth, svg.documentHeight)
        }
        svg.setDocumentWidth(sizePx.toFloat())
        svg.setDocumentHeight(sizePx.toFloat())
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        svg.renderToCanvas(Canvas(bmp))
        return bmp
    }
}
