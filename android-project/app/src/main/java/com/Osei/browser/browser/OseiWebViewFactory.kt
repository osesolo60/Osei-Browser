package com.Osei.browser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.Osei.browser.domain.BrowserSettings
import com.Osei.browser.domain.PendingDownloadRequest
import com.Osei.browser.domain.PendingExternalAppRequest
import com.Osei.browser.domain.PendingSslErrorInfo
import com.Osei.browser.domain.SecurityState
import com.Osei.browser.security.SecurityManager
import com.Osei.browser.security.UrlValidator

interface BrowserWebViewCallbacks {
    fun onPageStarted(url: String)
    fun onPageFinished(url: String, title: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(progress: Int)
    fun onTitleChanged(title: String)
    fun onSecurityStateChanged(state: SecurityState, sslInfo: PendingSslErrorInfo? = null)
    fun onPageError(description: String)
    fun onDownloadRequested(request: PendingDownloadRequest)
    fun onExternalAppRequested(request: PendingExternalAppRequest)
    fun onFileChooserRequested(
        filePathCallback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean
    fun onGeolocationPermissionPrompt(origin: String, callback: GeolocationPermissions.Callback)
    fun onWebPermissionPrompt(request: PermissionRequest)
}

object OseiWebViewFactory {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        isIncognito: Boolean,
        settings: BrowserSettings,
        desktopMode: Boolean,
        callbacks: BrowserWebViewCallbacks
    ): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // No JavaScript bridge (addJavascriptInterface) is ever registered on untrusted content.
            applySettings(this, isIncognito, settings, desktopMode)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val uri = request.url ?: return true
                    val url = uri.toString()
                    val scheme = uri.scheme?.lowercase() ?: return true

                    if (UrlValidator.isAllowedWebUrl(url)) {
                        return false
                    }
                    if (SecurityManager.isSafeExternalScheme(scheme)) {
                        callbacks.onExternalAppRequested(
                            PendingExternalAppRequest(url = url, scheme = scheme)
                        )
                    }
                    // Block unsafe schemes such as javascript:, file:, content:, data:, intent:
                    return true
                }

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    callbacks.onPageStarted(url)
                    val state = if (UrlValidator.isHttpsUrl(url)) {
                        SecurityState.SECURE_HTTPS
                    } else {
                        SecurityState.INSECURE_HTTP
                    }
                    callbacks.onSecurityStateChanged(state)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    callbacks.onPageFinished(
                        url = url,
                        title = view.title.orEmpty().ifBlank { UrlValidator.extractHost(url) },
                        canGoBack = view.canGoBack(),
                        canGoForward = view.canGoForward()
                    )
                }

                override fun onReceivedSslError(
                    view: WebView,
                    handler: SslErrorHandler,
                    error: SslError
                ) {
                    // Fail closed: invalid SSL certificates are NEVER bypassed.
                    handler.cancel()
                    val message = SecurityManager.describeSslError(error)
                    val host = UrlValidator.extractHost(error.url ?: view.url)
                    callbacks.onSecurityStateChanged(
                        SecurityState.SSL_ERROR,
                        PendingSslErrorInfo(host = host, errorMessage = message)
                    )
                    callbacks.onPageError(message)
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    super.onReceivedError(view, request, error)
                    if (request.isForMainFrame) {
                        val description = error.description?.toString()
                            ?: "Unable to load this webpage."
                        callbacks.onPageError(description)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    callbacks.onProgressChanged(newProgress)
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (!title.isNullOrBlank()) {
                        callbacks.onTitleChanged(title)
                    }
                }

                override fun onShowFileChooser(
                    webView: WebView,
                    filePathCallback: ValueCallback<Array<Uri>>,
                    fileChooserParams: FileChooserParams
                ): Boolean {
                    return callbacks.onFileChooserRequested(filePathCallback, fileChooserParams)
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String,
                    callback: GeolocationPermissions.Callback
                ) {
                    callbacks.onGeolocationPermissionPrompt(origin, callback)
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    callbacks.onWebPermissionPrompt(request)
                }
            }

            setDownloadListener { url, _, contentDisposition, mimeType, contentLength ->
                if (!UrlValidator.isAllowedWebUrl(url)) return@setDownloadListener
                val assessment = SecurityManager.assessDownload(url, contentDisposition, mimeType)
                callbacks.onDownloadRequested(
                    PendingDownloadRequest(
                        url = url,
                        suggestedFilename = assessment.sanitizedFilename,
                        mimeType = mimeType,
                        contentLength = contentLength,
                        isRiskyFileType = assessment.isRisky,
                        riskReason = assessment.reason
                    )
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySettings(
        webView: WebView,
        isIncognito: Boolean,
        settings: BrowserSettings,
        desktopMode: Boolean
    ) {
        val ws = webView.settings
        ws.javaScriptEnabled = settings.javascriptEnabled
        ws.domStorageEnabled = !isIncognito
        ws.databaseEnabled = !isIncognito
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        @Suppress("DEPRECATION")
        ws.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        ws.allowUniversalAccessFromFileURLs = false
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.javaScriptCanOpenWindowsAutomatically = !settings.blockPopups
        ws.setSupportMultipleWindows(false)
        ws.builtInZoomControls = true
        ws.displayZoomControls = false
        ws.useWideViewPort = desktopMode
        ws.loadWithOverviewMode = desktopMode
        ws.textZoom = settings.textZoomPercent.coerceIn(75, 200)
        ws.cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        ws.userAgentString = if (desktopMode) DESKTOP_USER_AGENT else WebSettings.getDefaultUserAgent(webView.context)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(ws, true)
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(!isIncognito && settings.cookiesEnabled)
        cookieManager.setAcceptThirdPartyCookies(
            webView,
            !isIncognito && settings.cookiesEnabled && settings.thirdPartyCookiesEnabled
        )
    }

    fun buildRequestHeaders(settings: BrowserSettings): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        if (settings.doNotTrack) {
            headers["DNT"] = "1"
            headers["Sec-GPC"] = "1"
        }
        return headers
    }
}
