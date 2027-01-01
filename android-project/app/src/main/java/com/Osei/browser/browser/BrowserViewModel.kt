package com.Osei.browser.browser

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.Osei.browser.data.AppContainer
import com.Osei.browser.database.BookmarkEntity
import com.Osei.browser.database.DownloadEntity
import com.Osei.browser.database.HistoryEntity
import com.Osei.browser.database.SitePermissionEntity
import com.Osei.browser.domain.BrowserSettings
import com.Osei.browser.domain.BrowserTab
import com.Osei.browser.domain.PendingDownloadRequest
import com.Osei.browser.domain.PendingExternalAppRequest
import com.Osei.browser.domain.PendingSslErrorInfo
import com.Osei.browser.domain.QuickShortcut
import com.Osei.browser.domain.SearchEngine
import com.Osei.browser.domain.SecurityState
import com.Osei.browser.domain.SitePermissionType
import com.Osei.browser.domain.ThemeMode
import com.Osei.browser.domain.UrlValidationResult
import com.Osei.browser.security.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BrowserUiState(
    val tabs: List<BrowserTab> = listOf(BrowserTab()),
    val activeTab: BrowserTab? = null,
    val settings: BrowserSettings = BrowserSettings(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val recentHistory: List<HistoryEntity> = emptyList(),
    val downloads: List<DownloadEntity> = emptyList(),
    val sitePermissions: List<SitePermissionEntity> = emptyList(),
    val statusMessage: String? = null,
    val pendingDownload: PendingDownloadRequest? = null,
    val pendingExternalApp: PendingExternalAppRequest? = null,
    val pendingSslError: PendingSslErrorInfo? = null,
    val quickShortcuts: List<QuickShortcut> = defaultShortcuts()
) {
    val normalTabCount: Int get() = tabs.count { !it.isIncognito }
    val incognitoTabCount: Int get() = tabs.count { it.isIncognito }
    val totalTabCount: Int get() = tabs.size

    companion object {
        fun defaultShortcuts(): List<QuickShortcut> = listOf(
            QuickShortcut("Wikipedia", "https://www.wikipedia.org", "W"),
            QuickShortcut("BBC News", "https://www.bbc.com", "B"),
            QuickShortcut("GitHub", "https://github.com", "G"),
            QuickShortcut("MDN Docs", "https://developer.mozilla.org", "M"),
            QuickShortcut("DuckDuckGo", "https://duckduckgo.com", "D"),
            QuickShortcut("Stack Overflow", "https://stackoverflow.com", "S"),
            QuickShortcut("Android Dev", "https://developer.android.com", "A"),
            QuickShortcut("Archive.org", "https://archive.org", "R")
        )
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BrowserViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val historySearchQuery = MutableStateFlow("")
    private val statusMessage = MutableStateFlow<String?>(null)
    private val pendingDownload = MutableStateFlow<PendingDownloadRequest?>(null)
    private val pendingExternalApp = MutableStateFlow<PendingExternalAppRequest?>(null)
    private val pendingSslError = MutableStateFlow<PendingSslErrorInfo?>(null)

    private val filteredHistory = historySearchQuery.flatMapLatest { query ->
        container.repository.observeHistory(query)
    }

    val uiState: StateFlow<BrowserUiState> = combine(
        container.tabManager.state,
        container.preferences.settingsFlow,
        container.repository.observeBookmarks(),
        filteredHistory,
        container.repository.observeHistory(""),
        container.repository.observeDownloads(),
        container.repository.observeSitePermissions(),
        statusMessage,
        pendingDownload,
        pendingExternalApp,
        pendingSslError
    ) { values ->
        val tabState = values[0] as TabsState
        val settings = values[1] as BrowserSettings
        @Suppress("UNCHECKED_CAST")
        val bookmarks = values[2] as List<BookmarkEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[3] as List<HistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val recentHistory = (values[4] as List<HistoryEntity>).take(6)
        @Suppress("UNCHECKED_CAST")
        val downloads = values[5] as List<DownloadEntity>
        @Suppress("UNCHECKED_CAST")
        val permissions = values[6] as List<SitePermissionEntity>
        BrowserUiState(
            tabs = tabState.tabs,
            activeTab = tabState.activeTab,
            settings = settings,
            bookmarks = bookmarks,
            history = history,
            recentHistory = recentHistory,
            downloads = downloads,
            sitePermissions = permissions,
            statusMessage = values[7] as String?,
            pendingDownload = values[8] as PendingDownloadRequest?,
            pendingExternalApp = values[9] as PendingExternalAppRequest?,
            pendingSslError = values[10] as PendingSslErrorInfo?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BrowserUiState()
    )

    fun submitAddress(input: String) {
        val activeTab = uiState.value.activeTab ?: return
        when (val result = UrlValidator.resolveInput(input, uiState.value.settings.searchEngine)) {
            is UrlValidationResult.ValidUrl -> {
                container.tabManager.updateTab(activeTab.id) {
                    it.copy(
                        url = result.normalizedUrl,
                        title = UrlValidator.extractHost(result.normalizedUrl).ifBlank { "Loading..." },
                        isLoading = true,
                        progress = 10,
                        errorDescription = null,
                        sslErrorSummary = null,
                        securityState = if (result.isHttps) SecurityState.SECURE_HTTPS else SecurityState.INSECURE_HTTP
                    )
                }
            }
            is UrlValidationResult.SearchQuery -> {
                container.tabManager.updateTab(activeTab.id) {
                    it.copy(
                        url = result.searchUrl,
                        title = result.query,
                        isLoading = true,
                        progress = 10,
                        errorDescription = null,
                        sslErrorSummary = null,
                        securityState = SecurityState.SECURE_HTTPS
                    )
                }
            }
            is UrlValidationResult.BlockedScheme -> {
                statusMessage.value = result.reason
            }
            is UrlValidationResult.Invalid -> {
                statusMessage.value = result.reason
            }
        }
    }

    fun openInNewTab(url: String = BrowserTab.HOME_URL, isIncognito: Boolean = false) {
        container.tabManager.openTab(
            url = url,
            title = if (url == BrowserTab.HOME_URL) "New Tab" else UrlValidator.extractHost(url).ifBlank { url },
            isIncognito = isIncognito,
            desktopMode = uiState.value.settings.desktopSiteDefault
        )
    }

    fun selectTab(tabId: String) = container.tabManager.selectTab(tabId)

    fun closeTab(tabId: String) {
        val wiped = container.tabManager.closeTab(tabId)
        if (wiped) {
            clearPrivateSessionData()
            statusMessage.value = "All private tabs closed. Session cookies and cache cleared."
        }
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        container.tabManager.closeAllTabs(incognitoOnly)
        if (incognitoOnly) {
            clearPrivateSessionData()
            statusMessage.value = "Private browsing session cleared."
        }
    }

    fun goHome() {
        val activeTab = uiState.value.activeTab ?: return
        container.tabManager.updateTab(activeTab.id) {
            it.copy(
                url = uiState.value.settings.homepageUrl,
                title = "New Tab",
                isLoading = false,
                progress = 0,
                errorDescription = null,
                sslErrorSummary = null,
                securityState = SecurityState.HOME
            )
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val activeTab = uiState.value.activeTab ?: return
        container.tabManager.updateTab(activeTab.id) { it.copy(isDesktopMode = !it.isDesktopMode) }
    }

    fun onWebPageStarted(tabId: String, url: String) {
        container.tabManager.updateTab(tabId) {
            it.copy(url = url, isLoading = true, errorDescription = null)
        }
    }

    fun onWebPageFinished(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        val tab = uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        container.tabManager.updateTab(tabId) {
            it.copy(
                url = url,
                title = title,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        viewModelScope.launch {
            container.repository.recordVisit(
                title = title,
                url = url,
                isIncognito = tab.isIncognito,
                saveHistoryEnabled = uiState.value.settings.saveHistory
            )
        }
    }

    fun onWebProgress(tabId: String, progress: Int) {
        container.tabManager.updateTab(tabId) {
            it.copy(progress = progress, isLoading = progress < 100)
        }
    }

    fun onWebTitle(tabId: String, title: String) {
        container.tabManager.updateTab(tabId) { it.copy(title = title) }
    }

    fun onWebSecurityState(tabId: String, state: SecurityState, sslInfo: PendingSslErrorInfo? = null) {
        container.tabManager.updateTab(tabId) {
            it.copy(securityState = state, sslErrorSummary = sslInfo?.errorMessage)
        }
        if (sslInfo != null) {
            pendingSslError.value = sslInfo
        }
    }

    fun onWebError(tabId: String, description: String) {
        container.tabManager.updateTab(tabId) {
            it.copy(isLoading = false, errorDescription = description)
        }
    }

    // Bookmarks (never saved directly from incognito unless explicitly added in Bookmarks screen)
    fun addCurrentPageBookmark(folder: String = "General") {
        val tab = uiState.value.activeTab ?: return
        if (tab.isIncognito) {
            statusMessage.value = "Bookmarks cannot be saved from Private tabs."
            return
        }
        if (tab.isHome) return
        viewModelScope.launch {
            container.repository.addBookmark(tab.title, tab.url, folder)
            statusMessage.value = "Saved to Bookmarks."
        }
    }

    fun addBookmark(title: String, url: String, folder: String) {
        viewModelScope.launch {
            val result = container.repository.addBookmark(title, url, folder)
            statusMessage.value = if (result != null) "Bookmark saved." else "Enter a valid HTTPS or HTTP URL."
        }
    }

    fun updateBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { container.repository.updateBookmark(bookmark) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { container.repository.removeBookmark(id) }
    }

    // History
    fun setHistorySearch(query: String) {
        historySearchQuery.value = query
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { container.repository.deleteHistoryItem(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            container.repository.clearAllHistory()
            statusMessage.value = "Browsing history cleared."
        }
    }

    // Downloads
    fun requestDownload(request: PendingDownloadRequest) {
        pendingDownload.value = request
    }

    fun dismissDownloadPrompt() {
        pendingDownload.value = null
    }

    fun confirmDownload(request: PendingDownloadRequest) {
        pendingDownload.value = null
        val result = container.downloadManager.enqueueDownload(
            url = request.url,
            filename = request.suggestedFilename,
            mimeType = request.mimeType,
            subDirectory = uiState.value.settings.downloadDirectory,
            blockUnsafe = uiState.value.settings.blockUnsafeDownloads
        )
        statusMessage.value = if (result.isSuccess) {
            "Downloading ${request.suggestedFilename}"
        } else {
            result.exceptionOrNull()?.message ?: "Download failed to start."
        }
    }

    fun openDownload(entry: DownloadEntity) {
        val result = container.downloadManager.openDownloadedFile(entry)
        if (result.isFailure) {
            statusMessage.value = result.exceptionOrNull()?.message ?: "Cannot open file."
        }
    }

    fun deleteDownload(id: Long) {
        viewModelScope.launch { container.repository.deleteDownload(id) }
    }

    fun clearDownloads() {
        viewModelScope.launch { container.repository.clearDownloads() }
    }

    // External apps & SSL
    fun requestExternalApp(request: PendingExternalAppRequest) {
        pendingExternalApp.value = request
    }

    fun dismissExternalApp() {
        pendingExternalApp.value = null
    }

    fun dismissSslError() {
        pendingSslError.value = null
    }

    // Site Permissions
    suspend fun lookupSitePermission(host: String, type: SitePermissionType): Boolean? =
        container.repository.getSitePermission(host, type)

    fun setSitePermission(host: String, type: SitePermissionType, allowed: Boolean) {
        viewModelScope.launch { container.repository.setSitePermission(host, type, allowed) }
    }

    fun deleteSitePermission(id: Long) {
        viewModelScope.launch { container.repository.deleteSitePermission(id) }
    }

    // Settings
    fun setSearchEngine(engine: SearchEngine) =
        viewModelScope.launch { container.preferences.setSearchEngine(engine) }

    fun setHomepageUrl(url: String) =
        viewModelScope.launch { container.preferences.setHomepageUrl(url) }

    fun setThemeMode(mode: ThemeMode) =
        viewModelScope.launch { container.preferences.setThemeMode(mode) }

    fun setDownloadDirectory(dir: String) =
        viewModelScope.launch { container.preferences.setDownloadDirectory(dir) }

    fun setDesktopSiteDefault(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setDesktopSiteDefault(enabled) }

    fun setTextZoomPercent(percent: Int) =
        viewModelScope.launch { container.preferences.setTextZoomPercent(percent) }

    fun setJavascriptEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setJavascriptEnabled(enabled) }

    fun setCookiesEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setCookiesEnabled(enabled) }

    fun setThirdPartyCookiesEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setThirdPartyCookiesEnabled(enabled) }

    fun setBlockPopups(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setBlockPopups(enabled) }

    fun setDoNotTrack(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setDoNotTrack(enabled) }

    fun setHttpsOnlyWarnings(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setHttpsOnlyWarnings(enabled) }

    fun setBlockUnsafeDownloads(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setBlockUnsafeDownloads(enabled) }

    fun setSaveHistory(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setSaveHistory(enabled) }

    fun clearBrowsingData(
        history: Boolean,
        cookies: Boolean,
        webStorage: Boolean,
        permissions: Boolean
    ) {
        viewModelScope.launch {
            if (history) container.repository.clearAllHistory()
            if (permissions) container.repository.clearSitePermissions()
            if (webStorage) WebStorage.getInstance().deleteAllData()
            if (cookies) {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            statusMessage.value = "Selected browsing data cleared."
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private fun clearPrivateSessionData() {
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    override fun onCleared() {
        super.onCleared()
        container.downloadManager.release()
    }
}

class BrowserViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(BrowserViewModel::class.java)) {
            return BrowserViewModel(container) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
