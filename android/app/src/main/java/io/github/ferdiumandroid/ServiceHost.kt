package io.github.ferdiumandroid

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Message
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.ferdiumandroid.core.Badge
import io.github.ferdiumandroid.core.DarkMode
import io.github.ferdiumandroid.core.Downloads
import io.github.ferdiumandroid.core.LinkAction
import io.github.ferdiumandroid.core.LinkPolicy
import io.github.ferdiumandroid.core.Profiles
import io.github.ferdiumandroid.core.RecipeConfig
import io.github.ferdiumandroid.core.ServiceConfig
import io.github.ferdiumandroid.core.UserAgents
import io.github.ferdiumandroid.core.WebviewShim

/** Was ein Dienst von der Activity braucht (Dialoge, Berechtigungen, UI-Updates). */
interface HostCallbacks {
    fun onShowFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean
    fun onWebPermissionRequest(host: ServiceHost, request: PermissionRequest)
    fun showPopup(host: ServiceHost, popup: WebView)
    fun closePopup(popup: WebView)
    fun onRendererGone(host: ServiceHost)

    /** Die Seite wollte ohne Antippen eine andere App öffnen (siehe [LinkAction.BLOCKED_APP_LINK]). */
    fun onAppLinkBlocked(host: ServiceHost, url: String)
}

/**
 * Eine laufende Dienst-WebView – entspricht einem `<webview>` in Ferdium.
 *
 * - eigenes WebView-Profil je Dienst (wenn vom System-WebView unterstützt),
 *   dadurch getrennte Cookies → z. B. zwei WhatsApp-Konten möglich
 * - Ferdium-Shim wird bei Dokumentstart eingeschleust, danach das Rezept
 * - Kontext ist ein [MutableContextWrapper]: an die Activity gebunden, solange
 *   sie existiert, sonst an die Application (WebView überlebt die Activity)
 */
