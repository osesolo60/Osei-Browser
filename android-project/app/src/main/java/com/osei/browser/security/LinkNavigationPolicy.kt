package com.osei.browser.security

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

sealed class LinkAction {
    data class LoadInCurrentTab(val url: String) : LinkAction()
    data class OpenInNewTab(val url: String) : LinkAction()
    data class ConfirmExternalApp(val url: String, val scheme: String) : LinkAction()
    data class Block(val scheme: String, val reason: String) : LinkAction()
}

/**
 * Pure-Kotlin navigation decision policy for WebView links.
 *
 * Goals:
 * - Keep all valid HTTP and HTTPS browsing (including redirects and web fallbacks
 *   wrapped inside intent:// URLs) inside Osei Browser without launching Chrome.
 * - Route target="_blank" / new-window web links into new Osei Browser tabs.
 * - Require explicit user confirmation for safe non-web schemes (mailto, tel, sms, geo).
 * - Block unsafe or unsupported schemes (javascript, file, content, data, vbscript, etc.).
 */
object LinkNavigationPolicy {

    fun resolve(rawUrl: String?, openInNewTab: Boolean = false): LinkAction {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return LinkAction.Block("", "Empty link blocked.")
        }

        val scheme = UrlValidator.extractScheme(trimmed)?.lowercase(Locale.ROOT)
            ?: return LinkAction.Block("", "Link scheme could not be verified.")

        if (scheme == "https" || scheme == "http") {
            return if (UrlValidator.isAllowedWebUrl(trimmed)) {
                webAction(trimmed, openInNewTab)
            } else {
                LinkAction.Block(scheme, "Malformed web link blocked.")
            }
        }

        if (scheme == "intent") {
            return resolveIntentUri(trimmed, openInNewTab)
        }

        if (SecurityManager.isSafeExternalScheme(scheme)) {
            return LinkAction.ConfirmExternalApp(url = trimmed, scheme = scheme)
        }

        return LinkAction.Block(
            scheme = scheme,
            reason = "Blocked \"$scheme:\" link for your security."
        )
    }

    private fun resolveIntentUri(intentUrl: String, openInNewTab: Boolean): LinkAction {
        val markerIndex = intentUrl.indexOf("#Intent;", ignoreCase = true)
        val beforeFragment = if (markerIndex >= 0) {
            intentUrl.substring(0, markerIndex)
        } else {
            intentUrl.substringBefore('#')
        }
        val fragment = if (markerIndex >= 0) {
            intentUrl.substring(markerIndex + "#Intent;".length)
        } else {
            ""
        }

        val parts = fragment.split(';').filter { it.isNotBlank() && !it.equals("end", ignoreCase = true) }
        var fallbackRaw: String? = null
        var innerScheme: String? = null

        for (part in parts) {
            when {
                part.startsWith("S.browser_fallback_url=", ignoreCase = true) -> {
                    fallbackRaw = part.substringAfter('=')
                }
                part.startsWith("scheme=", ignoreCase = true) -> {
                    innerScheme = part.substringAfter('=').trim().lowercase(Locale.ROOT)
                }
            }
        }

        // Prefer a validated HTTP/HTTPS browser fallback URL so browsing stays inside Osei Browser.
        if (!fallbackRaw.isNullOrBlank()) {
            val decoded = runCatching {
                URLDecoder.decode(fallbackRaw, StandardCharsets.UTF_8.name())
            }.getOrNull()
            if (UrlValidator.isAllowedWebUrl(decoded)) {
                return webAction(decoded!!, openInNewTab)
            }
        }

        // Reconstruct safe HTTP/HTTPS or confirmed external URL from intent://<rest>#Intent;scheme=...;end.
        val body = beforeFragment.removePrefix("intent:").removePrefix("INTENT:")
        if (innerScheme == "https" || innerScheme == "http") {
            val normalizedRest = if (body.startsWith("//")) body else "//${body.trimStart('/')}"
            val candidate = "$innerScheme:$normalizedRest"
            if (UrlValidator.isAllowedWebUrl(candidate)) {
                return webAction(candidate, openInNewTab)
            }
        } else if (innerScheme != null && SecurityManager.isSafeExternalScheme(innerScheme)) {
            val normalizedRest = body.removePrefix("//")
            if (normalizedRest.isNotBlank()) {
                return LinkAction.ConfirmExternalApp(
                    url = "$innerScheme:$normalizedRest",
                    scheme = innerScheme
                )
            }
        }

        return LinkAction.Block(
            scheme = "intent",
            reason = "Blocked external app link to keep browsing inside Osei Browser."
        )
    }

    private fun webAction(url: String, openInNewTab: Boolean): LinkAction =
        if (openInNewTab) LinkAction.OpenInNewTab(url) else LinkAction.LoadInCurrentTab(url)
}
