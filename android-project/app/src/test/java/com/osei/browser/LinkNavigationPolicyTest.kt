package com.osei.browser

import com.osei.browser.security.LinkAction
import com.osei.browser.security.LinkNavigationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkNavigationPolicyTest {

    @Test
    fun standardWebSitesStayInsideCurrentTab() {
        val urls = listOf(
            "https://www.google.com",
            "https://www.google.com/search?q=osei+browser",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://m.facebook.com",
            "https://web.whatsapp.com",
            "http://example.com/page"
        )
        urls.forEach { url ->
            val action = LinkNavigationPolicy.resolve(url, openInNewTab = false)
            assertEquals(LinkAction.LoadInCurrentTab(url), action)
        }
    }

    @Test
    fun targetBlankLinksOpenInNewOseiTab() {
        val url = "https://developer.android.com/guide"
        val action = LinkNavigationPolicy.resolve(url, openInNewTab = true)
        assertEquals(LinkAction.OpenInNewTab(url), action)
    }

    @Test
    fun intentUriWithBrowserFallbackLoadsInsideBrowser() {
        val intentUrl =
            "intent://m.youtube.com/watch?v=abc123#Intent;package=com.google.android.youtube;" +
                "scheme=https;S.browser_fallback_url=https%3A%2F%2Fm.youtube.com%2Fwatch%3Fv%3Dabc123;end"
        val action = LinkNavigationPolicy.resolve(intentUrl, openInNewTab = false)
        assertEquals(
            LinkAction.LoadInCurrentTab("https://m.youtube.com/watch?v=abc123"),
            action
        )
    }

    @Test
    fun intentUriWithHttpsSchemeAndNoFallbackReconstructsWebUrl() {
        val intentUrl =
            "intent://www.google.com/search?q=hello#Intent;scheme=https;package=com.android.chrome;end"
        val action = LinkNavigationPolicy.resolve(intentUrl, openInNewTab = true)
        assertEquals(
            LinkAction.OpenInNewTab("https://www.google.com/search?q=hello"),
            action
        )
    }

    @Test
    fun intentUriWithTelSchemePromptsForConfirmation() {
        val intentUrl = "intent://+15551234567#Intent;scheme=tel;end"
        val action = LinkNavigationPolicy.resolve(intentUrl)
        assertEquals(
            LinkAction.ConfirmExternalApp("tel:+15551234567", "tel"),
            action
        )
    }

    @Test
    fun safeExternalSchemesRequireExplicitConfirmation() {
        assertEquals(
            LinkAction.ConfirmExternalApp("mailto:hello@example.com", "mailto"),
            LinkNavigationPolicy.resolve("mailto:hello@example.com")
        )
        assertEquals(
            LinkAction.ConfirmExternalApp("tel:+1234567890", "tel"),
            LinkNavigationPolicy.resolve("tel:+1234567890")
        )
    }

    @Test
    fun unsafeSchemesAndOpaqueIntentsAreBlocked() {
        val blocked = listOf(
            "javascript:alert(1)",
            "file:///etc/passwd",
            "content://com.android.contacts/contacts",
            "data:text/html,<script>alert(1)</script>",
            "vbscript:msgbox(1)",
            "intent://details?id=com.evil.app#Intent;scheme=market;package=com.android.vending;end",
            "intent://evil#Intent;scheme=javascript;end",
            "intent://#Intent;S.browser_fallback_url=javascript%3Aalert(1);end"
        )
        blocked.forEach { url ->
            val action = LinkNavigationPolicy.resolve(url)
            assertTrue("Expected blocked action for $url but got $action", action is LinkAction.Block)
        }
    }
}
