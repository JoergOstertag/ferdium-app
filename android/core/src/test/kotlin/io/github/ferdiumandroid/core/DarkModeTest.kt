package io.github.ferdiumandroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkModeTest {
    @Test
    fun strategyOrderLikeDesktop() {
        val withHandler = "module.exports = F => { F.handleDarkMode((on, cfg) => cfg.injectDarkModeStyle()); };"
        assertEquals(DarkStrategy.RECIPE_HANDLER, DarkMode.strategy(withHandler, hasDarkModeCss = true))
        assertEquals(DarkStrategy.RECIPE_CSS, DarkMode.strategy("module.exports = F => {};", hasDarkModeCss = true))
        assertEquals(DarkStrategy.ALGORITHMIC, DarkMode.strategy("module.exports = F => {};", hasDarkModeCss = false))
        assertEquals(DarkStrategy.ALGORITHMIC, DarkMode.strategy(null, hasDarkModeCss = false))
        // Nur ein echter Aufruf zählt, nicht ein ähnlicher Name.
        assertEquals(DarkStrategy.ALGORITHMIC, DarkMode.strategy("var myhandleDarkModeX = 1;", hasDarkModeCss = false))
    }

    @Test
    fun activeOnlyWithSystemNightAndServiceSwitch() {
        val s = ServiceConfig("a", "x", "A")
        assertTrue(DarkMode.isActive(true, s))
        assertFalse(DarkMode.isActive(false, s))
        assertFalse(DarkMode.isActive(true, s.copy(darkModeOnDevice = false)))
    }

    @Test
    fun algorithmicOnlyWithoutRecipeDesign() {
        assertTrue(DarkMode.allowAlgorithmic(true, DarkStrategy.ALGORITHMIC))
        assertFalse(DarkMode.allowAlgorithmic(true, DarkStrategy.RECIPE_CSS))
        assertFalse(DarkMode.allowAlgorithmic(true, DarkStrategy.RECIPE_HANDLER))
        assertFalse(DarkMode.allowAlgorithmic(false, DarkStrategy.ALGORITHMIC))
    }

    @Test
    fun darkModeSwitchSurvivesStorageAndServerSync() {
        val local = ServiceConfig("l", "x", "L", darkModeOnDevice = false)
        assertFalse(ServiceJson.fromJson(ServiceJson.toJson(listOf(local)))[0].darkModeOnDevice)
        // Ältere services.json ohne das Feld → Standard an.
        assertTrue(ServiceJson.fromJson("""[{"id":"a","recipeId":"x"}]""")[0].darkModeOnDevice)
        val server = ServiceConfig("s", "x", "S", origin = ServiceOrigin.SERVER, darkModeOnDevice = false)
        val merged = ServiceMerge.mergeServerServices(listOf(server), listOf(ServiceConfig("s", "x", "S neu")))
        assertFalse("Geräte-Einstellung muss den Sync überleben", merged[0].darkModeOnDevice)
    }
}
