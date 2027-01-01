package com.osei.browser.security

import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import java.util.Locale

data class DownloadSafetyAssessment(
    val sanitizedFilename: String,
    val isRisky: Boolean,
    val reason: String?
)

object SecurityManager {

    private val HIGH_RISK_EXTENSIONS = setOf(
        "apk", "apks", "xapk", "exe", "msi", "bat", "cmd", "sh",
        "jar", "scr", "com", "vbs", "js", "jse", "ps1", "hta", "dex"
    )

    private val HIGH_RISK_MIME_TYPES = setOf(
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-sh",
        "application/java-archive",
        "application/x-bat"
    )

    private val EXTERNAL_ALLOWED_SCHEMES = setOf("mailto", "tel", "sms", "geo")

    /**
     * Converts an Android SSL error code to a clear, plain-language warning.
     * Osei Browser NEVER proceeds past invalid certificates.
     */
    fun describeSslError(error: SslError?): String {
        return when (error?.primaryError) {
            SslError.SSL_EXPIRED -> "This website's security certificate has expired."
            SslError.SSL_IDMISMATCH -> "The security certificate does not match this domain name."
            SslError.SSL_NOTYETVALID -> "This website's security certificate is not valid yet."
            SslError.SSL_UNTRUSTED -> "The certificate authority for this website is not trusted."
            SslError.SSL_DATE_INVALID -> "The certificate date is invalid. Check your device clock."
            else -> "A secure HTTPS connection could not be verified for this website."
        }
    }

    /**
     * Evaluates download safety and sanitizes filenames to prevent path traversal or misleading characters.
     */
    fun assessDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): DownloadSafetyAssessment {
        // Keep this logic independent of Android framework helpers so it also works
        // in local JVM unit tests, where Android SDK methods are not implemented.
        val dispositionFilename = contentDisposition
            ?.let { disposition ->
                Regex("""filename\\*?=(?:UTF-8''|\\")?([^";]+)""", RegexOption.IGNORE_CASE)
                    .find(disposition)?.groupValues?.getOrNull(1)?.trim()?.trim('"')
            }
            ?.takeIf { it.isNotBlank() }
        val urlFilename = runCatching {
            java.net.URI(url).rawPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val mimeExtension = when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)) {
            "application/vnd.android.package-archive" -> "apk"
            "application/x-msdownload" -> "exe"
            "application/pdf" -> "pdf"
            "text/plain" -> "txt"
            else -> "bin"
        }
        val guessed = dispositionFilename ?: urlFilename ?: "download.$mimeExtension"
        val sanitized = sanitizeFilename(guessed)
        val ext = sanitized.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val normalizedMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()

        val riskyByExt = ext in HIGH_RISK_EXTENSIONS
        val riskyByMime = normalizedMime != null && normalizedMime in HIGH_RISK_MIME_TYPES

        val reason = when {
            ext in setOf("apk", "apks", "xapk", "dex") ||
                normalizedMime == "application/vnd.android.package-archive" ->
                "Android app installer files (.${ext.ifEmpty { "apk" }}) can install untrusted software. Only download from sources you trust."
            riskyByExt || riskyByMime ->
                "Executable or script files (.${ext.ifEmpty { "bin" }}) may harm your device or execute unwanted code."
            !UrlValidator.isHttpsUrl(url) ->
                "This file is being downloaded over unencrypted HTTP and could be altered in transit."
            else -> null
        }

        return DownloadSafetyAssessment(
            sanitizedFilename = sanitized,
            isRisky = riskyByExt || riskyByMime || !UrlValidator.isHttpsUrl(url),
            reason = reason
        )
    }

    fun sanitizeFilename(rawName: String?): String {
        if (rawName.isNullOrBlank()) return "download.bin"
        val leaf = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .trimStart('.')
            .take(120)
        return leaf.ifBlank { "download.bin" }
    }

    /**
     * Sanitizes a relative download subdirectory so path traversal segments (".." / ".")
     * can never escape Android's public Downloads folder.
     */
    fun sanitizeSubDirectory(rawDirectory: String?): String {
        if (rawDirectory.isNullOrBlank()) return "OseiBrowser"
        val stripped = rawDirectory
            .replace('\\', '/')
            .removePrefix("/")
            .removePrefix("Downloads/")
        val safeSegments = stripped
            .split('/')
            .map { it.trim().replace(Regex("[^a-zA-Z0-9._\\-]"), "_") }
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .take(4)
        return if (safeSegments.isEmpty()) "OseiBrowser" else safeSegments.joinToString("/")
    }

    fun isSafeExternalScheme(scheme: String?): Boolean {
        if (scheme.isNullOrBlank()) return false
        return scheme.lowercase(Locale.ROOT) in EXTERNAL_ALLOWED_SCHEMES
    }

    /**
     * Clears cookies, WebView cache, and web storage ONLY when explicitly confirmed by
     * the user OR running inside the isolated ":private" OS process.
     */
    fun clearSessionData(
        webView: WebView?,
        isIsolatedPrivateProcess: Boolean,
        userConfirmedClearAll: Boolean,
        clearCookies: Boolean = true,
        clearCache: Boolean = true,
        clearWebStorage: Boolean = true
    ) {
        if (clearCache) {
            webView?.clearCache(true)
            webView?.clearFormData()
            webView?.clearHistory()
        }
        val mayWipeGlobals = PrivateBrowsingPolicy.canSafelyWipeWebViewData(
            isIsolatedPrivateProcess = isIsolatedPrivateProcess,
            userExplicitlyRequestedClearAll = userConfirmedClearAll
        )
        if (!mayWipeGlobals) return

        if (clearWebStorage) {
            WebStorage.getInstance().deleteAllData()
        }
        if (clearCookies) {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        }
    }
}
