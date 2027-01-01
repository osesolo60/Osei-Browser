package com.osei.browser.browser

import android.os.Bundle
import com.osei.browser.domain.BrowserTab
import com.osei.browser.domain.SecurityState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TabsState(
    val tabs: List<BrowserTab> = listOf(BrowserTab()),
    val activeTabId: String = tabs.first().id
) {
    val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    val normalTabs: List<BrowserTab> get() = tabs.filter { !it.isIncognito }
    val incognitoTabs: List<BrowserTab> get() = tabs.filter { it.isIncognito }
    val totalCount: Int get() = tabs.size
}

class BrowserTabManager(
    private val onIncognitoSessionEnded: () -> Unit = {}
) {
    private val _state = MutableStateFlow(TabsState())
    val state: StateFlow<TabsState> = _state.asStateFlow()

    private val savedWebViewStates = mutableMapOf<String, Bundle>()

    fun openTab(
        url: String = BrowserTab.HOME_URL,
        title: String = "New Tab",
        isIncognito: Boolean = false,
        desktopMode: Boolean = false,
        selectImmediately: Boolean = true
    ): BrowserTab {
        val tab = BrowserTab(
            url = url,
            title = title,
            isIncognito = isIncognito,
            isDesktopMode = desktopMode,
            securityState = if (url == BrowserTab.HOME_URL) SecurityState.HOME
            else if (url.startsWith("https://")) SecurityState.SECURE_HTTPS
            else SecurityState.INSECURE_HTTP
        )
        _state.update { current ->
            current.copy(
                tabs = current.tabs + tab,
                activeTabId = if (selectImmediately) tab.id else current.activeTabId
            )
        }
        return tab
    }

    fun selectTab(tabId: String) {
        _state.update { current ->
            if (current.tabs.none { it.id == tabId }) return@update current
            val updated = current.tabs.map {
                if (it.id == tabId) it.copy(lastAccessedAt = System.currentTimeMillis()) else it
            }
            current.copy(tabs = updated, activeTabId = tabId)
        }
    }

    fun closeTab(tabId: String): Boolean {
        var incognitoEnded = false
        var closedTabWasIncognito = false

        _state.update { current ->
            val target = current.tabs.firstOrNull { it.id == tabId } ?: return@update current
            closedTabWasIncognito = target.isIncognito
            savedWebViewStates.remove(tabId)

            val remaining = current.tabs.filterNot { it.id == tabId }
            if (closedTabWasIncognito && remaining.none { it.isIncognito }) {
                incognitoEnded = true
            }

            if (remaining.isEmpty()) {
                val fresh = BrowserTab(isIncognito = false)
                TabsState(tabs = listOf(fresh), activeTabId = fresh.id)
            } else {
                val nextActive = if (current.activeTabId == tabId) {
                    remaining.maxByOrNull { it.lastAccessedAt }?.id ?: remaining.last().id
                } else {
                    current.activeTabId
                }
                TabsState(tabs = remaining, activeTabId = nextActive)
            }
        }

        if (incognitoEnded) {
            onIncognitoSessionEnded()
        }
        return incognitoEnded
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        var incognitoEnded = false
        _state.update { current ->
            val hadIncognito = current.incognitoTabs.isNotEmpty()
            val remaining = if (incognitoOnly) {
                current.tabs.filterNot { it.isIncognito }
            } else {
                emptyList()
            }

            val removedIds = current.tabs.map { it.id } - remaining.map { it.id }.toSet()
            removedIds.forEach { savedWebViewStates.remove(it) }

            if (hadIncognito && remaining.none { it.isIncognito }) {
                incognitoEnded = true
            }

            if (remaining.isEmpty()) {
                val fresh = BrowserTab()
                TabsState(tabs = listOf(fresh), activeTabId = fresh.id)
            } else {
                val nextActive = if (remaining.any { it.id == current.activeTabId }) {
                    current.activeTabId
                } else {
                    remaining.last().id
                }
                TabsState(tabs = remaining, activeTabId = nextActive)
            }
        }
        if (incognitoEnded) {
            onIncognitoSessionEnded()
        }
    }

    fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _state.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId) transform(tab) else tab
                }
            )
        }
    }

    fun saveWebViewState(tabId: String, bundle: Bundle) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        // Do not persist incognito state bundles in memory beyond active tab lifecycle.
        if (!tab.isIncognito) {
            savedWebViewStates[tabId] = bundle
        }
    }

    fun restoreWebViewState(tabId: String): Bundle? = savedWebViewStates[tabId]

    fun restoreNormalTabs(restoredTabs: List<BrowserTab>, activeTabId: String) {
        val safeTabs = restoredTabs.filter { !it.isIncognito }
        if (safeTabs.isEmpty()) return
        val resolvedActive = if (safeTabs.any { it.id == activeTabId }) {
            activeTabId
        } else {
            safeTabs.first().id
        }
        _state.value = TabsState(tabs = safeTabs, activeTabId = resolvedActive)
    }

    fun exportNormalTabs(): Pair<List<BrowserTab>, String> {
        val current = _state.value
        val normal = current.normalTabs
        val activeNormal = if (normal.any { it.id == current.activeTabId }) {
            current.activeTabId
        } else {
            normal.firstOrNull()?.id.orEmpty()
        }
        return normal to activeNormal
    }
}
