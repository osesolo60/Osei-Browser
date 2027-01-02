package com.osei.browser.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.domain.GoogleSearchUrlBuilder
import com.osei.browser.settings.SettingsScreen
import com.osei.browser.ui.AccountScreen
import com.osei.browser.ui.AccountViewModel
import com.osei.browser.ui.AiSearchScreen
import com.osei.browser.ui.AutofillPasswordsScreen
import com.osei.browser.ui.BookmarksScreen
import com.osei.browser.ui.BrowserScreen
import com.osei.browser.ui.DownloadsScreen
import com.osei.browser.ui.HistoryScreen
import com.osei.browser.ui.SitePermissionsScreen
import com.osei.browser.ui.TabsScreen

object BrowserRoutes {
    const val BROWSER = "browser"
    const val AI_SEARCH = "ai_search"
    const val TABS = "tabs"
    const val BOOKMARKS = "bookmarks"
    const val HISTORY = "history"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"
    const val AUTOFILL_PASSWORDS = "autofill_passwords"
    const val SITE_PERMISSIONS = "site_permissions"
    const val ACCOUNT = "account"
}

@Composable
fun OseiBrowserNavGraph(
    viewModel: BrowserViewModel,
    onExitPrivateWindow: (() -> Unit)? = null
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = BrowserRoutes.BROWSER
    ) {
        composable(BrowserRoutes.BROWSER) {
            BrowserScreen(
                uiState = uiState,
                viewModel = viewModel,
                onOpenAiSearch = { navController.navigate(BrowserRoutes.AI_SEARCH) },
                onOpenTabs = { navController.navigate(BrowserRoutes.TABS) },
                onOpenBookmarks = { navController.navigate(BrowserRoutes.BOOKMARKS) },
                onOpenHistory = { navController.navigate(BrowserRoutes.HISTORY) },
                onOpenDownloads = { navController.navigate(BrowserRoutes.DOWNLOADS) },
                onOpenSettings = { navController.navigate(BrowserRoutes.SETTINGS) },
                onOpenAccount = { navController.navigate(BrowserRoutes.ACCOUNT) },
                onExitPrivateWindow = onExitPrivateWindow
            )
        }

        composable(BrowserRoutes.AI_SEARCH) {
            val activeTab = uiState.activeTab
            val seedQuery = GoogleSearchUrlBuilder.extractQueryFromUrl(activeTab?.url)
            AiSearchScreen(
                initialQuery = seedQuery,
                isIncognito = activeTab?.isIncognito == true || uiState.isIsolatedPrivateProcess,
                bookmarks = uiState.bookmarks,
                history = uiState.history,
                onSubmitSearch = { query, category ->
                    viewModel.submitGoogleCategorySearch(query, category)
                    navController.popBackStack()
                },
                onOpenUrl = { url ->
                    viewModel.submitAddress(url)
                    navController.popBackStack()
                },
                onDeleteHistoryItem = { viewModel.deleteHistoryItem(it.id) },
                onViewAllHistory = { navController.navigate(BrowserRoutes.HISTORY) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.TABS) {
            TabsScreen(
                tabs = uiState.tabs,
                activeTabId = uiState.activeTab?.id,
                onSelectTab = { viewModel.selectTab(it) },
                onCloseTab = { tabId ->
                    val ended = viewModel.closeTab(tabId)
                    if (ended && uiState.isIsolatedPrivateProcess) {
                        onExitPrivateWindow?.invoke()
                    }
                },
                onCloseAllTabs = { incognitoOnly ->
                    viewModel.closeAllTabs(incognitoOnly)
                    if (incognitoOnly && uiState.isIsolatedPrivateProcess) {
                        onExitPrivateWindow?.invoke()
                    }
                },
                onNewTab = { incognito -> viewModel.openInNewTab(isIncognito = incognito) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.BOOKMARKS) {
            BookmarksScreen(
                bookmarks = uiState.bookmarks,
                onOpenUrl = { viewModel.submitAddress(it) },
                onAddBookmark = { title, url, folder -> viewModel.addBookmark(title, url, folder) },
                onUpdateBookmark = { viewModel.updateBookmark(it) },
                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.HISTORY) {
            HistoryScreen(
                history = uiState.history,
                onSearchChange = { viewModel.setHistorySearch(it) },
                onOpenUrl = { viewModel.submitAddress(it) },
                onDeleteItem = { viewModel.deleteHistoryItem(it) },
                onClearAll = { viewModel.clearAllHistory() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.DOWNLOADS) {
            DownloadsScreen(
                downloads = uiState.downloads,
                onOpenDownload = { viewModel.openDownload(it) },
                onDeleteDownload = { viewModel.deleteDownload(it) },
                onClearAll = { viewModel.clearDownloads() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.SETTINGS) {
            SettingsScreen(
                settings = uiState.settings,
                viewModel = viewModel,
                onOpenAutofillPasswords = { navController.navigate(BrowserRoutes.AUTOFILL_PASSWORDS) },
                onOpenSitePermissions = { navController.navigate(BrowserRoutes.SITE_PERMISSIONS) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.AUTOFILL_PASSWORDS) {
            val isPrivate = uiState.activeTab?.isIncognito == true || uiState.isIsolatedPrivateProcess
            AutofillPasswordsScreen(
                settings = uiState.settings,
                isIncognito = isPrivate,
                viewModel = viewModel,
                onOpenUrl = { url ->
                    viewModel.submitAddress(url)
                    navController.popBackStack(BrowserRoutes.BROWSER, inclusive = false)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.SITE_PERMISSIONS) {
            SitePermissionsScreen(
                permissions = uiState.sitePermissions,
                onTogglePermission = { host, type, allowed ->
                    viewModel.setSitePermission(host, type, allowed)
                },
                onDeletePermission = { viewModel.deleteSitePermission(it) },
                onClearAll = { viewModel.clearSitePermissions() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BrowserRoutes.ACCOUNT) {
            val accountViewModel: AccountViewModel = viewModel()
            AccountScreen(
                viewModel = accountViewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