@SuppressLint("SetJavaScriptEnabled")
class ServiceHost(
    val app: FerdiumApp,
    service: ServiceConfig,
    val recipe: RecipeConfig,
    val url: String,
) {
    var service: ServiceConfig = service
        private set

    private val contextWrapper = MutableContextWrapper(app)
    val webView: WebView = WebView(contextWrapper)
    var callbacks: HostCallbacks? = null
    var dialogTitle: String? = null
        internal set

    private val profileName = profileNameFor(service.id)
    private val usesProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    private val documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    /**
     * Soll der Dienst gerade dunkel sein? Liest die Brücke beim Laden jeder Seite
     * (`isDarkMode`, WebView-Hintergrundthread) → `@Volatile`. Geändert nur über
     * [refreshDarkMode] auf dem Main-Thread.
     */
    @Volatile
    var darkMode: Boolean = DarkMode.isActive(app.isSystemNightMode(), service)
        private set

    private val shimJs = WebviewShim.shim(service, url, darkMode)

    /**
     * Einmal-Tokens laufender blob:/data:-Downloads. Die Brücke ist für jede
     * Seite (auch Werbe-iframes) erreichbar; gespeichert wird nur, was die App
     * selbst per [startInPageDownload] angefordert hat. Thread-sicher, weil die
     * Brücke auf einem WebView-Hintergrundthread läuft.
     */
    private val downloadNonces: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    init {
        // Profil MUSS vor jeder anderen Nutzung der WebView gesetzt werden.
        if (usesProfile) {
            ProfileStore.getInstance().getOrCreateProfile(profileName)
            WebViewCompat.setProfile(webView, profileName)
        }
        configure()
        applyAlgorithmicDarkening(DarkMode.allowAlgorithmic(darkMode, darkStrategy()))
        webView.loadUrl(url)
    }

    /** Konfigurationsänderungen, die ohne Neuaufbau gehen (Name, Stumm, …). */
    fun updateService(newService: ServiceConfig) {
        service = newService
        refreshDarkMode() // Schalter „Dunkles Design“ des Dienstes kann sich geändert haben
    }

    /**
     * Dark Mode an System-Nachtmodus und Dienst-Einstellung angleichen, ohne die
     * Seite neu zu laden: Rezept per `__ferdiumSetDark` umschalten (Handler bzw.
     * darkmode.css), sonst algorithmisches Abdunkeln. Main-Thread.
     */
    fun refreshDarkMode() {
        val on = DarkMode.isActive(app.isSystemNightMode(), service)
        val changed = on != darkMode
        darkMode = on
        applyAlgorithmicDarkening(DarkMode.allowAlgorithmic(on, darkStrategy()))
        if (changed) webView.evaluateJavascript("window.__ferdiumSetDark && window.__ferdiumSetDark($on)", null)
    }

    /** Vom Rezept über `config.enableDarkMode()`/`disableDarkMode()` (Desktop: Dark Reader). */
    internal fun onRecipeAlgorithmicDarkening(on: Boolean) = applyAlgorithmicDarkening(on && darkMode)

    private fun darkStrategy() = DarkMode.strategy(
        app.recipes.webviewJs(recipe.id),
        app.recipes.hasFile(recipe.id, DarkMode.CSS_FILE),
    )

    /**
     * Algorithmisches Abdunkeln (ab Android 13 bzw. aktueller System-WebView).
     * Wirkt nur, wenn das App-Theme dunkel ist (DayNight im Nachtmodus), und lässt
     * Seiten mit eigenem dunklem Farbschema unverändert. Ältere WebViews: nichts.
     */
    private fun applyAlgorithmicDarkening(allow: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, allow)
        }
    }

    /** Muss sich die WebView für [other] neu aufbauen (URL/UA geändert)? */
    fun needsRebuild(other: ServiceConfig, otherUrl: String?): Boolean =
        otherUrl != url || other.useDesktopUserAgent != service.useDesktopUserAgent || other.recipeId != service.recipeId

    private fun cookieManager(): CookieManager =
        if (usesProfile) WebViewCompat.getProfile(webView).cookieManager else CookieManager.getInstance()

    private fun configure() {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            // Desktop-Seiten auf dem Handy lesbar machen: Übersicht + Zoom.
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (service.useDesktopUserAgent) {
                userAgentString = UserAgents.desktopFrom(WebSettings.getDefaultUserAgent(app))
            }
        }
        // Der Header verrät die App-Paket-ID; manche Dienste blocken WebViews daran.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
        cookieManager().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.addJavascriptInterface(FerdiumJsBridge(this), WebviewShim.BRIDGE_NAME)
        if (documentStartSupported) {
            WebViewCompat.addDocumentStartJavaScript(webView, shimJs, setOf("*"))
        }

        webView.webViewClient = MainClient()
        webView.webChromeClient = ChromeClient()
        webView.setDownloadListener { dlUrl, userAgent, contentDisposition, mimeType, _ ->
            startDownload(dlUrl, userAgent, contentDisposition, mimeType)
        }
    }

    /** Shim (falls nicht per Document-Start) und Rezept einspielen. */
    private fun injectRecipe(view: WebView) {
        if (!documentStartSupported) view.evaluateJavascript(shimJs, null)
        val code = app.recipes.webviewJs(recipe.id) ?: return
        view.evaluateJavascript(WebviewShim.wrapRecipe(code), null)
    }

    private inner class MainClient : WebViewClient() {
        override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
            if (!documentStartSupported) view.evaluateJavascript(shimJs, null)
        }

        override fun onPageFinished(view: WebView, pageUrl: String?) {
            injectRecipe(view)
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val target = request.url.toString()
            // Server-Weiterleitungen (isRedirect) bleiben im Dienst, nur echte Klicks gehen raus.
            // Links in andere Apps (slack://, msteams: …) nur nach Antippen – sonst
            // springt man bei installierter Ziel-App mitten im Login in diese.
            return when (LinkPolicy.decide(url, target, request.isRedirect, request.hasGesture())) {
                LinkAction.STAY -> false
                LinkAction.EXTERNAL -> { openExternal(target); true }
                LinkAction.BLOCKED_APP_LINK -> { appLinkBlocked(target); true }
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Ohne Behandlung würde die ganze App abstürzen.
            Log.w(TAG, "Renderer von ${service.name} beendet (crash=${detail.didCrash()})")
            callbacks?.onRendererGone(this@ServiceHost) ?: app.hosts.remove(service.id)?.destroy()
            return true
        }
    }

    private inner class ChromeClient : WebChromeClient() {
        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean = callbacks?.onShowFileChooser(filePathCallback, fileChooserParams) ?: false

        override fun onPermissionRequest(request: PermissionRequest) {
            val cb = callbacks
            if (cb == null) request.deny() else cb.onWebPermissionRequest(this@ServiceHost, request)
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            val popup = createPopup(isUserGesture)
            (resultMsg.obj as WebView.WebViewTransport).webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
            if (msg.message().contains("[Ferdium]")) Log.d(TAG, "${service.name}: ${msg.message()}")
            return true
        }
    }

    /**
     * `window.open`/`target=_blank`: Ein unsichtbares Popup fängt die erste URL ab.
     * Externe Ziele → System-Browser; interne (z. B. OAuth-Login) → Popup-Dialog.
     */
    private fun createPopup(isUserGesture: Boolean): WebView {
        val popup = WebView(contextWrapper)
        if (usesProfile) WebViewCompat.setProfile(popup, profileName) // gleiches Profil wie Opener: Pflicht
        popup.settings.javaScriptEnabled = true
        popup.settings.domStorageEnabled = true
        popup.settings.userAgentString = webView.settings.userAgentString
        var decided = false
        popup.webViewClient = object : WebViewClient() {
            fun decide(target: String): Boolean {
                if (decided) return false
                if (!(target.startsWith("http://") || target.startsWith("https://"))) {
                    // window.open("slack://…") u. Ä.: gleiche Regel wie im Haupt-Frame,
                    // Geste aus onCreateWindow. about:blank & Co. bleiben unbeachtet.
                    val action = LinkPolicy.decide(url, target, hasGesture = isUserGesture)
                    if (action == LinkAction.STAY) return false
                    decided = true
                    if (action == LinkAction.EXTERNAL) openExternal(target) else appLinkBlocked(target)
                    popup.stopLoading()
                    android.os.Handler(android.os.Looper.getMainLooper()).post { popup.destroy() }
                    return true
                }
                decided = true
                return if (LinkPolicy.shouldOpenExternally(url, target)) {
                    openExternal(target)
                    popup.stopLoading()
                    // Nicht innerhalb des eigenen Callbacks zerstören → nachgelagert.
                    android.os.Handler(android.os.Looper.getMainLooper()).post { popup.destroy() }
                    true
                } else {
                    val cb = callbacks
                    if (cb == null) {
                        // Keine Activity da (App im Hintergrund): Popup kann nicht
                        // angezeigt werden → verwerfen statt als unsichtbare WebView zu lecken.
                        popup.stopLoading()
                        android.os.Handler(android.os.Looper.getMainLooper()).post { popup.destroy() }
                        true
                    } else {
                        cb.showPopup(this@ServiceHost, popup)
                        false
                    }
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                decide(request.url.toString())

            override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
                if (pageUrl != null) decide(pageUrl)
            }
        }
        popup.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView) {
                callbacks?.closePopup(window)
            }
        }
        return popup
    }

    /** Rezept-Badge übernehmen (Main-Thread). */
    internal fun onBadge(badge: Badge) = app.updateBadge(service.id, badge)

    /** Webseiten-Benachrichtigung → Android-Benachrichtigung, wenn sinnvoll. */
    internal fun onNotification(title: String, body: String, tag: String) {
        if (!service.wantsNotifications) return
        // Kein Hinweis, wenn man den Dienst gerade ohnehin vor Augen hat.
        if (app.foregroundServiceId == service.id) return
        Notifications.showMessage(app, service, title, body, tag)
    }

    /** Blockierten App-Link melden; ohne Activity (Hintergrund) nur protokollieren. */
    private fun appLinkBlocked(target: String) {
        Log.i(TAG, "${service.name}: App-Link ohne Antippen blockiert (${target.substringBefore(':')}:)")
        callbacks?.onAppLinkBlocked(this, target)
    }

    fun openExternal(target: String?) {
        if (target.isNullOrBlank()) return
        // Die Webseite kann hier beliebige URLs hineinreichen (Ferdium.openNewWindow,
        // shell.openExternal). file:/content:/javascript: … nie an andere Apps geben.
        if (!LinkPolicy.isAllowedExternalUrl(target)) {
            Log.w(TAG, "Externe URL mit unzulässigem Schema verworfen")
            return
        }
        val ctx: Context = contextWrapper.baseContext
        val intent = try {
            if (target.startsWith("intent:")) {
                // intent://-Links sicher auflösen: keine expliziten Komponenten zulassen.
                Intent.parseUri(target, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(target))
            }
        } catch (e: Exception) {
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(app, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        } catch (e: RuntimeException) {
            // z. B. SecurityException einer Ziel-App, die nicht exportiert ist –
            // ein Link aus einer Webseite darf die App nicht abstürzen lassen.
            Log.w(TAG, "Link konnte nicht geöffnet werden: ${e.javaClass.simpleName}")
            Toast.makeText(app, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun startDownload(dlUrl: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        if (Downloads.needsInPageFetch(dlUrl)) {
            startInPageDownload(dlUrl)
            return
        }
        if (!dlUrl.startsWith("http")) {
            // Andere Schemata (ftp:, filesystem: …) kann weder DownloadManager noch fetch.
            Toast.makeText(app, R.string.download_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        val fileName = URLUtil.guessFileName(dlUrl, contentDisposition, mimeType)
        val request = DownloadManager.Request(Uri.parse(dlUrl)).apply {
            setMimeType(mimeType)
            cookieManager().getCookie(dlUrl)?.let { addRequestHeader("Cookie", it) }
            userAgent?.let { addRequestHeader("User-Agent", it) }
            setTitle(fileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Ab Android 10 darf der DownloadManager ohne Berechtigung nach „Download“.
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            } else {
                // Android 8/9: der öffentliche Ordner verlangt WRITE_EXTERNAL_STORAGE
                // (sonst SecurityException → Absturz). App-eigener Ordner geht ohne;
                // die Datei ist über die Download-Benachrichtigung erreichbar.
                setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, fileName)
            }
        }
        try {
            (app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(app, app.getString(R.string.download_started, fileName), Toast.LENGTH_SHORT).show()
        } catch (e: RuntimeException) {
            // z. B. DownloadManager deaktiviert oder kein externer Speicher eingehängt.
            Log.w(TAG, "Download fehlgeschlagen: ${e.javaClass.simpleName}")
            Toast.makeText(app, R.string.download_failed, Toast.LENGTH_LONG).show()
        }
    }

    /**
     * blob:/data:-Download: existiert nur im Speicher der Seite, also dort per
     * Skript auslesen; das Ergebnis kommt über [FerdiumJsBridge.saveDownload].
     */
    private fun startInPageDownload(dlUrl: String) {
        if (downloadNonces.size >= MAX_PENDING_DOWNLOADS) downloadNonces.clear() // nie beantwortete verwerfen
        val nonce = java.util.UUID.randomUUID().toString()
        downloadNonces += nonce
        webView.evaluateJavascript(Downloads.inPageFetchScript(dlUrl, nonce, WebviewShim.BRIDGE_NAME), null)
        Toast.makeText(app, R.string.download_preparing, Toast.LENGTH_SHORT).show()
    }

    /** `true` genau einmal je von der App ausgegebenem Token (Brücken-Thread). */
    internal fun consumeDownloadNonce(nonce: String): Boolean = downloadNonces.remove(nonce)

    /** Cookies + Web-Speicher dieses Dienstes löschen (Abmelden im Dienst). */
    fun clearStorage() {
        if (usesProfile) {
            val profile = WebViewCompat.getProfile(webView)
            profile.cookieManager.removeAllCookies(null)
            profile.webStorage.deleteAllData()
        } else {
            // Ohne Profile teilen sich alle Dienste den Speicher – dann alles löschen.
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
        webView.clearCache(true)
        webView.loadUrl(url)
    }

    fun attach(activity: Context) {
        contextWrapper.setBaseContext(activity)
    }

    fun detach() {
        callbacks = null
        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
        contextWrapper.setBaseContext(app)
    }

    fun destroy() {
        detach()
        webView.stopLoading()
        webView.destroy()
    }

    companion object {
        private const val TAG = "ServiceHost"
        private const val MAX_PENDING_DOWNLOADS = 20

        fun profileNameFor(serviceId: String) = Profiles.nameFor(serviceId)

        /**
         * Profil eines entfernten Dienstes löschen. Schlägt fehl, solange die gerade
         * zerstörte WebView es noch hält – dann räumt [deleteOrphanProfiles] beim
         * nächsten Start auf.
         */
        fun deleteProfile(serviceId: String) {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
            runCatching { ProfileStore.getInstance().deleteProfile(profileNameFor(serviceId)) }
        }

        /**
         * Löscht Profile (Cookies, Logins) entfernter Dienste. Nur aufrufen, bevor
         * eine Dienst-WebView existiert (frischer Prozess), Main-Thread.
         */
        fun deleteOrphanProfiles(serviceIds: Collection<String>) {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
            runCatching {
                val store = ProfileStore.getInstance()
                Profiles.orphans(store.allProfileNames, serviceIds).forEach { name ->
                    runCatching { store.deleteProfile(name) }
                        .onFailure { Log.w(TAG, "Profil $name nicht löschbar: ${it.message}") }
                }
            }
        }
    }
}
