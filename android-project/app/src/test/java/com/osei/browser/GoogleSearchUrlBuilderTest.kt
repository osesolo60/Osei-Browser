package com.osei.browser

import com.osei.browser.domain.GoogleSearchCategory
import com.osei.browser.domain.GoogleSearchUrlBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSearchUrlBuilderTest {

    @Test
    fun buildSearchUrl_encodesQueryForEveryGoogleCategory() {
        val query = "kotlin coroutines & compose"
        val encoded = "kotlin+coroutines+%26+compose"

        assertEquals(
            "https://www.google.com/search?udm=50&aep=1&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.AI_MODE)
        )
        assertEquals(
            "https://www.google.com/search?q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.ALL)
        )
        assertEquals(
            "https://www.google.com/search?udm=2&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.IMAGES)
        )
        assertEquals(
            "https://www.google.com/search?udm=7&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.VIDEOS)
        )
        assertEquals(
            "https://www.google.com/search?tbm=nws&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.NEWS)
        )
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.MAPS)
        )
        assertEquals(
            "https://www.google.com/search?udm=14&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.WEB)
        )
        assertEquals(
            "https://www.google.com/search?tbm=bks&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.BOOKS)
        )
        assertEquals(
            "https://www.google.com/search?udm=18&q=$encoded",
            GoogleSearchUrlBuilder.buildSearchUrl(query, GoogleSearchCategory.FORUMS)
        )
    }

    @Test
    fun buildSearchUrl_emptyQuery_returnsCategoryLandingUrls() {
        assertEquals(
            "https://www.google.com/search?udm=50&aep=1",
            GoogleSearchUrlBuilder.buildSearchUrl("   ", GoogleSearchCategory.AI_MODE)
        )
        assertEquals(
            "https://www.google.com",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.ALL)
        )
        assertEquals(
            "https://www.google.com/imghp",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.IMAGES)
        )
        assertEquals(
            "https://www.google.com/videohp",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.VIDEOS)
        )
        assertEquals(
            "https://news.google.com",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.NEWS)
        )
        assertEquals(
            "https://www.google.com/maps",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.MAPS)
        )
        assertEquals(
            "https://www.google.com/search?udm=14",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.WEB)
        )
        assertEquals(
            "https://books.google.com",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.BOOKS)
        )
        assertEquals(
            "https://www.google.com/search?udm=18",
            GoogleSearchUrlBuilder.buildSearchUrl("", GoogleSearchCategory.FORUMS)
        )
    }

    @Test
    fun buildStandardGoogleSearchUrl_matchesAllCategory() {
        assertEquals(
            "https://www.google.com/search?q=android+14",
            GoogleSearchUrlBuilder.buildStandardGoogleSearchUrl("android 14")
        )
    }

    @Test
    fun detectCategoryFromUrl_roundTripsAllCategoriesAndExtractsQueries() {
        GoogleSearchCategory.entries.forEach { category ->
            val url = GoogleSearchUrlBuilder.buildSearchUrl("osei browser test", category)
            assertTrue("Expected Google search URL for $category: $url", GoogleSearchUrlBuilder.isGoogleSearchUrl(url))
            assertEquals(category, GoogleSearchUrlBuilder.detectCategoryFromUrl(url))
            assertEquals("osei browser test", GoogleSearchUrlBuilder.extractQueryFromUrl(url))
        }
    }

    @Test
    fun isGoogleSearchUrl_supportsRegionalDomainsAndRejectsNonSearchHosts() {
        assertTrue(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://www.google.co.uk/search?udm=50&aep=1&q=news"))
        assertTrue(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://www.google.com.gh/search?q=accra"))
        assertTrue(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://www.google.com/?udm=50&aep=1&q=compose"))
        assertEquals(
            GoogleSearchCategory.AI_MODE,
            GoogleSearchUrlBuilder.detectCategoryFromUrl("https://www.google.ca/search?udm=50&aep=1&q=compose")
        )
        assertEquals(
            GoogleSearchCategory.AI_MODE,
            GoogleSearchUrlBuilder.detectCategoryFromUrl("https://www.google.com/search?aep=1&udm=50&q=compose")
        )
        assertEquals(
            GoogleSearchCategory.AI_MODE,
            GoogleSearchUrlBuilder.detectCategoryFromUrl("https://www.google.com/search?aep=1&q=compose")
        )
        assertEquals(
            GoogleSearchCategory.AI_MODE,
            GoogleSearchUrlBuilder.detectCategoryFromUrl("https://www.google.com/search?udm=50&q=compose")
        )
        assertEquals(
            GoogleSearchCategory.AI_MODE,
            GoogleSearchUrlBuilder.detectCategoryFromUrl("https://www.google.com/?udm=50&aep=1")
        )
        assertEquals(
            "compose",
            GoogleSearchUrlBuilder.extractQueryFromUrl("https://www.google.ca/search?udm=50&aep=1&q=compose")
        )

        assertFalse(GoogleSearchUrlBuilder.isGoogleSearchUrl(null))
        assertFalse(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://chatgpt.com"))
        assertFalse(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://www.bbc.com/news"))
        assertFalse(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://accounts.google.com/signin"))
        assertFalse(GoogleSearchUrlBuilder.isGoogleSearchUrl("https://aistudio.google.com/prompts/new_chat"))
        assertNull(GoogleSearchUrlBuilder.detectCategoryFromUrl("https://example.com/search?q=test"))
        assertEquals("", GoogleSearchUrlBuilder.extractQueryFromUrl("https://duckduckgo.com/?q=test"))
    }
}
