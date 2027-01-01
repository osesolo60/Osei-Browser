package com.osei.browser.security

import java.net.URI
import java.util.Locale

/**
 * Lightweight, transparent host-based tracker and known ad-network blocker.
 * Runs locally inside WebViewClient.shouldInterceptRequest with zero remote calls.
 */
object TrackerBlocker {

    private val BLOCKED_EXACT_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "adservice.google.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "bat.bing.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "analytics.tiktok.com",
        "ads.yahoo.com",
        "scorecardresearch.com",
        "quantserve.com",
        "outbrain.com",
        "taboola.com",
        "criteo.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com",
        "hotjar.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "bugsnag.com",
        "chartbeat.com",
        "newrelic.com"
    )

    /**
     * Returns true when a sub-resource request host matches a known tracker domain
     * and belongs to a third-party domain relative to the active top-level page.
     */
    fun shouldBlockRequest(requestUrl: String?, pageUrl: String?): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        val requestHost = extractHost(requestUrl) ?: return false
        val pageHost = pageUrl?.let { extractHost(it) }

        // Never block first-party resources on the site the user intentionally opened.
        if (pageHost != null && isSameSite(requestHost, pageHost)) {
            return false
        }

        return matchesBlockedHost(requestHost)
    }

    fun matchesBlockedHost(host: String): Boolean {
        val lower = host.lowercase(Locale.ROOT).trimEnd('.')
        return BLOCKED_EXACT_HOSTS.any { blocked ->
            lower == blocked || lower.endsWith(".$blocked")
        }
    }

    fun ruleCount(): Int = BLOCKED_EXACT_HOSTS.size

    private fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.")
        } catch (_: Exception) {
            null
        }
    }

    private fun isSameSite(hostA: String, hostB: String): Boolean {
        if (hostA == hostB) return true
        val partsA = hostA.split('.')
        val partsB = hostB.split('.')
        if (partsA.size < 2 || partsB.size < 2) return false
        val rootA = partsA.takeLast(2).joinToString(".")
        val rootB = partsB.takeLast(2).joinToString(".")
        return rootA == rootB
    }
}
