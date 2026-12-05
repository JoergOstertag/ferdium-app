package io.github.ferdiumandroid

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import io.github.ferdiumandroid.core.Badges
import io.github.ferdiumandroid.core.FerdiumApi
import io.github.ferdiumandroid.core.FerdiumApiException
import io.github.ferdiumandroid.core.Hibernation
import io.github.ferdiumandroid.core.LoginHints
import io.github.ferdiumandroid.core.QrAction
import io.github.ferdiumandroid.core.QrCodes
import io.github.ferdiumandroid.core.Screenshots
import io.github.ferdiumandroid.core.ServiceConfig
import io.github.ferdiumandroid.core.ServiceMerge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hauptfenster: Tab-Leiste (ein Tab je Dienst) über den Dienst-WebViews.
 *
 * Alle WebViews liegen gleichzeitig im Container; nur die aktive ist sichtbar.
 * So laufen Timer/Polling der versteckten Dienste normal weiter (Badges,
 * Benachrichtigungen) – wie die versteckten `<webview>`s in Ferdium.
 */
class MainActivity : AppCompatActivity(), HostCallbacks {

    private val app get() = application as FerdiumApp
    private lateinit var tabs: TabLayout
    private lateinit var container: FrameLayout
    private lateinit var emptyView: TextView
    private lateinit var progress: ProgressBar

    /** Sichtbare Dienste in Tab-Reihenfolge. */
    private var visibleServices: List<ServiceConfig> = emptyList()

    /** Dienste mit Tab: sichtbar, Rezept da, URL gültig – wach ODER schlafend. */
    private var tabServices: List<ServiceConfig> = emptyList()
    private var currentId: String? = null
    private var suppressTabEvents = false

