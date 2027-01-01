package com.Osei.browser.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.Osei.browser.browser.BrowserViewModel
import com.Osei.browser.settings.SettingsScreen
import com.Osei.browser.ui.BookmarksScreen
import com.Osei.browser.ui.BrowserScreen
import com.Osei.browser.ui.DownloadsScreen
import com.Osei.browser.ui.HistoryScreen
import com.Osei.browser.ui.TabsScreen

object BrowserRoutes {
    const val BROWSER = "browser"
    const val TABS = "tabs"
    const val BOOKMARKS = "bookmarks"
    const val HISTORY = "history"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"
}

@Composable
fun OseiBrowserNavGraph(viewModel: BrowserViewModel) {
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
                onOpenSettings = { navController.navigate(BrowserRoutes.SETTINGS) }
            )
        }

        composable(BrowserRoutes.TABS) {
            TabsScreen(
                tabs = uiState.tabs,
                activeTabId = uiState.activeTab?.id,
                onSelectTab = { viewModel.selectTab(it) },
                onCloseTab = { viewModel.closeTab(it) },
                onCloseAllTabs = { viewModel.closeAllTabs(it) },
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
                onBack = { navController.popBackStack() }
            )
        }
    }
}
