package com.osei.browser.domain

import java.util.UUID

enum class SearchEngine(
    val id: String,
    val displayName: String,
    val queryTemplate: String,
    val homeUrl: String
) {
    DUCKDUCKGO(
        id = "duckduckgo",
        displayName = "DuckDuckGo",
        queryTemplate = "https://duckduckgo.com/?q=%s",
        homeUrl = "https://duckduckgo.com"
    ),
    GOOGLE(
        id = "google",
        displayName = "Google",
        queryTemplate = "https://www.google.com/search?q=%s",
        homeUrl = "https://www.google.com"
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Search",
        queryTemplate = "https://search.brave.com/search?q=%s",
        homeUrl = "https://search.brave.com"
    ),
    BING(
        id = "bing",
        displayName = "Bing",
        queryTemplate = "https://www.bing.com/search?q=%s",
        homeUrl = "https://www.bing.com"
    ),
    STARTPAGE(
        id = "startpage",
        displayName = "Startpage",
        queryTemplate = "https://www.startpage.com/do/search?query=%s",
        homeUrl = "https://www.startpage.com"
    );

    companion object {
        fun fromId(id: String): SearchEngine =
            entries.firstOrNull { it.id == id } ?: DUCKDUCKGO
    }
}

enum class ThemeMode(val id: String, val displayName: String) {
    SYSTEM("system", "Follow system"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String): ThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class SecurityState {
    HOME,
    SECURE_HTTPS,
    INSECURE_HTTP,
    SSL_ERROR
}

enum class DownloadStatus {
    PENDING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    BLOCKED_UNSAFE
}

enum class SitePermissionType(val displayName: String) {
    CAMERA("Camera"),
    MICROPHONE("Microphone"),
    LOCATION("Location")
}

sealed class UrlValidationResult {
    data class ValidUrl(val normalizedUrl: String, val isHttps: Boolean) : UrlValidationResult()
    data class SearchQuery(val query: String, val searchUrl: String) : UrlValidationResult()
    data class BlockedScheme(val scheme: String, val reason: String) : UrlValidationResult()
    data class Invalid(val reason: String) : UrlValidationResult()
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = HOME_URL,
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val securityState: SecurityState = SecurityState.HOME,
    val sslErrorSummary: String? = null,
    val errorDescription: String? = null,
    val isDesktopMode: Boolean = false,
    val blockedTrackerCount: Int = 0,
    val searchSourceLinks: List<SearchSourceLink> = emptyList(),
    val navigationToken: Long = 0L,
    val lastAccessedAt: Long = System.currentTimeMillis()
) {
    val isHome: Boolean get() = url == HOME_URL || url.isBlank()

    companion object {
        const val HOME_URL = "osei://home"
    }
}

data class QuickShortcut(
    val title: String,
    val url: String,
    val monogram: String
)

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val homepageUrl: String = BrowserTab.HOME_URL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val downloadDirectory: String = "Downloads/OseiBrowser",
    val desktopSiteDefault: Boolean = false,
    val textZoomPercent: Int = 100,
    val javascriptEnabled: Boolean = true,
    val cookiesEnabled: Boolean = true,
    val thirdPartyCookiesEnabled: Boolean = true,
    val blockPopups: Boolean = true,
    val doNotTrack: Boolean = true,
    val blockTrackers: Boolean = true,
    val httpsUpgradeEnabled: Boolean = true,
    val httpsOnlyWarnings: Boolean = true,
    val blockUnsafeDownloads: Boolean = true,
    val saveHistory: Boolean = true,
    val autofillEnabled: Boolean = true,
    val passkeysEnabled: Boolean = true,
    val paymentAutofillEnabled: Boolean = true,
    val addressAutofillEnabled: Boolean = true
)

data class PendingDownloadRequest(
    val url: String,
    val suggestedFilename: String,
    val mimeType: String?,
    val contentLength: Long,
    val isRiskyFileType: Boolean,
    val riskReason: String?
)

data class PendingExternalAppRequest(
    val url: String,
    val scheme: String
)

data class PendingSslErrorInfo(
    val host: String,
    val errorMessage: String
)

data class PendingSitePermissionPrompt(
    val host: String,
    val origin: String,
    val permissionType: SitePermissionType,
    val onResolve: (allowed: Boolean, remember: Boolean) -> Unit
)

data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val source: String
)

data class SearchSourceLink(
    val title: String,
    val url: String,
    val host: String
)
