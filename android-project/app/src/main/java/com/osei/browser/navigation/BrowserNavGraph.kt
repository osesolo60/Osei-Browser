package com.osei.browser.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.settings.SettingsScreen
import com.osei.browser.ui.BookmarksScreen
import com.osei.browser.ui.BrowserScreen
import com.osei.browser.ui.DownloadsScreen
import com.osei.browser.ui.HistoryScreen
import com.osei.browser.ui.SitePermissionsScreen
import com.osei.browser.ui.TabsScreen
import com.osei.browser.ui.AccountScreen
import com.osei.browser.ui.AccountViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

object BrowserRoutes {
    const val BROWSER = "browser"
    const val TABS = "tabs"
    const val BOOKMARKS = "bookmarks"
    const val HISTORY = "history"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"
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
                onOpenTabs = { navController.navigate(BrowserRoutes.TABS) },
                onOpenBookmarks = { navController.navigate(BrowserRoutes.BOOKMARKS) },
                onOpenHistory = { navController.navigate(BrowserRoutes.HISTORY) },
                onOpenDownloads = { navController.navigate(BrowserRoutes.DOWNLOADS) },
                onOpenSettings = { navController.navigate(BrowserRoutes.SETTINGS) },
                onExitPrivateWindow = onExitPrivateWindow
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
                onOpenSitePermissions = { navController.navigate(BrowserRoutes.SITE_PERMISSIONS) },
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
