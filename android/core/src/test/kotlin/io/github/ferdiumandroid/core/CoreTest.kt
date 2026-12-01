package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

class PasswordHashTest {
    @Test
    fun hashMatchesNodeCryptoSha256Base64() {
        // Referenz: node -e "console.log(require('crypto').createHash('sha256').update('geheim').digest('base64'))"
        assertEquals("rdsPXngmyFfXN20b2bwzwMVEeQourJYUSoryKxKYyUA=", PasswordHash.hash("geheim"))
    }

    @Test
    fun basicHeaderEncodesEmailAndHash() {
        val header = PasswordHash.basicAuthHeader("a@b.de", "geheim")
        val decoded = String(Base64.getDecoder().decode(header.removePrefix("Basic ")))
        assertEquals("a@b.de:rdsPXngmyFfXN20b2bwzwMVEeQourJYUSoryKxKYyUA=", decoded)
    }
}

class RecipeTest {
    private val slack = """{"id":"slack","name":"Slack","version":"1.4.0",
        "config":{"serviceURL":"https://{teamId}.slack.com","hasTeamId":true,
        "urlInputSuffix":".slack.com","hasIndirectMessages":true}}"""

    @Test
    fun parsesConfig() {
        val r = RecipeConfig.parse(slack)
        assertEquals("slack", r.id)
        assertTrue(r.hasTeamId)
        assertTrue(r.hasIndirectMessages)
        assertEquals(".slack.com", r.urlInputSuffix)
        assertTrue(r.needsUserInput)
    }

    @Test
    fun resolvesTeamUrl() {
        val r = RecipeConfig.parse(slack)
        assertEquals("https://acme.slack.com", r.resolveUrl(" acme ", null))
        assertNull("Ohne Team keine gültige URL", r.resolveUrl(null, null))
    }

    @Test
    fun customUrlWinsAndGetsScheme() {
        val r = RecipeConfig.parse("""{"id":"mattermost","name":"Mattermost","version":"1","config":{"hasCustomUrl":true}}""")
        assertEquals("https://chat.firma.de", r.resolveUrl(null, "chat.firma.de"))
        assertEquals("http://intern:8065", r.resolveUrl(null, "http://intern:8065"))
        assertNull(r.resolveUrl(null, null))
    }

    @Test
    fun plainServiceUrl() {
        val r = RecipeConfig.parse("""{"id":"whatsapp","name":"WhatsApp","version":"3.5.8","config":{"serviceURL":"https://web.whatsapp.com"}}""")
        assertEquals("https://web.whatsapp.com", r.resolveUrl("ignored", "ignored"))
        assertFalse(r.needsUserInput)
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingIdFails() {
        RecipeConfig.parse("""{"name":"x"}""")
    }

    @Test
    fun findsReferencedAssetsInRealRecipeCode() {
        val code = """
            Ferdium.injectCSS(_path.default.join(__dirname, 'service.css'));
            Ferdium.injectJSUnsafe(_path.default.join(__dirname, "webview-unsafe.js"));
            const x = 'https://evil.example/x.js'; require('./webview.js'); const y = '../up.css';
        """.trimIndent()
        assertEquals(setOf("service.css", "webview-unsafe.js"), RecipeFiles.referencedAssets(code))
    }

    @Test
    fun parsesPreviewsSortedAndDeduplicated() {
        val list = RecipePreviews.parse("""[{"id":"b","name":"Zulip"},{"id":"a","name":"Avaya"},{"id":"a","name":"Dup"},{"name":"no id"}]""")
        assertEquals(listOf("a", "b"), list.map { it.id })
    }
}

class ServiceTest {
    @Test
    fun parsesServerListTolerantly() {
        val json = """[
          {"id":"1","name":"Work Slack","recipeId":"slack","isEnabled":"true","isMuted":0,"order":2,"team":"acme"},
          {"id":"2","recipeId":"whatsapp","settings":{"customUrl":"x"},"isNotificationEnabled":false},
          {"name":"kaputt"}
        ]"""
        val list = ServiceJson.parseServerList(json)
        assertEquals(2, list.size)
        assertEquals("acme", list[0].team)
        assertTrue(list[0].isEnabled)
        assertFalse(list[0].isMuted)
        assertEquals(2, list[0].order)
        assertEquals("whatsapp", list[1].name)
        assertEquals("x", list[1].customUrl)
        assertFalse(list[1].isNotificationEnabled)
        assertTrue(list.all { it.origin == ServiceOrigin.SERVER })
    }

