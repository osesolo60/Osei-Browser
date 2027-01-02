package com.osei.browser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.osei.browser.autofill.AutofillPolicy
import com.osei.browser.domain.BrowserSettings
import com.osei.browser.domain.PendingDownloadRequest
import com.osei.browser.domain.PendingExternalAppRequest
import com.osei.browser.domain.PendingSslErrorInfo
import com.osei.browser.domain.SecurityState
import com.osei.browser.security.LinkAction
import com.osei.browser.security.LinkNavigationPolicy
import com.osei.browser.security.PrivateBrowsingPolicy
import com.osei.browser.security.SecurityManager
import com.osei.browser.security.TrackerBlocker
import com.osei.browser.security.UrlValidator
import java.io.ByteArrayInputStream

interface BrowserWebViewCallbacks {
    fun onPageStarted(url: String)
    fun onPageFinished(url: String, title: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onVisitedHistoryUpdated(url: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(progress: Int)
    fun onTitleChanged(title: String)
    fun onSecurityStateChanged(state: SecurityState, sslInfo: PendingSslErrorInfo? = null)
    fun onTrackerBlocked()
    fun onPageError(description: String)
    fun onOpenInNewTab(url: String)
    fun onBlockedLink(reason: String)
    fun onDownloadRequested(request: PendingDownloadRequest)
    fun onExternalAppRequested(request: PendingExternalAppRequest)
    fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onHideCustomView()
    fun onFileChooserRequested(
        filePathCallback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean
    fun onGeolocationPermissionPrompt(origin: String, callback: GeolocationPermissions.Callback)
    fun onGeolocationPermissionHidden()
    fun onWebPermissionPrompt(request: PermissionRequest)
    fun onWebPermissionCanceled(request: PermissionRequest)
}

object OseiWebViewFactory {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        isIncognito: Boolean,
        isIsolatedPrivateProcess: Boolean,
        settingsProvider: () -> BrowserSettings,
        desktopMode: Boolean,
        callbacks: BrowserWebViewCallbacks
    ): WebView {
        val initialSettings = settingsProvider()
        // Prevent infinite http->https->http redirect loops on HTTP-only hosts
        val upgradedHosts = mutableSetOf<String>()
        var lastProgressBucket = -1

        fun handleNavigationUrl(
            view: WebView,
            url: String,
            isMainFrame: Boolean,
            openInNewTab: Boolean
        ): Boolean {
            return when (val action = LinkNavigationPolicy.resolve(url, openInNewTab)) {
                is LinkAction.LoadInCurrentTab -> {
                    val uri = runCatching { Uri.parse(action.url) }.getOrNull()
                    val scheme = uri?.scheme?.lowercase()
                    if (
                        isMainFrame &&
                        settingsProvider().httpsUpgradeEnabled &&
                        scheme == "http"
                    ) {
                        val host = uri.host?.lowercase().orEmpty()
                        if (host.isNotBlank() && upgradedHosts.add(host)) {
                            val upgraded = "https://" + action.url.removePrefix("http://")
                            view.loadUrl(upgraded, buildRequestHeaders(settingsProvider()))
                            return true
                        }
                    }
                    // If the incoming URL was extracted from an intent:// fallback, load it explicitly.
                    if (!url.equals(action.url, ignoreCase = true)) {
                        view.loadUrl(action.url, buildRequestHeaders(settingsProvider()))
                        return true
                    }
                    false
                }
                is LinkAction.OpenInNewTab -> {
                    val target = maybeUpgradeToHttps(action.url, settingsProvider().httpsUpgradeEnabled, upgradedHosts)
                    callbacks.onOpenInNewTab(target)
                    true
                }
                is LinkAction.ConfirmExternalApp -> {
                    callbacks.onExternalAppRequested(
                        PendingExternalAppRequest(url = action.url, scheme = action.scheme)
                    )
                    true
                }
                is LinkAction.Block -> {
                    if (isMainFrame) {
                        callbacks.onBlockedLink(action.reason)
                    }
                    true
                }
            }
        }

        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // No JavaScript bridge (addJavascriptInterface) is ever registered on untrusted content.
            applySettings(this, isIncognito, isIsolatedPrivateProcess, initialSettings, desktopMode)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val rawUrl = request.url?.toString() ?: return true
                    return handleNavigationUrl(
                        view = view,
                        url = rawUrl,
                        isMainFrame = request.isForMainFrame,
                        openInNewTab = false
                    )
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    if (!settingsProvider().blockTrackers || request.isForMainFrame) {
                        return super.shouldInterceptRequest(view, request)
                    }
                    val reqUrl = request.url?.toString()
                    val pageUrl = runCatching { view.url }.getOrNull()
                    if (TrackerBlocker.shouldBlockRequest(reqUrl, pageUrl)) {
                        callbacks.onTrackerBlocked()
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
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
                    if (PrivateBrowsingPolicy.canMutateGlobalCookieSettings(isIncognito, isIsolatedPrivateProcess)) {
                        runCatching { CookieManager.getInstance().flush() }
                    }
                    callbacks.onPageFinished(
                        url = url,
                        title = view.title.orEmpty().ifBlank { UrlValidator.extractHost(url) },
                        canGoBack = view.canGoBack(),
                        canGoForward = view.canGoForward()
                    )
                }

                override fun doUpdateVisitedHistory(
                    view: WebView,
                    url: String,
                    isReload: Boolean
                ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    callbacks.onVisitedHistoryUpdated(
                        url = url,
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
                        val description = error.description?.toString()?.takeIf { it.isNotBlank() }
                            ?: "Unable to load this webpage."
                        callbacks.onPageError(description)
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail
                ): Boolean {
                    val crashed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && detail.didCrash()
                    callbacks.onPageError(
                        if (crashed) {
                            "The webpage stopped unexpectedly. Reload to try again."
                        } else {
                            "The webpage was closed by the system to free memory. Reload to continue."
                        }
                    )
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    // Avoid recomposing the whole browser for every 1% progress update.
                    // Ten-percent milestones keep the progress indicator responsive without UI churn.
                    val bucket = (newProgress.coerceIn(0, 100) / 10)
                    if (bucket != lastProgressBucket || newProgress >= 100) {
                        lastProgressBucket = bucket
                        callbacks.onProgressChanged(newProgress)
                    }
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (!title.isNullOrBlank()) {
                        callbacks.onTitleChanged(title)
                    }
                }

                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    // Block unsolicited pop-ups when enabled; allow real user target="_blank" taps in new tabs.
                    if (!isUserGesture && settingsProvider().blockPopups) {
                        return false
                    }
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

                    // Use direct hit-test href only for plain anchor links; linked images use the transport WebView.
                    val hitResult = view.hitTestResult
                    val hitExtra = if (hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
                        hitResult.extra
                    } else {
                        null
                    }
                    if (hitExtra != null) {
                        val directAction = LinkNavigationPolicy.resolve(hitExtra, openInNewTab = true)
                        if (directAction is LinkAction.OpenInNewTab) {
                            callbacks.onOpenInNewTab(
                                maybeUpgradeToHttps(
                                    directAction.url,
                                    settingsProvider().httpsUpgradeEnabled,
                                    upgradedHosts
                                )
                            )
                            return false
                        }
                    }

                    // Capture window.open(...) / target="_blank" redirects via a disposable transport WebView.
                    val tempWebView = WebView(view.context)
                    tempWebView.settings.javaScriptEnabled = false
                    tempWebView.settings.allowFileAccess = false
                    tempWebView.settings.allowContentAccess = false
                    var dispatched = false
                    tempWebView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            popupView: WebView,
                            request: WebResourceRequest
                        ): Boolean {
                            if (!dispatched) {
                                dispatched = true
                                handleNavigationUrl(
                                    view = view,
                                    url = request.url?.toString().orEmpty(),
                                    isMainFrame = true,
                                    openInNewTab = true
                                )
                            }
                            popupView.stopLoading()
                            popupView.destroy()
                            return true
                        }

                        override fun onPageStarted(popupView: WebView, url: String, favicon: Bitmap?) {
                            if (!dispatched) {
                                dispatched = true
                                handleNavigationUrl(
                                    view = view,
                                    url = url,
                                    isMainFrame = true,
                                    openInNewTab = true
                                )
                            }
                            popupView.stopLoading()
                            popupView.destroy()
                        }
                    }
                    transport.webView = tempWebView
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    callbacks.onShowCustomView(view, callback)
                }

                override fun onHideCustomView() {
                    callbacks.onHideCustomView()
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

                override fun onGeolocationPermissionsHidePrompt() {
                    callbacks.onGeolocationPermissionHidden()
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    callbacks.onWebPermissionPrompt(request)
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest) {
                    callbacks.onWebPermissionCanceled(request)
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

    private fun maybeUpgradeToHttps(
        url: String,
        httpsUpgradeEnabled: Boolean,
        upgradedHosts: MutableSet<String>
    ): String {
        if (!httpsUpgradeEnabled || !url.lowercase().startsWith("http://")) return url
        val host = UrlValidator.extractHost(url).lowercase()
        return if (host.isNotBlank() && upgradedHosts.add(host)) {
            "https://" + url.removePrefix("http://")
        } else {
            url
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySettings(
        webView: WebView,
        isIncognito: Boolean,
        isIsolatedPrivateProcess: Boolean,
        settings: BrowserSettings,
        desktopMode: Boolean
    ) {
        val ws = webView.settings
        val allowAutofill = AutofillPolicy.shouldEnableWebViewAutofill(
            isIncognitoTab = isIncognito,
            isIsolatedPrivateProcess = isIsolatedPrivateProcess,
            autofillSettingEnabled = settings.autofillEnabled
        )
        ws.javaScriptEnabled = settings.javascriptEnabled
        // Enable DOM storage across normal and private tabs so client-rendered apps (e.g., ChatGPT) can boot;
        // isolated private processes wipe WebStorage when the private session ends.
        ws.domStorageEnabled = true
        ws.databaseEnabled = !isIncognito || isIsolatedPrivateProcess
        ws.loadsImagesAutomatically = true
        @Suppress("DEPRECATION")
        ws.saveFormData = AutofillPolicy.shouldEnableSaveFormData(
            isIncognitoTab = isIncognito,
            isIsolatedPrivateProcess = isIsolatedPrivateProcess,
            autofillSettingEnabled = settings.autofillEnabled,
            addressAutofillEnabled = settings.addressAutofillEnabled
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.importantForAutofill = if (allowAutofill) {
                View.IMPORTANT_FOR_AUTOFILL_YES
            } else {
                View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
        }
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        @Suppress("DEPRECATION")
        ws.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        ws.allowUniversalAccessFromFileURLs = false
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.javaScriptCanOpenWindowsAutomatically = !settings.blockPopups
        ws.setSupportMultipleWindows(true)
        ws.mediaPlaybackRequiresUserGesture = true
        ws.setSupportZoom(true)
        ws.builtInZoomControls = true
        ws.displayZoomControls = false
        // Responsive viewport works properly for mobile sites (Google, YouTube, ChatGPT, BBC) and desktop mode.
        ws.useWideViewPort = true
        ws.loadWithOverviewMode = true
        ws.textZoom = settings.textZoomPercent.coerceIn(75, 200)
        ws.cacheMode = if (isIncognito && !isIsolatedPrivateProcess) {
            WebSettings.LOAD_NO_CACHE
        } else {
            WebSettings.LOAD_DEFAULT
        }
        ws.userAgentString = if (desktopMode) {
            DESKTOP_USER_AGENT
        } else {
            WebSettings.getDefaultUserAgent(webView.context)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(ws, true)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            val passkeySupport = if (
                AutofillPolicy.shouldEnableWebAuthnPasskeys(
                    isIncognitoTab = isIncognito,
                    isIsolatedPrivateProcess = isIsolatedPrivateProcess,
                    autofillSettingEnabled = settings.autofillEnabled,
                    passkeysEnabled = settings.passkeysEnabled
                )
            ) {
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP
            } else {
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE
            }
            WebSettingsCompat.setWebAuthenticationSupport(ws, passkeySupport)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.PAYMENT_REQUEST)) {
            val allowPayments = AutofillPolicy.shouldEnablePaymentRequest(
                isIncognitoTab = isIncognito,
                isIsolatedPrivateProcess = isIsolatedPrivateProcess,
                autofillSettingEnabled = settings.autofillEnabled,
                paymentAutofillEnabled = settings.paymentAutofillEnabled
            )
            WebSettingsCompat.setPaymentRequestEnabled(ws, allowPayments)
            WebSettingsCompat.setHasEnrolledInstrumentEnabled(ws, allowPayments)
        }

        // Only mutate process-wide CookieManager when this process owns the session.
        if (PrivateBrowsingPolicy.canMutateGlobalCookieSettings(isIncognito, isIsolatedPrivateProcess)) {
            val cookieManager = CookieManager.getInstance()
            val acceptCookies = if (isIsolatedPrivateProcess) true else settings.cookiesEnabled
            val acceptThirdPartyCookies = acceptCookies && settings.thirdPartyCookiesEnabled
            cookieManager.setAcceptCookie(acceptCookies)
            cookieManager.setAcceptThirdPartyCookies(webView, acceptThirdPartyCookies)
        }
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

