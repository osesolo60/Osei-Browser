package com.Osei.browser

import com.Osei.browser.domain.BrowserTab
import com.Osei.browser.domain.SearchEngine
import com.Osei.browser.domain.ThemeMode
import com.Osei.browser.domain.UrlValidationResult
import com.Osei.browser.security.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAndSearchTest {

    @Test
    fun searchEngineFromId_defaultsToDuckDuckGoForUnknown() {
        assertEquals(SearchEngine.DUCKDUCKGO, SearchEngine.fromId("unknown"))
        assertEquals(SearchEngine.GOOGLE, SearchEngine.fromId("google"))
        assertEquals(SearchEngine.STARTPAGE, SearchEngine.fromId("startpage"))
    }

    @Test
    fun themeModeFromId_mapsAllSupportedThemes() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromId("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromId("dark"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromId("other"))
    }

    @Test
    fun homeTab_identifiesInternalHomeUrl() {
        val home = BrowserTab()
        assertTrue(home.isHome)
        val result = UrlValidator.resolveInput("android compose material 3", SearchEngine.GOOGLE)
        assertTrue(result is UrlValidationResult.SearchQuery)
    }
}
