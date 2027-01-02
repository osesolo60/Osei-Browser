package com.osei.browser

import com.osei.browser.browser.CustomTabsLauncher
import com.osei.browser.domain.BrowserSettings
import com.osei.browser.domain.BrowserTab
import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.SecurityState
import com.osei.browser.domain.UrlValidationResult
import com.osei.browser.security.LinkAction
import com.osei.browser.security.LinkNavigationPolicy
import com.osei.browser.security.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewAndCustomTabsTest {

    @Test
    fun browserSettings_enableJavascriptCookiesAndThirdPartyCookiesByDefault() {
        val defaults = BrowserSettings()
        assertTrue(defaults.javascriptEnabled)
        assertTrue(defaults.cookiesEnabled)
        assertTrue(defaults.thirdPartyCookiesEnabled)
        assertTrue(defaults.blockTrackers)
        assertTrue(defaults.httpsUpgradeEnabled)
    }

    @Test
    fun chatgptGoogleBbcAndAuthRedirects_resolveAndStayInsideWebViewPolicy() {
        val urls = listOf(
            "https://chatgpt.com",
            "https://auth.openai.com/authorize?client_id=test",
            "https://www.google.com",
            "https://www.bbc.com"
        )
        urls.forEach { url ->
            val validation = UrlValidator.resolveInput(url, SearchEngine.DUCKDUCKGO)
            assertTrue("Expected ValidUrl for $url", validation is UrlValidationResult.ValidUrl)
            assertEquals(LinkAction.LoadInCurrentTab(url), LinkNavigationPolicy.resolve(url))
        }

        val bareDomain = UrlValidator.resolveInput("chatgpt.com", SearchEngine.DUCKDUCKGO)
        assertTrue(bareDomain is UrlValidationResult.ValidUrl)
        assertEquals("https://chatgpt.com", (bareDomain as UrlValidationResult.ValidUrl).normalizedUrl)
    }

    @Test
    fun customTabsLauncher_allowsSafeWebUrlsAndBlocksSslErrorAndUnsafeSchemes() {
        assertTrue(CustomTabsLauncher.canLaunchUrl("https://chatgpt.com", SecurityState.SECURE_HTTPS))
        assertTrue(CustomTabsLauncher.canLaunchUrl("https://www.google.com", SecurityState.SECURE_HTTPS))
        assertTrue(CustomTabsLauncher.canLaunchUrl("https://www.bbc.com", SecurityState.SECURE_HTTPS))
        assertTrue(CustomTabsLauncher.canLaunchUrl("http://example.com", SecurityState.INSECURE_HTTP))

        // Fail closed on SSL errors and unsafe schemes
        assertFalse(CustomTabsLauncher.canLaunchUrl("https://chatgpt.com", SecurityState.SSL_ERROR))
        assertFalse(CustomTabsLauncher.canLaunchUrl(BrowserTab.HOME_URL, SecurityState.HOME))
        assertFalse(CustomTabsLauncher.canLaunchUrl("javascript:alert(1)", SecurityState.SECURE_HTTPS))
        assertFalse(CustomTabsLauncher.canLaunchUrl("file:///etc/passwd", SecurityState.SECURE_HTTPS))
        assertFalse(CustomTabsLauncher.canLaunchUrl("", SecurityState.SECURE_HTTPS))
    }
}