    @Test
    fun roundTripsLocalStorage() {
        val list = listOf(
            ServiceConfig("a", "slack", "Slack \"Team\"", team = "acme", order = 3, useDesktopUserAgent = false),
            ServiceConfig("b", "whatsapp", "WA", origin = ServiceOrigin.SERVER, hiddenOnDevice = true, notificationsOnDevice = false),
        )
        assertEquals(list, ServiceJson.fromJson(ServiceJson.toJson(list)))
    }

    @Test
    fun mergeKeepsLocalAndDeviceOverrides() {
        val current = listOf(
            ServiceConfig("l1", "telegram", "Telegram", order = 0),
            ServiceConfig("s1", "slack", "Alt", origin = ServiceOrigin.SERVER, hiddenOnDevice = true, useDesktopUserAgent = false, notificationsOnDevice = false),
            ServiceConfig("s2", "gmail", "Weg", origin = ServiceOrigin.SERVER),
        )
        val fresh = listOf(
            ServiceConfig("s1", "slack", "Neu", origin = ServiceOrigin.SERVER, order = 1),
            ServiceConfig("s3", "discord", "Discord", origin = ServiceOrigin.SERVER, order = 0),
        )
        val merged = ServiceMerge.mergeServerServices(current, fresh)
        assertEquals(listOf("s3", "s1", "l1"), merged.map { it.id })
        val s1 = merged.first { it.id == "s1" }
        assertEquals("Neu", s1.name)
        assertTrue(s1.hiddenOnDevice)
        assertFalse(s1.useDesktopUserAgent)
        assertFalse(s1.notificationsOnDevice)
        assertTrue(merged.first { it.id == "s3" }.notificationsOnDevice)
        assertEquals(listOf("l1"), ServiceMerge.dropServerServices(merged).map { it.id })
    }

    @Test
    fun wantsNotifications() {
        assertTrue(ServiceConfig("a", "x", "x").wantsNotifications)
        assertFalse(ServiceConfig("a", "x", "x", isMuted = true).wantsNotifications)
        assertFalse(ServiceConfig("a", "x", "x", notificationsOnDevice = false).wantsNotifications)
        assertFalse(ServiceConfig("a", "x", "x", isNotificationEnabled = false).wantsNotifications)
    }

    @Test
    fun nextLocalOrder() {
        assertEquals(0, ServiceMerge.nextLocalOrder(emptyList()))
        assertEquals(5, ServiceMerge.nextLocalOrder(listOf(ServiceConfig("a", "x", "x", order = 4))))
    }
}

class FerdiumApiTest {
    private class FakeTransport(val handler: (HttpRequest) -> HttpResponse) : HttpTransport {
        val requests = mutableListOf<HttpRequest>()
        override fun execute(request: HttpRequest): HttpResponse { requests += request; return handler(request) }
    }

    private fun ok(body: String) = HttpResponse(200, body.toByteArray())

    @Test
    fun normalizesApiBase() {
        assertEquals("https://api.ferdium.org/v1", FerdiumApi.normalizeApiBase(""))
        assertEquals("https://srv.local/v1", FerdiumApi.normalizeApiBase("srv.local/"))
        assertEquals("http://h:3333/v1", FerdiumApi.normalizeApiBase("http://h:3333/v1/"))
    }