    private var fileCallback: ValueCallback<Array<Uri>?>? = null
    private var pendingWebPermission: Pair<PermissionRequest, Map<String, String>>? = null
    private val popups = HashMap<WebView, Dialog>()

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data))
        fileCallback = null
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val (request, mapping) = pendingWebPermission ?: return@registerForActivityResult
        pendingWebPermission = null
        val granted = mapping.filter { (_, perm) -> result[perm] == true || hasPermission(perm) }.keys
        if (granted.isEmpty()) request.deny() else request.grant(granted.toTypedArray())
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root)
        // Edge-to-Edge (Android 15): Systemleisten und Tastatur als Innenabstand.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        tabs = findViewById(R.id.tabs)
        container = findViewById(R.id.container)
        emptyView = findViewById(R.id.empty)
        progress = findViewById(R.id.progress)

        // Dienst-Icons in Originalfarben zeigen (Standard: einfarbig eingefärbt).
        tabs.tabIconTint = null
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (!suppressTabEvents) showService(tab.tag as String)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {
                if (!suppressTabEvents) showService(tab.tag as String)
            }
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = currentId?.let { app.hosts[it]?.webView }
                // Zurück innerhalb des Dienstes, sonst App in den Hintergrund (WebViews laufen weiter).
                if (wv != null && wv.canGoBack()) wv.goBack() else moveTaskToBack(true)
            }
        })

        app.onBadgesChanged = { refreshTabLabels() }
        app.onHostsChanged = { rebuildTabs() } // ein Dienst ist eingeschlafen
        currentId = intent.getStringExtra(Notifications.EXTRA_SERVICE_ID) ?: app.settings.lastServiceId

        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Frischer Prozess (noch keine WebView): liegengebliebene Profile entfernter
        // Dienste löschen – beim Entfernen selbst hält die WebView sie oft noch fest.
        if (app.hosts.isEmpty()) ServiceHost.deleteOrphanProfiles(app.settings.loadServices().map { it.id })
        reloadServices()
        if (app.settings.isLoggedIn) syncWithServer(silent = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent) // sonst liefert getIntent() weiter den Start-Intent
        intent.getStringExtra(Notifications.EXTRA_SERVICE_ID)?.let { selectTab(it) }
    }

    override fun onResume() {
        super.onResume()
        app.foregroundServiceId = currentId
    }

    override fun onPause() {
        super.onPause()
        app.foregroundServiceId = null
    }

    override fun onDestroy() {
        // WebViews nicht zerstören, nur von der Activity lösen (siehe FerdiumApp).
        app.onBadgesChanged = null
        app.onHostsChanged = null
        popups.values.forEach { it.dismiss() }
        app.hosts.values.forEach { it.detach() }
        super.onDestroy()
    }

    // ---------------------------------------------------------------- Dienste

    /**
     * Gleicht laufende WebViews mit der gespeicherten Dienstliste ab:
     * neue erzeugen, geänderte neu aufbauen, entfernte zerstören.
     * Unveränderte Dienste behalten ihre Sitzung (kein Neuladen).
     */
    fun reloadServices() {
        val all = app.settings.loadServices()
        visibleServices = all.filter { it.isVisible }
        val visibleIds = visibleServices.map { it.id }.toSet()

        app.hosts.keys.filter { it !in visibleIds }.forEach { id ->
            app.hosts.remove(id)?.destroy()
            app.badges.remove(id)
            if (all.none { it.id == id }) ServiceHost.deleteProfile(id) // wirklich gelöscht
        }
        app.sleeping.retainAll(visibleIds)
        app.icons.prune(all) // nicht mehr benötigte Icons aus dem Dateicache werfen

        val missingRecipes = mutableListOf<ServiceConfig>()
        val withTab = mutableListOf<ServiceConfig>()
        for (s in visibleServices) {
            val recipe = app.recipes.config(s.recipeId)
            if (recipe == null) {
                missingRecipes += s; continue
            }
            val url = recipe.resolveUrl(s.team, s.customUrl)
            val existing = app.hosts[s.id]
            if (existing != null && !existing.needsRebuild(s, url)) {
                existing.updateService(s)
                withTab += s
                continue
            }
            existing?.destroy()
            app.hosts.remove(s.id)
            if (url == null) {
                toast(getString(R.string.error_no_url, s.name)); continue
            }
            withTab += s
            // War er wach (URL/Ansicht geändert) → neu aufbauen. Sonst entscheidet der
            // Ruhezustand: Dienste mit Ruhezustand erst beim Öffnen laden (TODO 7).
            if (existing != null || Hibernation.loadNow(s, s.id == currentId, s.id in app.sleeping)) {
                createHost(s, recipe, url)
            } else {
                app.sleeping += s.id
            }
        }
        tabServices = withTab
        attachHosts()
        rebuildTabs()
        if (missingRecipes.isNotEmpty()) installRecipesThenReload(missingRecipes)
    }

    private fun createHost(s: ServiceConfig, recipe: io.github.ferdiumandroid.core.RecipeConfig, url: String) {
        app.hosts[s.id] = ServiceHost(app, s, recipe, url)
        app.sleeping.remove(s.id)
        app.markActive(s.id)
    }

    /**
     * Schlafenden Dienst beim Öffnen wecken. @return `false`, wenn das nicht geht
     * (Rezept fehlt inzwischen, URL ungültig).
     */
    private fun wakeService(id: String): Boolean {
        val s = tabServices.firstOrNull { it.id == id } ?: return false
        val recipe = app.recipes.config(s.recipeId) ?: return false
        val url = recipe.resolveUrl(s.team, s.customUrl) ?: return false
        createHost(s, recipe, url)
        attachHosts()
        refreshTabLabels()
        return true
    }

    /**
     * „Jetzt schlafen legen“ aus dem Tab-Menü. Beim gerade angezeigten Dienst
     * vorher auf einen anderen Tab wechseln – sonst würde er sofort wieder geweckt.
     */
    fun sleepService(id: String) {
        if (id == currentId) currentId = tabServices.firstOrNull { it.id != id }?.id ?: return
        app.sleepService(id) // ruft onHostsChanged → rebuildTabs()
    }

    /** Darf [id] von Hand schlafen gelegt werden? (wach und nicht der einzige Tab) */
    fun canSleep(id: String): Boolean = app.hosts.containsKey(id) && tabServices.size > 1

    /** Fehlende Rezepte (z. B. nach Server-Sync) im Hintergrund laden. */
    private fun installRecipesThenReload(services: List<ServiceConfig>) {
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val failed = withContext(Dispatchers.IO) {
                services.map { it.recipeId }.distinct().filter { id -> runCatching { app.recipes.ensure(id) }.isFailure }
            }
            progress.visibility = View.GONE
            if (failed.isNotEmpty()) toast(getString(R.string.error_recipe_download, failed.joinToString()))
            // Nur erneut abgleichen, wenn sich etwas getan hat – sonst Endlosschleife.
            if (failed.size < services.map { it.recipeId }.distinct().size) reloadServices()
        }
    }

    private fun attachHosts() {
        for (host in app.hosts.values) {
            host.callbacks = this
            host.attach(this)
            val wv = host.webView
            if (wv.parent !== container) {
                (wv.parent as? ViewGroup)?.removeView(wv)
                container.addView(wv, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
    }

    private fun rebuildTabs() {
        suppressTabEvents = true
        tabs.removeAllTabs()
        for (s in tabServices) {
            val tab = tabs.newTab().setText(Badges.tabLabel(s, app.badges[s.id], s.id in app.sleeping)).setTag(s.id)
            tabs.addTab(tab, false)
            tab.view.setOnLongClickListener { Dialogs.serviceOptions(this, s); true }
            // Icon: aus dem Speicher sofort, sonst asynchron (Netz/SVG im Hintergrund).
            app.icons.load(s) { bmp -> setTabIcon(s.id, bmp) }
        }
        suppressTabEvents = false
        emptyView.visibility = if (tabs.tabCount == 0) View.VISIBLE else View.GONE
        // Bevorzugt den bisherigen Dienst, sonst einen wachen (kein unnötiges Wecken).
        val target = currentId?.takeIf { id -> tabServices.any { it.id == id } }
            ?: tabServices.firstOrNull { it.id !in app.sleeping }?.id
            ?: tabServices.firstOrNull()?.id
        if (target != null) selectTab(target) else showService(null)
    }

    private fun refreshTabLabels() {
        for (i in 0 until tabs.tabCount) {
            val tab = tabs.getTabAt(i) ?: continue
            val s = tabServices.firstOrNull { it.id == tab.tag } ?: continue
            tab.text = Badges.tabLabel(s, app.badges[s.id], s.id in app.sleeping)
            // Aufgeweckt/eingeschlafen ohne Neuaufbau → Deckkraft des Icons anpassen.
            tab.icon?.alpha = if (s.id in app.sleeping) SLEEPING_ICON_ALPHA else 255
        }
    }

    /**
     * Setzt das Icon des Tabs mit [id]. Der Tab wird über die ID gesucht, nicht
     * gemerkt: Kommt das Bild erst nach einem Neuaufbau der Tabs an, wären alte
     * Tab-Objekte bereits von TabLayout wiederverwendet (falsches Icon).
     * Schlafende Dienste erscheinen blass.
     */
    private fun setTabIcon(id: String, bmp: android.graphics.Bitmap?) {
        if (bmp == null || isDestroyed) return
        for (i in 0 until tabs.tabCount) {
            val tab = tabs.getTabAt(i) ?: continue
            if (tab.tag == id) {
                tab.icon = android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
                    alpha = if (id in app.sleeping) SLEEPING_ICON_ALPHA else 255
                }
                return
            }
        }
    }

    private fun selectTab(id: String) {
        for (i in 0 until tabs.tabCount) {
            val tab = tabs.getTabAt(i) ?: continue
            if (tab.tag == id) {
                suppressTabEvents = true
                tab.select()
                suppressTabEvents = false
                showService(id)
                return
            }
        }
    }

    private fun showService(id: String?) {
        // Ruhezustands-Uhr: Der verlassene Dienst gilt ab jetzt als „im Hintergrund“.
        currentId?.takeIf { it != id && app.hosts.containsKey(it) }?.let { app.markActive(it) }
        if (id != null) {
            if (id in app.sleeping || !app.hosts.containsKey(id)) wakeService(id)
            app.markActive(id)
        }
        currentId = id
        app.settings.lastServiceId = id
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) app.foregroundServiceId = id
        for ((sid, host) in app.hosts) host.webView.visibility = if (sid == id) View.VISIBLE else View.GONE
        val s = visibleServices.firstOrNull { it.id == id }
        supportActionBar?.title = s?.name ?: getString(R.string.app_name)
        app.hosts[id]?.webView?.requestFocus()
    }

    /** Ändert einen Dienst dauerhaft und gleicht die Oberfläche ab. */
    fun updateService(updated: ServiceConfig) {
        val list = app.settings.loadServices().map { if (it.id == updated.id) updated else it }
        app.settings.saveServices(list)
        reloadServices()
    }

    fun addService(service: ServiceConfig) {
        app.settings.saveServices(ServiceMerge.sortForDisplay(app.settings.loadServices() + service))
        currentId = service.id
        reloadServices()
        offerLoginHelp(service)
    }

    /**
     * Anmeldung per Code aus der Ziel-App auf demselben Handy (WhatsApp, Telegram):
     * App vorübergehend wach halten (sonst friert Android sie ein, während man in
     * der Ziel-App den Code eingibt) und einen Knopf zum Öffnen der Ziel-App zeigen.
     * Mehr geht nicht: Daten anderer Apps lesen oder sie fernsteuern lässt Android nicht zu.
     */
    private fun offerLoginHelp(service: ServiceConfig) {
        val hint = LoginHints.forRecipe(service.recipeId) ?: return
        val launch = LoginHints.nativeApps(hint).firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) } ?: return
        if (!app.settings.keepAlive) KeepAliveService.startForLogin(this)
        Snackbar.make(container, R.string.login_help, Snackbar.LENGTH_INDEFINITE)
            .setAction(R.string.login_open_app) {
                runCatching { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            .show()
    }

    override fun onAppLinkBlocked(host: ServiceHost, url: String) {
        // Nur für den sichtbaren Dienst nachfragen; Hintergrund-Tabs nicht stören.
        if (host.service.id != currentId || isFinishing) return
        Snackbar.make(container, getString(R.string.app_link_blocked, host.service.name), Snackbar.LENGTH_LONG)
            .setAction(R.string.app_link_open) { host.openExternal(url) }
            .show()
    }

    fun removeService(service: ServiceConfig) {
        app.settings.saveServices(app.settings.loadServices().filter { it.id != service.id })
        reloadServices()
    }

    fun reloadService(id: String) {
        app.hosts[id]?.webView?.reload()
    }

    // ------------------------------------------------------------ Server-Sync

    fun login(server: String, email: String, password: String) {
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { FerdiumApi(server, app.transport).login(email, password) }
            }
            progress.visibility = View.GONE
            result.onSuccess { token ->
                app.settings.serverUrl = server.ifBlank { FerdiumApi.DEFAULT_SERVER }
                app.settings.email = email.trim()
                app.settings.token = token
                toast(getString(R.string.login_ok))
                syncWithServer(silent = false)
            }.onFailure { toast(getString(R.string.login_failed, it.message ?: it.javaClass.simpleName)) }
        }
    }

    fun logout() {
        app.settings.token = null
        app.settings.saveServices(ServiceMerge.dropServerServices(app.settings.loadServices()))
        reloadServices()
        toast(getString(R.string.logged_out))
    }

    /** Server-Dienste holen und mit den lokalen zusammenführen. */
    fun syncWithServer(silent: Boolean) {
        val settings = app.settings
        val token = settings.token ?: return
        if (!silent) progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val api = FerdiumApi(settings.serverUrl, app.transport, token)
                    val fresh = api.services()
                    runCatching { settings.cacheServerRecipes(api.recipes()) } // Auswahlliste, optional
                    fresh
                }
            }
            progress.visibility = View.GONE
            result.onSuccess { fresh ->
                // Zusammenführen erst hier auf dem Main-Thread: Lesen und Schreiben der
                // Dienstliste im IO-Thread hätte eine Änderung verloren, die der Nutzer
                // währenddessen gemacht hat (Dienst hinzugefügt, umbenannt …).
                // Abgemeldet, während die Anfrage lief? Dann nichts übernehmen.
                if (settings.token != token) return@onSuccess
                settings.saveServices(ServiceMerge.mergeServerServices(settings.loadServices(), fresh))
                val n = fresh.size
                reloadServices()
                if (!silent) toast(resources.getQuantityString(R.plurals.synced, n, n))
            }.onFailure { e ->
                if (e is FerdiumApiException && e.code == 401) {
                    // Token abgelaufen/widerrufen: verwerfen, sonst käme die Meldung bei
                    // jedem Start erneut und jede Anfrage liefe wieder in 401. Die
                    // Server-Dienste bleiben stehen (Sitzungen in den WebViews laufen
                    // weiter); nach erneuter Anmeldung ersetzt der Sync sie.
                    // Nur, wenn noch dasselbe Token gilt (nicht zwischendurch neu angemeldet).
                    if (settings.token == token) settings.token = null
                    toast(getString(R.string.token_expired))
                } else if (!silent) {
                    toast(getString(R.string.sync_failed, e.message ?: e.javaClass.simpleName))
                }
            }
        }
    }

    // ------------------------------------------------------------------- Menü

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_keepalive).isChecked = app.settings.keepAlive
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_add -> Dialogs.addService(this)
            R.id.action_reload -> currentId?.let { reloadService(it) }
            R.id.action_screenshot -> screenshot()
            R.id.action_account -> Dialogs.account(this)
            R.id.action_hidden -> Dialogs.hiddenServices(this)
            R.id.action_keepalive -> {
                val on = !app.settings.keepAlive
                app.settings.keepAlive = on
                item.isChecked = on
                if (on) KeepAliveService.start(this) else KeepAliveService.stop(this)
            }
            R.id.action_update_recipes -> updateRecipes()
            R.id.action_about -> Dialogs.about(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    /**
     * Bildschirmfoto / QR-Code des sichtbaren Dienstes (Anmeldung auf demselben Handy).
     *
     * 1. Aufnehmen (PixelCopy) – VOR dem Dialog, sonst wäre er mit im Bild.
     * 2. Im Hintergrund nach einem QR-Code suchen (ZXing, siehe core/QrCodes).
     * 3. Auswahl: Ist der QR-Code ein Link (z. B. Discord-Login), ihn direkt
     *    öffnen – die Ziel-App bestätigt dann ohne Kamera. Sonst Teilen
     *    (Messenger, Mail, Quick Share → am PC anzeigen und scannen) oder
     *    unter „Bilder“ speichern.
     */
    private fun screenshot() {
        val host = currentId?.let { app.hosts[it] } ?: return toast(getString(R.string.screenshot_failed))
        ScreenshotHelper.capture(this, host.webView) { bmp ->
            if (bmp == null || isFinishing) return@capture toast(getString(R.string.screenshot_failed))
            val name = Screenshots.fileName(host.service.name, System.currentTimeMillis())
            lifecycleScope.launch {
                val qr = withContext(Dispatchers.Default) {
                    runCatching {
                        val px = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        QrCodes.decode(px, bmp.width, bmp.height)?.let { QrCodes.actionFor(it) }
                    }.getOrNull()
                }
                if (!isFinishing) showScreenshotChoices(host, bmp, name, qr)
            }
        }
    }

    private fun showScreenshotChoices(host: ServiceHost, bmp: android.graphics.Bitmap, name: String, qr: QrAction?) {
        // Einträge als (Text, Aktion), damit Reihenfolge und Wirkung zusammen stehen.
        val choices = buildList<Pair<String, () -> Unit>> {
            (qr as? QrAction.OpenLink)?.let { link ->
                // openExternal prüft das Schema und löst intent:-Links sicher auf.
                add(getString(R.string.qr_open_link, link.label) to { host.openExternal(link.url) })
            }
            add(getString(R.string.screenshot_share) to { shareScreenshot(bmp, name) })
            add(getString(R.string.screenshot_save) to { saveScreenshot(bmp, name) })
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (qr != null) R.string.qr_found else R.string.action_screenshot)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which -> choices[which].second() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun shareScreenshot(bmp: android.graphics.Bitmap, name: String) {
        lifecycleScope.launch {
            val intent = withContext(Dispatchers.IO) { runCatching { ScreenshotHelper.prepareShare(this@MainActivity, bmp, name) }.getOrNull() }
            if (intent == null) return@launch toast(getString(R.string.screenshot_failed))
            toast(getString(R.string.screenshot_hint))
            runCatching { startActivity(intent) }.onFailure { toast(getString(R.string.no_app_for_link)) }
        }
    }

    private fun saveScreenshot(bmp: android.graphics.Bitmap, name: String) {
        lifecycleScope.launch {
            val where = withContext(Dispatchers.IO) { runCatching { ScreenshotHelper.save(this@MainActivity, bmp, name) }.getOrNull() }
            toast(if (where != null) getString(R.string.screenshot_saved, where) else getString(R.string.screenshot_failed))
        }
    }

    /** Rezepte neu laden und alle Dienste neu aufbauen (Sitzungen bleiben erhalten). */
    private fun updateRecipes() {
        val ids = app.settings.loadServices().map { it.recipeId }.distinct()
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val failed = withContext(Dispatchers.IO) {
                ids.filter { id -> runCatching { app.recipes.install(id) }.isFailure }
            }
            progress.visibility = View.GONE
            if (failed.isNotEmpty()) toast(getString(R.string.error_recipe_download, failed.joinToString()))
            else toast(getString(R.string.recipes_updated))
            // Erst abgleichen: Hat sich die serviceURL eines Rezepts geändert, baut
            // reloadServices() die WebView mit der neuen URL neu auf (lädt dabei frisch).
            // Nur die unverändert gebliebenen WebViews brauchen ein reload().
            val before = app.hosts.values.toSet()
            reloadServices()
            app.hosts.values.filter { it in before }.forEach { it.webView.reload() }
        }
    }

    // ---------------------------------------------------------- HostCallbacks

    override fun onShowFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        fileCallback?.onReceiveValue(null)
        // null bedeutet „abgebrochen“; dafür muss der Typ nullable sein.
        @Suppress("UNCHECKED_CAST")
        fileCallback = callback as ValueCallback<Array<Uri>?>
        return try {
            fileChooser.launch(params.createIntent())
            true
        } catch (e: Exception) {
            fileCallback = null
            false
        }
    }

    override fun onWebPermissionRequest(host: ServiceHost, request: PermissionRequest) {
        // Web-Ressource → Android-Berechtigung. Andere Ressourcen (DRM etc.) ablehnen.
        val mapping = buildMap {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources) put(PermissionRequest.RESOURCE_VIDEO_CAPTURE, Manifest.permission.CAMERA)
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) put(PermissionRequest.RESOURCE_AUDIO_CAPTURE, Manifest.permission.RECORD_AUDIO)
        }
        if (mapping.isEmpty()) { request.deny(); return }
        val missing = mapping.values.filterNot { hasPermission(it) }
        if (missing.isEmpty()) {
            request.grant(mapping.keys.toTypedArray())
        } else {
            pendingWebPermission?.first?.deny()
            pendingWebPermission = request to mapping
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    override fun showPopup(host: ServiceHost, popup: WebView) {
        if (popups.containsKey(popup)) return
        val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen)
        dialog.setContentView(popup)
        dialog.setOnDismissListener {
            popups.remove(popup)
            (popup.parent as? ViewGroup)?.removeView(popup)
            popup.destroy()
        }
        popups[popup] = dialog
        dialog.show()
    }

    override fun closePopup(popup: WebView) {
        popups[popup]?.dismiss() ?: popup.destroy()
    }

    override fun onRendererGone(host: ServiceHost) {
        // Kaputte WebView wegwerfen; reloadServices() baut sie neu auf.
        app.hosts.remove(host.service.id)
        host.destroy()
        reloadServices()
    }

    // ---------------------------------------------------------------- Helfer

    private fun hasPermission(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private companion object {
        /** Deckkraft des Icons schlafender Dienste (0–255). */
        const val SLEEPING_ICON_ALPHA = 110
    }
}
