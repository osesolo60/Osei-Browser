package com.osei.browser.domain

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class GoogleSearchCategory(
    val id: String,
    val label: String
) {
    AI_MODE("ai_mode", "AI Mode"),
    ALL("all", "All"),
    IMAGES("images", "Images"),
    VIDEOS("videos", "Videos"),
    NEWS("news", "News"),
    MAPS("maps", "Maps"),
    WEB("web", "Web"),
    BOOKS("books", "Books"),
    FORUMS("forums", "Forums");

    companion object {
        fun fromId(id: String?): GoogleSearchCategory =
            entries.firstOrNull { it.id == id } ?: AI_MODE
    }
}

/**
 * Pure-Kotlin builder and parser for Google Search and Google AI Mode URLs.
 * Uses Google's official web search URL parameters (`udm`, `tbm`, and Google Maps Search)
 * so all searches load genuinely inside Osei Browser's native WebView without external AI APIs.
 */
object GoogleSearchUrlBuilder {

    fun buildSearchUrl(query: String, category: GoogleSearchCategory): String {
        val trimmed = query.trim()
        val encoded = if (trimmed.isNotEmpty()) {
            URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        } else {
            ""
        }

        return when (category) {
            GoogleSearchCategory.AI_MODE ->
                if (encoded.isEmpty()) "https://www.google.com/search?udm=50&aep=1"
                else "https://www.google.com/search?udm=50&aep=1&q=$encoded"

            GoogleSearchCategory.ALL ->
                if (encoded.isEmpty()) "https://www.google.com"
                else "https://www.google.com/search?q=$encoded"

            GoogleSearchCategory.IMAGES ->
                if (encoded.isEmpty()) "https://www.google.com/imghp"
                else "https://www.google.com/search?udm=2&q=$encoded"

            GoogleSearchCategory.VIDEOS ->
                if (encoded.isEmpty()) "https://www.google.com/videohp"
                else "https://www.google.com/search?udm=7&q=$encoded"

            GoogleSearchCategory.NEWS ->
                if (encoded.isEmpty()) "https://news.google.com"
                else "https://www.google.com/search?tbm=nws&q=$encoded"

            GoogleSearchCategory.MAPS ->
                if (encoded.isEmpty()) "https://www.google.com/maps"
                else "https://www.google.com/maps/search/?api=1&query=$encoded"

            GoogleSearchCategory.WEB ->
                if (encoded.isEmpty()) "https://www.google.com/search?udm=14"
                else "https://www.google.com/search?udm=14&q=$encoded"

            GoogleSearchCategory.BOOKS ->
                if (encoded.isEmpty()) "https://books.google.com"
                else "https://www.google.com/search?tbm=bks&q=$encoded"

            GoogleSearchCategory.FORUMS ->
                if (encoded.isEmpty()) "https://www.google.com/search?udm=18"
                else "https://www.google.com/search?udm=18&q=$encoded"
        }
    }

    fun buildStandardGoogleSearchUrl(query: String): String =
        buildSearchUrl(query, GoogleSearchCategory.ALL)

    private val GOOGLE_REGIONAL_HOST_REGEX =
        Regex("^(?:m\\.)?google\\.(?:com|co\\.[a-z]{2}|com\\.[a-z]{2}|[a-z]{2,3})$")

    private fun isGoogleSearchHost(host: String): Boolean =
        GOOGLE_REGIONAL_HOST_REGEX.matches(host)

    fun isGoogleSearchUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val params = parseQueryParams(uri.rawQuery)
        val hasSearchParams =
            params.containsKey("udm") ||
                params.containsKey("tbm") ||
                params["aep"] == "1" ||
                !params["q"].isNullOrBlank()
        return when {
            host == "news.google.com" || host == "books.google.com" -> true
            isGoogleSearchHost(host) ->
                path.startsWith("/search") ||
                    path.startsWith("/maps") ||
                    path.startsWith("/imghp") ||
                    path.startsWith("/videohp") ||
                    path.startsWith("/aimode") ||
                    ((path.isEmpty() || path == "/" || path.startsWith("/webhp")) && hasSearchParams)
            else -> false
        }
    }

    fun detectCategoryFromUrl(url: String?): GoogleSearchCategory? {
        if (!isGoogleSearchUrl(url)) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return null
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val params = parseQueryParams(uri.rawQuery)

        if (host == "news.google.com") return GoogleSearchCategory.NEWS
        if (host == "books.google.com") return GoogleSearchCategory.BOOKS
        if (path.startsWith("/maps")) return GoogleSearchCategory.MAPS
        if (path.startsWith("/imghp")) return GoogleSearchCategory.IMAGES
        if (path.startsWith("/videohp")) return GoogleSearchCategory.VIDEOS
        if (path.startsWith("/aimode")) return GoogleSearchCategory.AI_MODE

        return when (params["udm"]) {
            "50" -> GoogleSearchCategory.AI_MODE
            "2" -> GoogleSearchCategory.IMAGES
            "7" -> GoogleSearchCategory.VIDEOS
            "12" -> GoogleSearchCategory.NEWS
            "14" -> GoogleSearchCategory.WEB
            "36" -> GoogleSearchCategory.BOOKS
            "18" -> GoogleSearchCategory.FORUMS
            else -> when (params["tbm"]) {
                "isch" -> GoogleSearchCategory.IMAGES
                "vid" -> GoogleSearchCategory.VIDEOS
                "nws" -> GoogleSearchCategory.NEWS
                "map", "lcl" -> GoogleSearchCategory.MAPS
                "bks" -> GoogleSearchCategory.BOOKS
                else -> if (params["aep"] == "1") GoogleSearchCategory.AI_MODE else GoogleSearchCategory.ALL
            }
        }
    }

    fun extractQueryFromUrl(url: String?): String {
        if (!isGoogleSearchUrl(url)) return ""
        val uri = runCatching { URI(url) }.getOrNull() ?: return ""
        val params = parseQueryParams(uri.rawQuery)
        val raw = params["q"] ?: params["query"] ?: return ""
        return raw.trim()
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = decodeQueryComponent(key)
            val decodedVal = decodeQueryComponent(value)
            if (decodedKey.isNotEmpty()) {
                result[decodedKey] = decodedVal
            }
        }
        return result
    }

    private fun decodeQueryComponent(component: String): String {
        return runCatching {
            URLDecoder.decode(component, StandardCharsets.UTF_8.name())
        }.getOrDefault(component)
    }
}