    @Test
    fun loginSendsBasicHeaderAndStoresToken() {
        val t = FakeTransport { ok("""{"message":"Successfully logged in","token":"TOK"}""") }
        val api = FerdiumApi("https://srv", t)
        assertEquals("TOK", api.login(" a@b.de ", "geheim"))
        val req = t.requests.single()
        assertEquals("POST", req.method)
        assertEquals("https://srv/v1/auth/login", req.url)
        assertEquals(PasswordHash.basicAuthHeader("a@b.de", "geheim"), req.headers["Authorization"])
        assertEquals("TOK", api.token)
    }

    @Test
    fun servicesUseBearerToken() {
        val t = FakeTransport { ok("""[{"id":"1","recipeId":"slack","name":"S"}]""") }
        val api = FerdiumApi("https://srv", t, token = "TOK")
        assertEquals(1, api.services().size)
        assertEquals("Bearer TOK", t.requests.single().headers["Authorization"])
        assertEquals("https://srv/v1/me/services", t.requests.single().url)
    }

    @Test
    fun errorsCarryServerMessage() {
        val api = FerdiumApi("https://srv", FakeTransport { HttpResponse(401, """{"message":"User credentials not valid"}""".toByteArray()) })
        try {
            api.login("a", "b"); fail()
        } catch (e: FerdiumApiException) {
            assertEquals(401, e.code)
            assertEquals("User credentials not valid", e.message)
        }
    }

    @Test(expected = FerdiumApiException::class)
    fun servicesWithoutTokenFail() {
        FerdiumApi("https://srv", FakeTransport { ok("[]") }).services()
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPathTraversalRecipeId() {
        FerdiumApi("https://srv", FakeTransport { ok("") }, token = "t").downloadRecipe("../etc")
    }
}

class TarGzTest {
    private fun gzip(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(b) }
        return out.toByteArray()
    }

    @Test
    fun extractsFilesAndStripsDotSlash() {
        val tar = TarGz.buildTar(
            mapOf(
                "./package.json" to """{"id":"x"}""".toByteArray(),
                "webview.js" to ByteArray(1500) { 'a'.code.toByte() }, // > 1 Block, prüft Padding
                "../evil.js" to "x".toByteArray(),
            ),
        )
        val files = TarGz.extract(gzip(tar))
        assertEquals(setOf("package.json", "webview.js"), files.keys)
        assertEquals(1500, files["webview.js"]!!.size)
    }

