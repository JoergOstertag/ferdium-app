package io.github.ferdiumandroid

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import io.github.ferdiumandroid.core.FerdiumApi
import io.github.ferdiumandroid.core.Hibernation
import io.github.ferdiumandroid.core.LoginHint
import io.github.ferdiumandroid.core.LoginHints
import io.github.ferdiumandroid.core.RecipeConfig
import io.github.ferdiumandroid.core.RecipePreview
import io.github.ferdiumandroid.core.RecipePreviews
import io.github.ferdiumandroid.core.ServiceConfig
import io.github.ferdiumandroid.core.ServiceMerge
import io.github.ferdiumandroid.core.ServiceOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Alle Dialoge der App. Bewusst programmatisch aufgebaut (keine Fragment-/
 * Layout-Flut) – die Formulare sind klein.
 */
object Dialogs {

    private fun MainActivity.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun MainActivity.form(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), 0)
        views.forEach { addView(it) }
    }

    private fun MainActivity.field(hint: String, value: String? = null, type: Int = InputType.TYPE_CLASS_TEXT) =
        EditText(this).apply {
            this.hint = hint
            // Reihenfolge wichtig: setSingleLine() nach inputType würde die
            // Passwort-Maskierung durch eine SingleLine-Transformation ersetzen.
            setSingleLine()
            inputType = type
            value?.let { setText(it) }
        }

    // --------------------------------------------------------- Konto / Sync

    fun account(a: MainActivity) {
        val s = (a.application as FerdiumApp).settings
        if (s.isLoggedIn) {
            AlertDialog.Builder(a)
                .setTitle(R.string.action_account)
                .setMessage(a.getString(R.string.logged_in_as, s.email ?: "?", s.serverUrl))
                .setPositiveButton(R.string.sync_now) { _, _ -> a.syncWithServer(silent = false) }
                .setNegativeButton(R.string.logout) { _, _ -> a.logout() }
                .setNeutralButton(R.string.close, null)
                .show()
            return
        }
        val server = a.field(a.getString(R.string.hint_server), s.serverUrl, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val email = a.field(a.getString(R.string.hint_email), s.email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pw = a.field(a.getString(R.string.hint_password), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val info = TextView(a).apply { setText(R.string.login_info) }
        val builder = AlertDialog.Builder(a)
            .setTitle(R.string.login_title)
            .setView(a.form(info, server, email, pw))
            .setPositiveButton(R.string.login) { _, _ ->
                a.login(server.text.toString().trim(), email.text.toString(), pw.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
        // Nach abgelaufenem Token bleiben die Server-Dienste stehen (siehe
        // MainActivity.syncWithServer). Wer sich nicht neu anmelden will, muss sie
        // trotzdem loswerden können – Server-Dienste lassen sich sonst nur ausblenden.
        if (s.loadServices().any { it.origin == ServiceOrigin.SERVER }) {
            builder.setNeutralButton(R.string.logout) { _, _ -> a.logout() }
        }
        builder.show()
    }

    // ----------------------------------------------------- Dienst hinzufügen

    /** Schritt 1: Rezept wählen (mitgelieferte Liste + Server-Rezepte, mit Suche). */
    fun addService(a: MainActivity) {
        val app = a.application as FerdiumApp
        val bundled = runCatching {
            RecipePreviews.parse(a.assets.open("popular_recipes.json").bufferedReader().readText())
        }.getOrDefault(emptyList())
        val all = (app.settings.cachedServerRecipes() + bundled).distinctBy { it.id }.sortedBy { it.name.lowercase() }

        val search = a.field(a.getString(R.string.hint_search))
        val list = ListView(a)
        val adapter = ArrayAdapter(a, android.R.layout.simple_list_item_1, all.map { it.name }.toMutableList())
        list.adapter = adapter
        var filtered: List<RecipePreview> = all
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                val q = e.toString().trim().lowercase()
                filtered = all.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.id.contains(q) }
                adapter.clear(); adapter.addAll(filtered.map { it.name })
            }
        })
        val layout = a.form(search, list).apply {
            list.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, a.dp(360))
        }
        val dialog = AlertDialog.Builder(a)
            .setTitle(R.string.action_add)
            .setView(layout)
            .setNeutralButton(R.string.custom_recipe) { _, _ -> customRecipeId(a) }
            .setNegativeButton(R.string.cancel, null)
            .show()
        list.setOnItemClickListener { _, _, pos, _ ->
            dialog.dismiss()
            loadRecipeThenConfigure(a, filtered[pos].id)
        }
    }

    private fun customRecipeId(a: MainActivity) {
        val id = a.field(a.getString(R.string.hint_recipe_id))
        AlertDialog.Builder(a)
            .setTitle(R.string.custom_recipe)
            .setView(a.form(TextView(a).apply { setText(R.string.custom_recipe_info) }, id))
            .setPositiveButton(R.string.next) { _, _ ->
                val v = id.text.toString().trim().lowercase()
                if (FerdiumApi.RECIPE_ID.matches(v)) loadRecipeThenConfigure(a, v) else a.toast(a.getString(R.string.error_recipe_id))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun loadRecipeThenConfigure(a: MainActivity, recipeId: String) {
        val app = a.application as FerdiumApp
        val wait = AlertDialog.Builder(a).setMessage(R.string.loading_recipe).setCancelable(false).show()
        a.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { app.recipes.ensure(recipeId) } }
            wait.dismiss()
            result.onSuccess { configureService(a, it) }
                .onFailure { a.toast(a.getString(R.string.error_recipe_download, recipeId)) }
        }
    }

    /** Schritt 2: Name, ggf. Team-ID / eigene URL, Desktop-Ansicht. */
    private fun configureService(a: MainActivity, recipe: RecipeConfig) {
        val app = a.application as FerdiumApp
        val name = a.field(a.getString(R.string.hint_name), recipe.name)
        val team = a.field(
            listOfNotNull(recipe.urlInputPrefix, a.getString(R.string.hint_team), recipe.urlInputSuffix).joinToString(""),
        ).takeIf { recipe.hasTeamId }
        val needsUrl = recipe.hasCustomUrl || recipe.hasHostedOption || recipe.serviceURL.isNullOrBlank()
        val url = a.field(a.getString(R.string.hint_custom_url), type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI).takeIf { needsUrl }
        val desktop = CheckBox(a).apply { setText(R.string.desktop_mode); isChecked = true }
        val loginHint = when (LoginHints.forRecipe(recipe.id)) {
            LoginHint.WHATSAPP_PHONE_LINK -> R.string.hint_login_whatsapp
            LoginHint.TELEGRAM_PHONE_CODE -> R.string.hint_login_telegram
            LoginHint.GOOGLE_EMBEDDED_LOGIN -> R.string.hint_login_google
            null -> null
        }
        val views = listOfNotNull<View>(
            recipe.message?.let { m -> TextView(a).apply { text = m } },
            loginHint?.let { res -> TextView(a).apply { setText(res) } },
            name, team, url, desktop,
        )
        AlertDialog.Builder(a)
            .setTitle(recipe.name)
            .setView(a.form(*views.toTypedArray()))
            .setPositiveButton(R.string.add) { _, _ ->
                val teamValue = team?.text?.toString()?.trim()?.ifBlank { null }
                val urlValue = url?.text?.toString()?.trim()?.ifBlank { null }
                if (recipe.resolveUrl(teamValue, urlValue) == null) {
                    a.toast(a.getString(R.string.error_no_url, recipe.name)); return@setPositiveButton
                }
                a.addService(
                    ServiceConfig(
                        id = UUID.randomUUID().toString(),
                        recipeId = recipe.id,
                        name = name.text.toString().trim().ifBlank { recipe.name },
                        team = teamValue,
                        customUrl = urlValue,
                        order = ServiceMerge.nextLocalOrder(app.settings.loadServices()),
                        origin = ServiceOrigin.LOCAL,
                        useDesktopUserAgent = desktop.isChecked,
                    ),
                )
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // --------------------------------------------------- Optionen je Dienst

    fun serviceOptions(a: MainActivity, stale: ServiceConfig) {
        val app = a.application as FerdiumApp
        // Immer frisch laden – der Tab hält evtl. einen alten Stand.
        val s = app.settings.loadServices().firstOrNull { it.id == stale.id } ?: return
        val local = s.origin == ServiceOrigin.LOCAL
        val entries = mutableListOf<Pair<String, () -> Unit>>()
        entries += a.getString(R.string.action_reload) to { a.reloadService(s.id) }
        if (local) {
            entries += a.getString(R.string.rename) to { rename(a, s) }
            entries += a.getString(if (s.isMuted) R.string.unmute else R.string.mute) to { a.updateService(s.copy(isMuted = !s.isMuted)) }
        }
        entries += a.getString(if (s.notificationsOnDevice) R.string.notifications_off else R.string.notifications_on) to {
            a.updateService(s.copy(notificationsOnDevice = !s.notificationsOnDevice))
        }
        if (a.canSleep(s.id)) {
            entries += a.getString(R.string.sleep_now) to { a.sleepService(s.id) }
        }
        entries += a.getString(if (Hibernation.isEnabled(s)) R.string.hibernation_off else R.string.hibernation_on) to {
            a.updateService(Hibernation.toggled(s))
        }
        entries += a.getString(if (s.darkModeOnDevice) R.string.dark_mode_off else R.string.dark_mode_on) to {
            a.updateService(s.copy(darkModeOnDevice = !s.darkModeOnDevice))
        }
        entries += a.getString(if (s.useDesktopUserAgent) R.string.mobile_mode else R.string.desktop_mode) to {
            a.updateService(s.copy(useDesktopUserAgent = !s.useDesktopUserAgent))
        }
        entries += a.getString(R.string.clear_storage) to {
            confirm(a, R.string.clear_storage_confirm) { app.hosts[s.id]?.clearStorage() }
        }
        if (local) {
            entries += a.getString(R.string.remove) to { confirm(a, R.string.remove_confirm) { a.removeService(s) } }
        } else {
            entries += a.getString(R.string.hide_on_device) to { a.updateService(s.copy(hiddenOnDevice = true)) }
        }
        val title = if (local) s.name else "${s.name} · ${a.getString(R.string.from_server)}"
        AlertDialog.Builder(a)
            .setTitle(title)
            .setItems(entries.map { it.first }.toTypedArray()) { _, i -> entries[i].second() }
            .show()
    }

    private fun rename(a: MainActivity, s: ServiceConfig) {
        val name = a.field(a.getString(R.string.hint_name), s.name)
        AlertDialog.Builder(a)
            .setTitle(R.string.rename)
            .setView(a.form(name))
            .setPositiveButton(R.string.ok) { _, _ ->
                name.text.toString().trim().takeIf { it.isNotEmpty() }?.let { a.updateService(s.copy(name = it)) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun hiddenServices(a: MainActivity) {
        val app = a.application as FerdiumApp
        val hidden = app.settings.loadServices().filter { it.hiddenOnDevice }
        if (hidden.isEmpty()) { a.toast(a.getString(R.string.no_hidden)); return }
        AlertDialog.Builder(a)
            .setTitle(R.string.action_hidden)
            .setItems(hidden.map { it.name }.toTypedArray()) { _, i -> a.updateService(hidden[i].copy(hiddenOnDevice = false)) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    fun about(a: MainActivity) {
        AlertDialog.Builder(a)
            .setTitle(R.string.app_name)
            .setMessage(a.getString(R.string.about_text, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun confirm(a: MainActivity, msg: Int, action: () -> Unit) {
        AlertDialog.Builder(a)
            .setMessage(msg)
            .setPositiveButton(R.string.ok) { _, _ -> action() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
