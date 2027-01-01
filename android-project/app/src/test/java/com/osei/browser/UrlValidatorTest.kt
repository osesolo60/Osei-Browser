package com.osei.browser

import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.UrlValidationResult
import com.osei.browser.security.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun resolveInput_blocksDangerousSchemes() {
        val blocked = listOf(
            "javascript:alert(1)",
            "file:///etc/passwd",
            "data:text/html,<script>alert(1)</script>",
            "content://com.android.contacts/data",
            "vbscript:msgbox(1)",
            "intent://scan/#Intent;end"
        )
        blocked.forEach { input ->
            val result = UrlValidator.resolveInput(input, SearchEngine.DUCKDUCKGO)
            assertTrue("Expected blocked scheme for $input", result is UrlValidationResult.BlockedScheme)
        }
    }

    @Test
    fun resolveInput_normalizesDomainToHttps() {
        val result = UrlValidator.resolveInput("example.com/docs", SearchEngine.DUCKDUCKGO)
        assertTrue(result is UrlValidationResult.ValidUrl)
        val valid = result as UrlValidationResult.ValidUrl
        assertEquals("https://example.com/docs", valid.normalizedUrl)
        assertTrue(valid.isHttps)
    }

    @Test
    fun resolveInput_routesPlainTextToSelectedSearchEngine() {
        val result = UrlValidator.resolveInput("kotlin coroutines guide", SearchEngine.BRAVE)
        assertTrue(result is UrlValidationResult.SearchQuery)
        val query = result as UrlValidationResult.SearchQuery
        assertTrue(query.searchUrl.startsWith("https://search.brave.com/search?q="))
        assertTrue(query.searchUrl.contains("kotlin+coroutines+guide"))
    }

    @Test
    fun isAllowedWebUrl_acceptsOnlyHttpAndHttps() {
        assertTrue(UrlValidator.isAllowedWebUrl("https://www.wikipedia.org"))
        assertTrue(UrlValidator.isAllowedWebUrl("http://example.org"))
        assertFalse(UrlValidator.isAllowedWebUrl("javascript:void(0)"))
        assertFalse(UrlValidator.isAllowedWebUrl("file:///sdcard/secret.txt"))
        assertFalse(UrlValidator.isAllowedWebUrl(""))
    }

    @Test
    fun extractHost_stripsWwwPrefix() {
        assertEquals("wikipedia.org", UrlValidator.extractHost("https://www.wikipedia.org/wiki/Kotlin"))
    }
}