    @Test
    fun sanitize() {
        assertEquals("a/b.css", TarGz.sanitize("./a//b.css"))
        assertNull(TarGz.sanitize("/etc/passwd"))
        assertNull(TarGz.sanitize("a/../../b"))
        assertNull(TarGz.sanitize("./"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun enforcesSizeLimit() {
        val tar = TarGz.buildTar(mapOf("big" to ByteArray(4096)))
        TarGz.extract(gzip(tar), maxTotalBytes = 1000)
    }
}

class BadgesAndLinksTest {
    @Test
    fun safeParseInt() {
        assertEquals(0, Badges.safeParseInt(null))
        assertEquals(0, Badges.safeParseInt("abc"))
        assertEquals(0, Badges.safeParseInt("-3"))
        assertEquals(7, Badges.safeParseInt(" 7 "))
        assertEquals(Int.MAX_VALUE, Badges.safeParseInt("1e20"))
    }

    @Test
    fun totalsIgnoreMutedAndHidden() {
        val services = listOf(
            ServiceConfig("a", "x", "A"),
            ServiceConfig("b", "x", "B", isMuted = true),
            ServiceConfig("c", "x", "C", hiddenOnDevice = true),
        )
        val badges = mapOf("a" to Badge(2, 5), "b" to Badge(10), "c" to Badge(10))
        assertEquals(2, Badges.totalDirect(services, badges))
    }

    @Test
    fun tabLabels() {
        val s = ServiceConfig("a", "x", "Slack")
        assertEquals("Slack (3)", Badges.tabLabel(s, Badge(3, 1)))
        assertEquals("Slack •", Badges.tabLabel(s, Badge(0, 1)))
        assertEquals("Slack (99+)", Badges.tabLabel(s, Badge(150)))
        assertEquals("Slack", Badges.tabLabel(s, null))
    }

    @Test
    fun linkPolicy() {
        val wa = "https://web.whatsapp.com/"
        assertFalse(LinkPolicy.shouldOpenExternally(wa, "https://static.whatsapp.com/x"))
        assertTrue(LinkPolicy.shouldOpenExternally(wa, "https://heise.de/artikel"))
        assertTrue(LinkPolicy.shouldOpenExternally(wa, "mailto:a@b.de"))
        assertFalse(LinkPolicy.shouldOpenExternally("https://mail.google.com", "https://accounts.google.com/signin"))
        assertFalse(LinkPolicy.shouldOpenExternally("https://acme.slack.com", "https://app.slack.com/client"))
        assertFalse(LinkPolicy.shouldOpenExternally(wa, "blob:https://web.whatsapp.com/123"))
        assertEquals("bbc.co.uk", LinkPolicy.registrableDomain("www.news.bbc.co.uk"))
    }

    @Test
    fun linkPolicyComparesIpAddressesExactly() {
        // Vorher: beide „1.10“ nach der Zwei-Label-Regel → fälschlich gleiche Domain.
        assertTrue(LinkPolicy.shouldOpenExternally("http://192.168.1.10:8065", "http://10.0.1.10/x"))
        assertFalse(LinkPolicy.shouldOpenExternally("http://192.168.1.10:8065", "http://192.168.1.10/team"))
        assertTrue(LinkPolicy.isIpLiteral("[::1]"))
        assertFalse(LinkPolicy.isIpLiteral("chat.firma.de"))
        assertTrue(LinkPolicy.sameSite("a.firma.de", "b.firma.de"))
    }

    @Test
    fun redirectsStayInService() {
        val msg = "https://www.messenger.com/"
        // Klick auf Fremd-Link → Browser; Server-Weiterleitung (Login-Ablauf) → bleibt.
        assertTrue(LinkPolicy.shouldOpenExternally(msg, "https://www.facebook.com/login"))
        assertFalse(LinkPolicy.shouldOpenExternally(msg, "https://www.facebook.com/login", isRedirect = true))
        // Nicht-Web-Schemata gehen auch bei Weiterleitung an Android.
        assertTrue(LinkPolicy.shouldOpenExternally(msg, "mailto:a@b.de", isRedirect = true))
        // javascript: bleibt in der Seite.
        assertFalse(LinkPolicy.shouldOpenExternally(msg, "javascript:void(0)"))
    }

    @Test
    fun externalUrlSchemeWhitelist() {
        assertTrue(LinkPolicy.isAllowedExternalUrl("https://heise.de"))
        assertTrue(LinkPolicy.isAllowedExternalUrl("mailto:a@b.de"))
        assertTrue(LinkPolicy.isAllowedExternalUrl("tel:+49123"))
        assertTrue(LinkPolicy.isAllowedExternalUrl("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(LinkPolicy.isAllowedExternalUrl("file:///sdcard/geheim.txt"))
        assertFalse(LinkPolicy.isAllowedExternalUrl("FILE:///sdcard/x"))
        assertFalse(LinkPolicy.isAllowedExternalUrl("content://com.example/x"))
        assertFalse(LinkPolicy.isAllowedExternalUrl("javascript:alert(1)"))
        assertFalse(LinkPolicy.isAllowedExternalUrl("keinschema"))
        assertFalse(LinkPolicy.isAllowedExternalUrl(""))
    }

    @Test
    fun desktopUserAgentKeepsChromeVersion() {
        val mobile = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"
        val desktop = UserAgents.desktopFrom(mobile)
        assertTrue(desktop.contains("Chrome/131.0.0.0"))
        assertFalse(desktop.contains("Mobile"))
        assertFalse(desktop.contains("wv"))
    }
}

class WebviewShimTest {
    @Test
    fun shimEscapesValuesAndReplacesAllPlaceholders() {
        val s = ServiceConfig("id1", "slack", "Böse\"*/</script>", team = "acme")
        val js = WebviewShim.shim(s, "https://acme.slack.com", darkMode = true)
        assertFalse(js.contains("__SETTINGS__"))
        assertFalse(js.contains("__BRIDGE__"))
        assertFalse(js.contains("__DARK__"))
        assertTrue(js.contains("\"FerdiumNative\""))
        assertTrue("Anführungszeichen müssen escaped sein", js.contains("Böse\\\""))
    }

    @Test
    fun serviceNameCannotAlterOtherPlaceholders() {
        // Settings (mit Nutzerdaten) werden zuletzt eingesetzt → Name bleibt unverändert.
        val s = ServiceConfig("id1", "x", "Mein __BRIDGE__ Dienst")
        val js = WebviewShim.shim(s, "https://x.de", darkMode = true)
        assertTrue(js.contains("Mein __BRIDGE__ Dienst"))
        assertTrue(js.contains("\"isDarkModeEnabled\":true"))
    }

    @Test
    fun wrapRecipeCallsExport() {
        val js = WebviewShim.wrapRecipe("module.exports = Ferdium => {};")
        assertTrue(js.contains("module.exports = Ferdium => {};"))
        assertTrue(js.contains("__fn(window.Ferdium, window.__ferdiumSettings)"))
    }
}

class ProfilesTest {
    @Test
    fun nameForReplacesUnsafeCharacters() {
        assertEquals("svc-a_b-1", Profiles.nameFor("a/b-1"))
    }

    @Test
    fun orphansAreUnknownServiceProfilesOnly() {
        val existing = listOf("Default", "svc-keep", "svc-gone", "fremd", "svc-a_b")
        assertEquals(listOf("svc-gone"), Profiles.orphans(existing, listOf("keep", "a/b")))
        assertEquals(emptyList<String>(), Profiles.orphans(listOf("Default"), emptyList()))
    }
}

class ServerSettingsFallbackTest {
    @Test
    fun notificationBadgeAndOrderFallBackToSettings() {
        val list = ServiceJson.parseServerList(
            """[{"id":"1","recipeId":"slack","settings":{"isNotificationEnabled":false,"isBadgeEnabled":"0","order":4}}]""",
        )
        assertFalse(list[0].isNotificationEnabled)
        assertFalse(list[0].isBadgeEnabled)
        assertEquals(4, list[0].order)
    }
}

class LoginHintsTest {
    @Test
    fun whatsappAndTelegramGetPhoneHints() {
        assertEquals(LoginHint.WHATSAPP_PHONE_LINK, LoginHints.forRecipe("whatsapp"))
        assertEquals(LoginHint.WHATSAPP_PHONE_LINK, LoginHints.forRecipe("WhatsApp"))
        assertEquals(LoginHint.TELEGRAM_PHONE_CODE, LoginHints.forRecipe("telegram"))
    }

    @Test
    fun googleServicesGetEmbeddedLoginHint() {
        assertEquals(LoginHint.GOOGLE_EMBEDDED_LOGIN, LoginHints.forRecipe("gmail"))
        assertEquals(LoginHint.GOOGLE_EMBEDDED_LOGIN, LoginHints.forRecipe("google-calendar"))
        assertEquals(LoginHint.GOOGLE_EMBEDDED_LOGIN, LoginHints.forRecipe("hangoutschat"))
    }

    @Test
    fun otherServicesGetNoHint() {
        assertNull(LoginHints.forRecipe("slack"))
        assertNull(LoginHints.forRecipe("discord"))
        // Kein Präfix-Fehlgriff: „whatsappx“ ist nicht WhatsApp.
        assertNull(LoginHints.forRecipe("whatsappx"))
    }
}
