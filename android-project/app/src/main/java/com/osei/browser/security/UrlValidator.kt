package com.osei.browser.security

import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.UrlValidationResult
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object UrlValidator {

    private val BLOCKED_SCHEMES = setOf(
        "javascript",
        "vbscript",
        "data",
        "file",
        "content",
        "about",
        "blob",
        "chrome",
        "intent"
    )

    private val ALLOWED_SCHEMES = setOf("https", "http")

    private val DOMAIN_REGEX = Regex(
        "^(localhost|([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,63}|(\\d{1,3}\\.){3}\\d{1,3})(:\\d{1,5})?(/.*)?$"
    )

    /**
     * Parses user omnibox input into a validated HTTPS/HTTP URL, a search query, or a blocked/invalid result.
     */
    fun resolveInput(rawInput: String, searchEngine: SearchEngine): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Enter a website address or search term.")
        }

        val schemeCandidate = extractScheme(trimmed)
        if (schemeCandidate != null) {
            val lowerScheme = schemeCandidate.lowercase(Locale.ROOT)
            if (lowerScheme in BLOCKED_SCHEMES) {
                return UrlValidationResult.BlockedScheme(
                    scheme = lowerScheme,
                    reason = "The \"$lowerScheme:\" scheme is blocked by Osei Browser for your security."
                )
            }
            if (lowerScheme !in ALLOWED_SCHEMES) {
                return UrlValidationResult.BlockedScheme(
                    scheme = lowerScheme,
                    reason = "Only HTTPS and HTTP websites can open inside the browser."
                )
            }
            return validateAbsoluteUrl(trimmed)
        }

        val looksLikeUrl = !trimmed.contains(' ') && DOMAIN_REGEX.matches(trimmed)
        if (looksLikeUrl) {
            return validateAbsoluteUrl("https://$trimmed")
        }

        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        val searchUrl = searchEngine.queryTemplate.format(encoded)
        return UrlValidationResult.SearchQuery(query = trimmed, searchUrl = searchUrl)
    }

    /**
     * Strictly validates navigation URLs inside WebViewClient.
     */
    fun isAllowedWebUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val scheme = extractScheme(url)?.lowercase(Locale.ROOT) ?: return false
        if (scheme !in ALLOWED_SCHEMES) return false
        return try {
            val uri = URI(url)
            !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.trim().lowercase(Locale.ROOT).startsWith("https://")
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            URI(url).host.orEmpty().removePrefix("www.")
        } catch (_: Exception) {
            ""
        }
    }

    fun extractScheme(input: String): String? {
        val colonIndex = input.indexOf(':')
        if (colonIndex <= 0) return null
        val slashIndex = input.indexOf('/')
        if (slashIndex in 1 until colonIndex) return null
        val candidate = input.substring(0, colonIndex)
        return if (candidate.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*$"))) candidate else null
    }

    private fun validateAbsoluteUrl(candidate: String): UrlValidationResult {
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
                ?: return UrlValidationResult.Invalid("Missing URL scheme.")
            val host = uri.host
                ?: return UrlValidationResult.Invalid("The address does not contain a valid host name.")
            if (host.contains("..")) {
                return UrlValidationResult.Invalid("The host name is malformed.")
            }
            if (uri.port != -1 && (uri.port < 1 || uri.port > 65535)) {
                return UrlValidationResult.Invalid("Invalid port number.")
            }
            val normalized = uri.toASCIIString()
            UrlValidationResult.ValidUrl(
                normalizedUrl = normalized,
                isHttps = scheme == "https"
            )
        } catch (_: Exception) {
            UrlValidationResult.Invalid("Could not parse the website address.")
        }
    }
}
