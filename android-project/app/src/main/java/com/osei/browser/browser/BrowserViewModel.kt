package com.osei.browser.browser

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.osei.browser.data.AppContainer
import com.osei.browser.database.BookmarkEntity
import com.osei.browser.database.DownloadEntity
import com.osei.browser.database.HistoryEntity
import com.osei.browser.database.SitePermissionEntity
import com.osei.browser.domain.BrowserSettings
import com.osei.browser.domain.BrowserTab
import com.osei.browser.domain.GoogleSearchCategory
import com.osei.browser.domain.GoogleSearchUrlBuilder
import com.osei.browser.domain.OmniboxSuggestion
import com.osei.browser.domain.PendingDownloadRequest
import com.osei.browser.domain.PendingExternalAppRequest
import com.osei.browser.domain.PendingSitePermissionPrompt
import com.osei.browser.domain.PendingSslErrorInfo
import com.osei.browser.domain.QuickShortcut
import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.SearchSourceLink
import com.osei.browser.domain.SecurityState
import com.osei.browser.domain.SitePermissionType
import com.osei.browser.domain.ThemeMode
import com.osei.browser.domain.UrlValidationResult
import com.osei.browser.security.PrivateBrowsingPolicy
import com.osei.browser.security.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class BrowserUiState(
    val tabs: List<BrowserTab> = listOf(BrowserTab()),
    val activeTab: BrowserTab? = null,
    val settings: BrowserSettings = BrowserSettings(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val recentHistory: List<HistoryEntity> = emptyList(),
    val downloads: List<DownloadEntity> = emptyList(),
    val sitePermissions: List<SitePermissionEntity> = emptyList(),
    val omniboxSuggestions: List<OmniboxSuggestion> = emptyList(),
    val statusMessage: String? = null,
    val pendingDownload: PendingDownloadRequest? = null,
    val pendingExternalApp: PendingExternalAppRequest? = null,
    val pendingSslError: PendingSslErrorInfo? = null,
    val pendingSitePermission: PendingSitePermissionPrompt? = null,
    val isIsolatedPrivateProcess: Boolean = false,
    val quickShortcuts: List<QuickShortcut> = defaultShortcuts()
) {
    val normalTabCount: Int get() = tabs.count { !it.isIncognito }
    val incognitoTabCount: Int get() = tabs.count { it.isIncognito }
    val totalTabCount: Int get() = tabs.size

    companion object {
        fun defaultShortcuts(): List<QuickShortcut> = listOf(
            QuickShortcut("Google", "https://www.google.com", "G"),
            QuickShortcut("YouTube", "https://m.youtube.com", "Y"),
            QuickShortcut("Facebook", "https://m.facebook.com", "F"),
            QuickShortcut("Wikipedia", "https://www.wikipedia.org", "W"),
            QuickShortcut("DuckDuckGo", "https://duckduckgo.com", "D"),
            QuickShortcut("GitHub", "https://github.com", "H"),
            QuickShortcut("MDN Docs", "https://developer.mozilla.org", "M"),
            QuickShortcut("BBC News", "https://www.bbc.com", "B")
        )
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BrowserViewModel(
    private val container: AppContainer,
    private val privateProcessMode: Boolean = false
) : ViewModel() {

    private val historySearchQuery = MutableStateFlow("")
    private val omniboxQuery = MutableStateFlow("")
    private val statusMessage = MutableStateFlow<String?>(null)
    private val pendingDownload = MutableStateFlow<PendingDownloadRequest?>(null)
    private val pendingExternalApp = MutableStateFlow<PendingExternalAppRequest?>(null)
    private val pendingSslError = MutableStateFlow<PendingSslErrorInfo?>(null)
    private val pendingSitePermission = MutableStateFlow<PendingSitePermissionPrompt?>(null)

    private val filteredHistory = historySearchQuery.flatMapLatest { query ->
        container.repository.observeHistory(query)
    }

    init {
        if (privateProcessMode) {
            container.tabManager.closeAllTabs(incognitoOnly = false)
            val firstPrivate = container.tabManager.openTab(
                url = BrowserTab.HOME_URL,
                title = "Private Tab",
                isIncognito = true
            )
            // Remove the default normal tab created by initial TabsState
            val nonPrivateIds = container.tabManager.state.value.normalTabs.map { it.id }
            nonPrivateIds.forEach { container.tabManager.closeTab(it) }
            container.tabManager.selectTab(firstPrivate.id)
        } else {
            restoreSavedNormalTabs()
            observeAndPersistNormalTabs()
        }
    }

    private fun restoreSavedNormalTabs() {
        viewModelScope.launch {
            val (json, activeId) = container.preferences.savedTabsFlow.first()
            if (json.isBlank()) return@launch
            val parsed = parseNormalTabsJson(json)
            if (parsed.isNotEmpty()) {
                container.tabManager.restoreNormalTabs(parsed, activeId)
            }
        }
    }

    private fun observeAndPersistNormalTabs() {
        viewModelScope.launch {
            container.tabManager.state.collect { _ ->
                if (privateProcessMode) return@collect
                val (normalTabs, activeNormalId) = container.tabManager.exportNormalTabs()
                if (normalTabs.isNotEmpty()) {
                    val serialized = serializeNormalTabsJson(normalTabs)
                    container.preferences.saveNormalTabs(serialized, activeNormalId)
                }
            }
        }
    }

    private data class PromptBundle(
        val statusMessage: String?,
        val download: PendingDownloadRequest?,
        val externalApp: PendingExternalAppRequest?,
        val sslError: PendingSslErrorInfo?,
        val sitePermission: PendingSitePermissionPrompt?
    )

    private val promptsFlow = combine(
        statusMessage,
        pendingDownload,
        pendingExternalApp,
        pendingSslError,
        pendingSitePermission
    ) { msg, dl, ext, ssl, perm ->
        PromptBundle(msg, dl, ext, ssl, perm)
    }

    private val dataFlow = combine(
        container.repository.observeBookmarks(),
        filteredHistory,
        container.repository.observeHistory(""),
        container.repository.observeDownloads(),
        container.repository.observeSitePermissions()
    ) { bookmarks, history, allHistory, downloads, permissions ->
        listOf(bookmarks, history, allHistory, downloads, permissions)
    }

    val uiState: StateFlow<BrowserUiState> = combine(
        container.tabManager.state,
        container.preferences.settingsFlow,
        dataFlow,
        promptsFlow,
        omniboxQuery
    ) { tabState, settings, data, prompts, omniQuery ->
        @Suppress("UNCHECKED_CAST")
        val bookmarks = data[0] as List<BookmarkEntity>
        @Suppress("UNCHECKED_CAST")
        val history = data[1] as List<HistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val allHistory = data[2] as List<HistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val downloads = data[3] as List<DownloadEntity>
        @Suppress("UNCHECKED_CAST")
        val permissions = data[4] as List<SitePermissionEntity>

        val suggestions = buildSuggestions(omniQuery, bookmarks, allHistory)

        BrowserUiState(
            tabs = tabState.tabs,
            activeTab = tabState.activeTab,
            settings = settings,
            bookmarks = bookmarks,
            history = history,
            recentHistory = allHistory.take(6),
            downloads = downloads,
            sitePermissions = permissions,
            omniboxSuggestions = suggestions,
            statusMessage = prompts.statusMessage,
            pendingDownload = prompts.download,
            pendingExternalApp = prompts.externalApp,
            pendingSslError = prompts.sslError,
            pendingSitePermission = prompts.sitePermission,
            isIsolatedPrivateProcess = container.isIsolatedPrivateProcess
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BrowserUiState(isIsolatedPrivateProcess = container.isIsolatedPrivateProcess)
    )

    private fun buildSuggestions(
        rawQuery: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>
    ): List<OmniboxSuggestion> {
        val q = rawQuery.trim().lowercase()
        if (q.length < 2) return emptyList()
        val seen = mutableSetOf<String>()
        val results = mutableListOf<OmniboxSuggestion>()
        for (bm in bookmarks) {
            if (bm.title.lowercase().contains(q) || bm.url.lowercase().contains(q)) {
                if (seen.add(bm.url)) {
                    results.add(OmniboxSuggestion(bm.title, bm.url, "Bookmark"))
                }
            }
            if (results.size >= 5) return results
        }
        for (h in history) {
            if (h.title.lowercase().contains(q) || h.url.lowercase().contains(q)) {
                if (seen.add(h.url)) {
                    results.add(OmniboxSuggestion(h.title, h.url, "History"))
                }
            }
            if (results.size >= 6) return results
        }
        return results
    }

    fun updateOmniboxQuery(query: String) {
        omniboxQuery.value = query
    }

    fun submitAddress(input: String) {
        omniboxQuery.value = ""
        val activeTab = uiState.value.activeTab ?: return
        when (val result = UrlValidator.resolveInput(input, uiState.value.settings.searchEngine)) {
            is UrlValidationResult.ValidUrl -> {
                val finalUrl = if (
                    uiState.value.settings.httpsUpgradeEnabled &&
                    result.normalizedUrl.startsWith("http://")
                ) {
                    "https://" + result.normalizedUrl.removePrefix("http://")
                } else {
                    result.normalizedUrl
                }
                container.tabManager.updateTab(activeTab.id) {
                    it.copy(
                        url = finalUrl,
                        title = UrlValidator.extractHost(finalUrl).ifBlank { "Loading..." },
                        isLoading = true,
                        progress = 10,
                        errorDescription = null,
                        sslErrorSummary = null,
                        blockedTrackerCount = 0,
                        searchSourceLinks = emptyList(),
                        navigationToken = it.navigationToken + 1L,
                        securityState = if (UrlValidator.isHttpsUrl(finalUrl)) {
                            SecurityState.SECURE_HTTPS
                        } else {
                            SecurityState.INSECURE_HTTP
                        }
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
                        blockedTrackerCount = 0,
                        searchSourceLinks = emptyList(),
                        navigationToken = it.navigationToken + 1L,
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

    fun submitGoogleCategorySearch(rawQuery: String, category: GoogleSearchCategory) {
        omniboxQuery.value = ""
        val activeTab = uiState.value.activeTab ?: return
        val trimmed = rawQuery.trim()
        val targetUrl = GoogleSearchUrlBuilder.buildSearchUrl(trimmed, category)
        val tabTitle = if (trimmed.isNotEmpty()) {
            "$trimmed · ${category.label}"
        } else {
            "Google ${category.label}"
        }
        container.tabManager.updateTab(activeTab.id) {
            it.copy(
                url = targetUrl,
                title = tabTitle,
                isLoading = true,
                progress = 10,
                errorDescription = null,
                sslErrorSummary = null,
                blockedTrackerCount = 0,
                searchSourceLinks = emptyList(),
                navigationToken = it.navigationToken + 1L,
                securityState = SecurityState.SECURE_HTTPS
            )
        }
    }

    fun switchActiveGoogleCategory(category: GoogleSearchCategory) {
        val activeTab = uiState.value.activeTab ?: return
        val currentQuery = GoogleSearchUrlBuilder.extractQueryFromUrl(activeTab.url)
        submitGoogleCategorySearch(currentQuery, category)
    }

    fun continueWithStandardGoogleSearch() {
        val activeTab = uiState.value.activeTab ?: return
        val currentQuery = GoogleSearchUrlBuilder.extractQueryFromUrl(activeTab.url)
        submitGoogleCategorySearch(currentQuery, GoogleSearchCategory.ALL)
    }

    fun updateTabSourceLinks(tabId: String, links: List<SearchSourceLink>) {
        container.tabManager.updateTab(tabId) {
            it.copy(searchSourceLinks = links)
        }
    }

    fun openInNewTab(url: String = BrowserTab.HOME_URL, isIncognito: Boolean = false) {
        container.tabManager.openTab(
            url = url,
            title = if (url == BrowserTab.HOME_URL) {
                if (isIncognito) "Private Tab" else "New Tab"
            } else {
                UrlValidator.extractHost(url).ifBlank { url }
            },
            isIncognito = isIncognito || privateProcessMode,
            desktopMode = uiState.value.settings.desktopSiteDefault
        )
    }

    fun selectTab(tabId: String) = container.tabManager.selectTab(tabId)

    /**
     * Closes a tab. NEVER clears process-wide cookies/WebStorage inside the main process,
     * preserving normal browsing sessions.
     */
    fun closeTab(tabId: String): Boolean {
        val lastIncognitoClosed = container.tabManager.closeTab(tabId)
        if (lastIncognitoClosed) {
            if (container.isIsolatedPrivateProcess) {
                wipeIsolatedPrivateSessionIfPermitted()
                statusMessage.value = "All private tabs closed. Isolated private session wiped."
            } else {
                statusMessage.value = "Private tabs closed. Normal session cookies were preserved."
            }
        }
        return lastIncognitoClosed
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        container.tabManager.closeAllTabs(incognitoOnly)
        if (incognitoOnly) {
            if (container.isIsolatedPrivateProcess) {
                wipeIsolatedPrivateSessionIfPermitted()
                statusMessage.value = "Isolated private session cleared."
            } else {
                statusMessage.value = "Private tabs closed. Normal session cookies were preserved."
            }
        }
    }

    fun goHome() {
        val activeTab = uiState.value.activeTab ?: return
        val configuredHomepage = uiState.value.settings.homepageUrl.trim()
        if (configuredHomepage.isNotBlank() &&
            configuredHomepage != BrowserTab.HOME_URL &&
            UrlValidator.isAllowedWebUrl(configuredHomepage)
        ) {
            submitAddress(configuredHomepage)
            return
        }
        container.tabManager.updateTab(activeTab.id) {
            it.copy(
                url = BrowserTab.HOME_URL,
                title = if (it.isIncognito) "Private Tab" else "New Tab",
                isLoading = false,
                progress = 0,
                errorDescription = null,
                sslErrorSummary = null,
                blockedTrackerCount = 0,
                searchSourceLinks = emptyList(),
                navigationToken = it.navigationToken + 1L,
                securityState = SecurityState.HOME
            )
        }
    }

    fun reloadActiveTab() {
        val activeTab = uiState.value.activeTab ?: return
        if (activeTab.isHome || !UrlValidator.isAllowedWebUrl(activeTab.url)) return
        container.tabManager.updateTab(activeTab.id) {
            it.copy(
                isLoading = true,
                progress = 10,
                errorDescription = null,
                sslErrorSummary = null,
                searchSourceLinks = emptyList(),
                navigationToken = it.navigationToken + 1L,
                securityState = if (UrlValidator.isHttpsUrl(activeTab.url)) {
                    SecurityState.SECURE_HTTPS
                } else {
                    SecurityState.INSECURE_HTTP
                }
            )
        }
    }

    fun clearActiveTabError() {
        val activeTab = uiState.value.activeTab ?: return
        container.tabManager.updateTab(activeTab.id) {
            it.copy(errorDescription = null)
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val activeTab = uiState.value.activeTab ?: return
        container.tabManager.updateTab(activeTab.id) { it.copy(isDesktopMode = !it.isDesktopMode) }
    }

    fun onWebPageStarted(tabId: String, url: String) {
        container.tabManager.updateTab(tabId) {
            it.copy(
                url = url,
                isLoading = true,
                errorDescription = null,
                blockedTrackerCount = 0,
                searchSourceLinks = emptyList()
            )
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
                isIncognito = tab.isIncognito || privateProcessMode,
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

    fun onVisitedHistoryUpdated(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        if (!UrlValidator.isAllowedWebUrl(url)) return
        container.tabManager.updateTab(tabId) {
            it.copy(
                url = url,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                securityState = if (UrlValidator.isHttpsUrl(url)) {
                    SecurityState.SECURE_HTTPS
                } else {
                    SecurityState.INSECURE_HTTP
                }
            )
        }
    }

    fun onTrackerBlocked(tabId: String) {
        container.tabManager.updateTab(tabId) {
            it.copy(blockedTrackerCount = it.blockedTrackerCount + 1)
        }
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

    fun notifyMessage(message: String) {
        statusMessage.value = message
    }

    // Bookmarks
    fun addCurrentPageBookmark(folder: String = "General") {
        val tab = uiState.value.activeTab ?: return
        if (tab.isIncognito || privateProcessMode) {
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

    // Real Site Permission prompt & persistence
    fun handleSitePermissionRequest(
        origin: String,
        type: SitePermissionType,
        isIncognito: Boolean,
        onDecision: (allowed: Boolean) -> Unit
    ) {
        val host = UrlValidator.extractHost(origin).ifBlank { origin }
        viewModelScope.launch {
            val saved = if (isIncognito || privateProcessMode) null
            else container.repository.getSitePermission(host, type)
            if (saved != null) {
                onDecision(saved)
                return@launch
            }
            pendingSitePermission.value = PendingSitePermissionPrompt(
                host = host,
                origin = origin,
                permissionType = type,
                onResolve = { allowed, remember ->
                    pendingSitePermission.value = null
                    if (remember && !isIncognito && !privateProcessMode) {
                        viewModelScope.launch {
                            container.repository.setSitePermission(host, type, allowed)
                        }
                    }
                    onDecision(allowed)
                }
            )
        }
    }

    fun dismissSitePermissionPrompt() {
        pendingSitePermission.value?.onResolve?.invoke(false, false)
        pendingSitePermission.value = null
    }

    fun setSitePermission(host: String, type: SitePermissionType, allowed: Boolean) {
        viewModelScope.launch { container.repository.setSitePermission(host, type, allowed) }
    }

    fun deleteSitePermission(id: Long) {
        viewModelScope.launch { container.repository.deleteSitePermission(id) }
    }

    fun clearSitePermissions() {
        viewModelScope.launch {
            container.repository.clearSitePermissions()
            statusMessage.value = "Website permissions reset."
        }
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

    fun setBlockTrackers(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setBlockTrackers(enabled) }

    fun setHttpsUpgradeEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setHttpsUpgradeEnabled(enabled) }

    fun setHttpsOnlyWarnings(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setHttpsOnlyWarnings(enabled) }

    fun setBlockUnsafeDownloads(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setBlockUnsafeDownloads(enabled) }

    fun setSaveHistory(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setSaveHistory(enabled) }

    fun setAutofillEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setAutofillEnabled(enabled) }

    fun setPasskeysEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setPasskeysEnabled(enabled) }

    fun setPaymentAutofillEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setPaymentAutofillEnabled(enabled) }

    fun setAddressAutofillEnabled(enabled: Boolean) =
        viewModelScope.launch { container.preferences.setAddressAutofillEnabled(enabled) }

    fun clearBrowsingData(
        history: Boolean,
        cookies: Boolean,
        webStorage: Boolean,
        permissions: Boolean
    ) {
        viewModelScope.launch {
            if (history) container.repository.clearAllHistory()
            if (permissions) container.repository.clearSitePermissions()
            if (PrivateBrowsingPolicy.canSafelyWipeWebViewData(
                    isIsolatedPrivateProcess = container.isIsolatedPrivateProcess,
                    userExplicitlyRequestedClearAll = true
                )
            ) {
                if (webStorage) WebStorage.getInstance().deleteAllData()
                if (cookies) {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
            statusMessage.value = "Selected browsing data cleared."
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private fun wipeIsolatedPrivateSessionIfPermitted() {
        if (!PrivateBrowsingPolicy.canSafelyWipeWebViewData(
                isIsolatedPrivateProcess = container.isIsolatedPrivateProcess
            )
        ) {
            return
        }
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    override fun onCleared() {
        super.onCleared()
        container.downloadManager.release()
    }

    companion object {
        internal fun serializeNormalTabsJson(tabs: List<BrowserTab>): String {
            val array = JSONArray()
            tabs.filter { !it.isIncognito }.forEach { tab ->
                val obj = JSONObject()
                obj.put("id", tab.id)
                obj.put("url", tab.url)
                obj.put("title", tab.title)
                obj.put("isDesktopMode", tab.isDesktopMode)
                obj.put("lastAccessedAt", tab.lastAccessedAt)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun parseNormalTabsJson(json: String): List<BrowserTab> {
            return try {
                val array = JSONArray(json)
                val list = mutableListOf<BrowserTab>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val url = obj.optString("url", BrowserTab.HOME_URL)
                    val safeUrl = if (url == BrowserTab.HOME_URL || UrlValidator.isAllowedWebUrl(url)) {
                        url
                    } else {
                        BrowserTab.HOME_URL
                    }
                    list.add(
                        BrowserTab(
                            id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            url = safeUrl,
                            title = obj.optString("title", "New Tab"),
                            isIncognito = false,
                            isDesktopMode = obj.optBoolean("isDesktopMode", false),
                            lastAccessedAt = obj.optLong("lastAccessedAt", System.currentTimeMillis()),
                            securityState = when {
                                safeUrl == BrowserTab.HOME_URL -> SecurityState.HOME
                                UrlValidator.isHttpsUrl(safeUrl) -> SecurityState.SECURE_HTTPS
                                else -> SecurityState.INSECURE_HTTP
                            }
                        )
                    )
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

class BrowserViewModelFactory(
    private val container: AppContainer,
    private val privateProcessMode: Boolean = false
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(BrowserViewModel::class.java)) {
            return BrowserViewModel(container, privateProcessMode) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
