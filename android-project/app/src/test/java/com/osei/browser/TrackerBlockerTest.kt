package com.osei.browser

import com.osei.browser.security.TrackerBlocker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerBlockerTest {

    @Test
    fun shouldBlockRequest_blocksKnownThirdPartyTrackers() {
        assertTrue(
            TrackerBlocker.shouldBlockRequest(
                requestUrl = "https://www.google-analytics.com/analytics.js",
                pageUrl = "https://www.wikipedia.org/wiki/Kotlin"
            )
        )
        assertTrue(
            TrackerBlocker.shouldBlockRequest(
                requestUrl = "https://cdn.taboola.com/libtrc/feed.js",
                pageUrl = "https://example.org/news"
            )
        )
        assertTrue(
            TrackerBlocker.shouldBlockRequest(
                requestUrl = "https://securepubads.g.doubleclick.net/tag/js/gpt.js",
                pageUrl = "https://example.com"
            )
        )
    }

    @Test
    fun shouldBlockRequest_allowsNormalThirdPartyAndFirstPartyResources() {
        assertFalse(
            TrackerBlocker.shouldBlockRequest(
                requestUrl = "https://upload.wikimedia.org/wikipedia/commons/a/a9/Example.jpg",
                pageUrl = "https://www.wikipedia.org/wiki/Kotlin"
            )
        )
        assertFalse(
            TrackerBlocker.shouldBlockRequest(
                requestUrl = "https://static.hotjar.com/app.js",
                pageUrl = "https://www.hotjar.com/docs"
            )
        )
    }

    @Test
    fun ruleCount_isPositive() {
        assertTrue(TrackerBlocker.ruleCount() > 20)
    }
}
