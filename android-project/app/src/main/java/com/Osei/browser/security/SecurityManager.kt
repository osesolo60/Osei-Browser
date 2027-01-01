package com.Osei.browser.security

import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.URLUtil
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
        val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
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

    fun isSafeExternalScheme(scheme: String?): Boolean {
        if (scheme.isNullOrBlank()) return false
        return scheme.lowercase(Locale.ROOT) in EXTERNAL_ALLOWED_SCHEMES
    }

    /**
     * Clears cookies, WebView cache, and web storage when exiting incognito mode
     * or when the user chooses to clear browsing data.
     */
    fun clearSessionData(
        webView: WebView?,
        clearCookies: Boolean = true,
        clearCache: Boolean = true,
        clearWebStorage: Boolean = true
    ) {
        if (clearCache) {
            webView?.clearCache(true)
            webView?.clearFormData()
            webView?.clearHistory()
        }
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
