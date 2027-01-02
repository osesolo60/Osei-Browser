package com.osei.browser.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.osei.browser.PrivateBrowserActivity
import com.osei.browser.browser.BrowserUiState
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.browser.BrowserWebViewCallbacks
import com.osei.browser.browser.CustomTabsLauncher
import com.osei.browser.browser.OseiWebViewFactory
import com.osei.browser.components.AddressBar
import com.osei.browser.components.BottomToolbar
import com.osei.browser.domain.GoogleSearchCategory
import com.osei.browser.domain.GoogleSearchUrlBuilder
import com.osei.browser.domain.PendingDownloadRequest
import com.osei.browser.domain.PendingExternalAppRequest
import com.osei.browser.domain.PendingSslErrorInfo
import com.osei.browser.domain.SearchSourceLink
import com.osei.browser.domain.SecurityState
import com.osei.browser.domain.SitePermissionType
import com.osei.browser.security.PrivateBrowsingPolicy
import com.osei.browser.security.SecurityManager
import com.osei.browser.security.UrlValidator
import kotlinx.coroutines.delay
import org.json.JSONArray

private class RuntimePermissionCallbacks(
    val onGranted: () -> Unit,
    val onDenied: () -> Unit
)

@Composable
fun BrowserScreen(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel,
    onOpenAiSearch: () -> Unit = {},
    onOpenTabs: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit = {},
    onExitPrivateWindow: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activeTab = uiState.activeTab ?: return
    val currentSettings by rememberUpdatedState(uiState.settings)
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showSecuritySheet by remember { mutableStateOf(false) }
    var sourcesExpanded by remember { mutableStateOf(false) }

    val webViewCache = remember { mutableStateMapOf<String, WebView>() }
    val lastNavigationTokens = remember { mutableStateMapOf<String, Long>() }
    // Plain remembered map: do not trigger Compose recomposition when caching applied WebView settings.
    val appliedWebViewSettings = remember { mutableMapOf<String, Triple<com.osei.browser.domain.BrowserSettings, Boolean, Boolean>>() }
    val activeWebView = webViewCache[activeTab.id]

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findActiveIndex by remember { mutableIntStateOf(0) }
    var findTotalMatches by remember { mutableIntStateOf(0) }

    // HTML5 fullscreen video state (e.g., YouTube or supported HTML5 players)
    var customVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var previousOrientation by remember { mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }

    fun setSystemBarsVisible(visible: Boolean) {
        val activity = context.findActivity() ?: return
        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        if (visible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun exitFullscreenVideo() {
        val cb = customViewCallback
        customVideoView = null
        customViewCallback = null
        cb?.onCustomViewHidden()
        setSystemBarsVisible(true)
        context.findActivity()?.requestedOrientation = previousOrientation
    }

    BackHandler(enabled = customVideoView != null || showFindBar || !activeTab.isHome) {
        when {
            customVideoView != null -> exitFullscreenVideo()
            showFindBar -> {
                showFindBar = false
                findQuery = ""
                activeWebView?.clearMatches()
            }
            activeWebView?.canGoBack() == true -> {
                if (activeTab.errorDescription != null) {
                    viewModel.clearActiveTabError()
                }
                activeWebView.goBack()
            }
            !activeTab.isHome -> viewModel.goHome()
        }
    }

    LaunchedEffect(activeTab.id, activeTab.url) {
        sourcesExpanded = false
    }

    LaunchedEffect(activeTab.id) {
        if (customVideoView != null) {
            exitFullscreenVideo()
        }
    }

    LaunchedEffect(activeTab.id, activeTab.url, activeTab.isLoading) {
        if (!activeTab.isHome &&
            !activeTab.isLoading &&
            activeTab.errorDescription == null &&
            GoogleSearchUrlBuilder.detectCategoryFromUrl(activeTab.url) == GoogleSearchCategory.AI_MODE
        ) {
            delay(900)
            webViewCache[activeTab.id]?.let { wv ->
                extractAiModeSourceLinks(wv) { links ->
                    if (links.isNotEmpty()) {
                        viewModel.updateTabSourceLinks(activeTab.id, links)
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState.tabs.map { it.id }) {
        val openIds = uiState.tabs.map { it.id }.toSet()
        val staleIds = webViewCache.keys.filterNot { it in openIds }
        staleIds.forEach { staleId ->
            lastNavigationTokens.remove(staleId)
            appliedWebViewSettings.remove(staleId)
            webViewCache.remove(staleId)?.destroy()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (customVideoView != null) {
                exitFullscreenVideo()
            }
            lastNavigationTokens.clear()
            appliedWebViewSettings.clear()
            webViewCache.values.forEach { it.destroy() }
            webViewCache.clear()
        }
    }

    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        fileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        fileCallback = null
    }

    var pendingRuntimeCallbacks by remember { mutableStateOf<RuntimePermissionCallbacks?>(null) }
    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.isNotEmpty() && results.values.all { it }
        if (allGranted) {
            pendingRuntimeCallbacks?.onGranted?.invoke()
        } else {
            pendingRuntimeCallbacks?.onDenied?.invoke()
        }
        pendingRuntimeCallbacks = null
    }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    val customTabToolbarColor = MaterialTheme.colorScheme.surface.toArgb()

    fun openInCustomTabs(url: String, securityState: SecurityState) {
        CustomTabsLauncher.launch(
            context = context,
            url = url,
            toolbarColorArgb = customTabToolbarColor,
            securityState = securityState
        ).onFailure { err ->
            viewModel.notifyMessage(err.message ?: "Unable to open Chrome Custom Tabs.")
        }
    }

    fun launchPrivateTab() {
        if (!uiState.isIsolatedPrivateProcess &&
            PrivateBrowsingPolicy.isProcessIsolationSupported(Build.VERSION.SDK_INT)
        ) {
            context.startActivity(Intent(context, PrivateBrowserActivity::class.java))
        } else {
            viewModel.openInNewTab(isIncognito = true)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.statusBarsPadding()) {
                Box {
                    AddressBar(
                        tab = activeTab,
                        tabCount = uiState.totalTabCount,
                        suggestions = uiState.omniboxSuggestions,
                        onQueryChange = { viewModel.updateOmniboxQuery(it) },
                        onSubmitUrl = {
                            showFindBar = false
                            viewModel.submitAddress(it)
                        },
                        onReloadOrStop = {
                            if (activeTab.isLoading) {
                                activeWebView?.stopLoading()
                            } else if (
                                activeTab.errorDescription != null ||
                                activeWebView == null ||
                                activeWebView.url.isNullOrBlank()
                            ) {
                                viewModel.reloadActiveTab()
                            } else {
                                activeWebView.reload()
                            }
                        },
                        onOpenTabs = onOpenTabs,
                        onOpenMenu = { menuExpanded = true },
                        onSecurityClick = { showSecuritySheet = true },
                        onOpenAiSearch = onOpenAiSearch
                    )
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 48.dp)) {
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Google AI Mode") }, onClick = {
                                menuExpanded = false
                                onOpenAiSearch()
                            })
                            DropdownMenuItem(text = { Text("New Tab") }, onClick = {
                                menuExpanded = false
                                viewModel.openInNewTab(isIncognito = uiState.isIsolatedPrivateProcess)
                            })
                            if (!uiState.isIsolatedPrivateProcess) {
                                DropdownMenuItem(text = { Text("New Private Tab") }, onClick = {
                                    menuExpanded = false
                                    launchPrivateTab()
                                })
                            }
                            if (uiState.isIsolatedPrivateProcess && onExitPrivateWindow != null) {
                                DropdownMenuItem(text = { Text("Close Private Window") }, onClick = {
                                    menuExpanded = false
                                    onExitPrivateWindow()
                                })
                            }
                            if (!activeTab.isHome) {
                                if (!activeTab.isIncognito && !uiState.isIsolatedPrivateProcess) {
                                    DropdownMenuItem(text = { Text("Bookmark this page") }, onClick = {
                                        menuExpanded = false
                                        viewModel.addCurrentPageBookmark()
                                    })
                                }
                                DropdownMenuItem(text = { Text("Find in page") }, onClick = {
                                    menuExpanded = false
                                    showFindBar = true
                                })
                                DropdownMenuItem(text = { Text("Share page") }, onClick = {
                                    menuExpanded = false
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                        putExtra(Intent.EXTRA_TEXT, activeTab.url)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Share via"))
                                    }.onFailure {
                                        viewModel.notifyMessage("No share target available.")
                                    }
                                })
                                DropdownMenuItem(text = { Text("Copy link") }, onClick = {
                                    menuExpanded = false
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("URL", activeTab.url))
                                    viewModel.notifyMessage("Link copied to clipboard.")
                                })
                                DropdownMenuItem(text = { Text("Print / Save as PDF") }, onClick = {
                                    menuExpanded = false
                                    activeWebView?.let { webView ->
                                        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                                        val adapter = webView.createPrintDocumentAdapter(activeTab.title.ifBlank { "OseiPage" })
                                        printManager.print("Osei Browser Print", adapter, PrintAttributes.Builder().build())
                                    }
                                })
                                if (CustomTabsLauncher.canLaunchUrl(activeTab.url, activeTab.securityState)) {
                                    DropdownMenuItem(text = { Text("Open in Chrome Custom Tabs") }, onClick = {
                                        menuExpanded = false
                                        openInCustomTabs(activeTab.url, activeTab.securityState)
                                    })
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(if (activeTab.isDesktopMode) "Mobile site" else "Desktop site") },
                                onClick = {
                                    menuExpanded = false
                                    val nextDesktop = !activeTab.isDesktopMode
                                    viewModel.toggleDesktopModeForActiveTab()
                                    activeWebView?.let { webView ->
                                        OseiWebViewFactory.applySettings(
                                            webView = webView,
                                            isIncognito = activeTab.isIncognito,
                                            isIsolatedPrivateProcess = uiState.isIsolatedPrivateProcess,
                                            settings = uiState.settings,
                                            desktopMode = nextDesktop
                                        )
                                        webView.reload()
                                    }
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Bookmarks") }, onClick = {
                                menuExpanded = false
                                onOpenBookmarks()
                            })
                            DropdownMenuItem(text = { Text("History") }, onClick = {
                                menuExpanded = false
                                onOpenHistory()
                            })
                            DropdownMenuItem(text = { Text("Downloads") }, onClick = {
                                menuExpanded = false
                                onOpenDownloads()
                            })
                            if (!uiState.isIsolatedPrivateProcess) {
                                DropdownMenuItem(text = { Text("Account & Sync") }, onClick = {
                                    menuExpanded = false
                                    onOpenAccount()
                                })
                            }
                            DropdownMenuItem(text = { Text("Settings") }, onClick = {
                                menuExpanded = false
                                onOpenSettings()
                            })
                        }
                    }
                }

                val activeGoogleCategory = if (!activeTab.isHome && activeTab.errorDescription == null) {
                    GoogleSearchUrlBuilder.detectCategoryFromUrl(activeTab.url)
                } else {
                    null
                }
                if (activeGoogleCategory != null) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(GoogleSearchCategory.entries) { category ->
                                    FilterChip(
                                        selected = activeGoogleCategory == category,
                                        onClick = { viewModel.switchActiveGoogleCategory(category) },
                                        leadingIcon = if (category == GoogleSearchCategory.AI_MODE) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Outlined.AutoAwesome,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        label = {
                                            Text(
                                                text = category.label,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }

                if (showFindBar && !activeTab.isHome) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedTextField(
                                    value = findQuery,
                                    onValueChange = { text ->
                                        findQuery = text
                                        if (text.isBlank()) {
                                            activeWebView?.clearMatches()
                                            findActiveIndex = 0
                                            findTotalMatches = 0
                                        } else {
                                            activeWebView?.setFindListener { active, total, _ ->
                                                findActiveIndex = if (total > 0) active + 1 else 0
                                                findTotalMatches = total
                                            }
                                            activeWebView?.findAllAsync(text)
                                        }
                                    },
                                    placeholder = { Text("Find in page") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$findActiveIndex/$findTotalMatches",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(onClick = { activeWebView?.findNext(false) }) {
                                    Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(onClick = { activeWebView?.findNext(true) }) {
                                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                                }
                                IconButton(onClick = {
                                    showFindBar = false
                                    findQuery = ""
                                    activeWebView?.clearMatches()
                                }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Close find bar")
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        },
        bottomBar = {
            BottomToolbar(
                canGoBack = activeTab.canGoBack,
                canGoForward = activeTab.canGoForward,
                tabCount = uiState.totalTabCount,
                onBack = {
                    if (activeTab.errorDescription != null) {
                        viewModel.clearActiveTabError()
                    }
                    activeWebView?.goBack()
                },
                onForward = { activeWebView?.goForward() },
                onHome = {
                    showFindBar = false
                    viewModel.goHome()
                },
                onNewTab = {
                    showFindBar = false
                    viewModel.openInNewTab(isIncognito = uiState.isIsolatedPrivateProcess)
                },
                onTabs = onOpenTabs
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (activeTab.isHome) {
                HomeScreen(
                    isIncognito = activeTab.isIncognito,
                    isIsolatedPrivateProcess = uiState.isIsolatedPrivateProcess,
                    searchEngine = uiState.settings.searchEngine,
                    shortcuts = uiState.quickShortcuts,
                    recentHistory = uiState.recentHistory,
                    onSearchEngineSelected = { viewModel.setSearchEngine(it) },
                    onSubmitQuery = { viewModel.submitAddress(it) },
                    onOpenUrl = { viewModel.submitAddress(it) },
                    onViewHistory = onOpenHistory,
                    onOpenAiSearch = onOpenAiSearch,
                    onSubmitCategorySearch = { q, category ->
                        viewModel.submitGoogleCategorySearch(q, category)
                    }
                )
            } else if (activeTab.errorDescription != null) {
                val canOpenCustomTab = CustomTabsLauncher.canLaunchUrl(activeTab.url, activeTab.securityState)
                val isAiModeError =
                    GoogleSearchUrlBuilder.detectCategoryFromUrl(activeTab.url) == GoogleSearchCategory.AI_MODE &&
                        activeTab.securityState != SecurityState.SSL_ERROR
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (isAiModeError) Icons.Outlined.AutoAwesome else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (isAiModeError) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = when {
                            activeTab.securityState == SecurityState.SSL_ERROR ->
                                "Connection blocked for your security"
                            isAiModeError ->
                                "Google AI Mode is unavailable"
                            else ->
                                "This page couldn't be loaded"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isAiModeError) {
                            "${activeTab.errorDescription}\n\nYou can continue with ordinary Google Search or retry loading AI Mode."
                        } else {
                            activeTab.errorDescription
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    if (isAiModeError) {
                        Button(onClick = { viewModel.continueWithStandardGoogleSearch() }) {
                            Text("Continue with Google Search")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = { viewModel.reloadActiveTab() }) {
                            Text("Reload AI Mode")
                        }
                    } else {
                        Button(onClick = { viewModel.reloadActiveTab() }) {
                            Text("Reload")
                        }
                    }
                    if (canOpenCustomTab) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = { openInCustomTabs(activeTab.url, activeTab.securityState) }) {
                            Text("Open in Chrome Custom Tabs")
                        }
                    }
                    TextButton(onClick = { viewModel.goHome() }) {
                        Text("Back to Home")
                    }
                }
            } else {
                key(activeTab.id) {
                    AndroidView(
                        factory = { ctx ->
                            val cached = webViewCache.getOrPut(activeTab.id) {
                                OseiWebViewFactory.create(
                                    context = ctx,
                                    isIncognito = activeTab.isIncognito,
                                    isIsolatedPrivateProcess = uiState.isIsolatedPrivateProcess,
                                    settingsProvider = { currentSettings },
                                    desktopMode = activeTab.isDesktopMode,
                                    callbacks = object : BrowserWebViewCallbacks {
                                    override fun onPageStarted(url: String) {
                                        viewModel.onWebPageStarted(activeTab.id, url)
                                    }

                                    override fun onPageFinished(
                                        url: String,
                                        title: String,
                                        canGoBack: Boolean,
                                        canGoForward: Boolean
                                    ) {
                                        viewModel.onWebPageFinished(activeTab.id, url, title, canGoBack, canGoForward)
                                        if (GoogleSearchUrlBuilder.detectCategoryFromUrl(url) == GoogleSearchCategory.AI_MODE) {
                                            webViewCache[activeTab.id]?.let { wv ->
                                                extractAiModeSourceLinks(wv) { links ->
                                                    viewModel.updateTabSourceLinks(activeTab.id, links)
                                                }
                                            }
                                        }
                                    }

                                    override fun onVisitedHistoryUpdated(
                                        url: String,
                                        canGoBack: Boolean,
                                        canGoForward: Boolean
                                    ) {
                                        viewModel.onVisitedHistoryUpdated(activeTab.id, url, canGoBack, canGoForward)
                                    }

                                    override fun onProgressChanged(progress: Int) {
                                        viewModel.onWebProgress(activeTab.id, progress)
                                    }

                                    override fun onTitleChanged(title: String) {
                                        viewModel.onWebTitle(activeTab.id, title)
                                    }

                                    override fun onSecurityStateChanged(
                                        state: SecurityState,
                                        sslInfo: PendingSslErrorInfo?
                                    ) {
                                        viewModel.onWebSecurityState(activeTab.id, state, sslInfo)
                                    }

                                    override fun onTrackerBlocked() {
                                        viewModel.onTrackerBlocked(activeTab.id)
                                    }

                                    override fun onPageError(description: String) {
                                        viewModel.onWebError(activeTab.id, description)
                                    }

                                    override fun onOpenInNewTab(url: String) {
                                        viewModel.openInNewTab(
                                            url = url,
                                            isIncognito = activeTab.isIncognito || uiState.isIsolatedPrivateProcess
                                        )
                                    }

                                    override fun onBlockedLink(reason: String) {
                                        viewModel.notifyMessage(reason)
                                    }

                                    override fun onDownloadRequested(request: PendingDownloadRequest) {
                                        viewModel.requestDownload(request)
                                    }

                                    override fun onExternalAppRequested(request: PendingExternalAppRequest) {
                                        viewModel.requestExternalApp(request)
                                    }

                                    override fun onShowCustomView(
                                        view: View,
                                        callback: WebChromeClient.CustomViewCallback
                                    ) {
                                        if (customVideoView != null) {
                                            callback.onCustomViewHidden()
                                            return
                                        }
                                        val activity = context.findActivity()
                                        previousOrientation = activity?.requestedOrientation
                                            ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        setSystemBarsVisible(false)
                                        customViewCallback = callback
                                        customVideoView = view
                                    }

                                    override fun onHideCustomView() {
                                        exitFullscreenVideo()
                                    }

                                    override fun onFileChooserRequested(
                                        filePathCallback: ValueCallback<Array<Uri>>,
                                        params: WebChromeClient.FileChooserParams
                                    ): Boolean {
                                        fileCallback?.onReceiveValue(null)
                                        fileCallback = filePathCallback
                                        val mimeTypes = params.acceptTypes
                                            ?.filter { it.isNotBlank() }
                                            ?.toTypedArray()
                                            ?.takeIf { it.isNotEmpty() }
                                            ?: arrayOf("*/*")
                                        return try {
                                            fileChooserLauncher.launch(mimeTypes)
                                            true
                                        } catch (_: Exception) {
                                            fileCallback?.onReceiveValue(null)
                                            fileCallback = null
                                            viewModel.notifyMessage("Unable to open file picker.")
                                            false
                                        }
                                    }

                                    override fun onGeolocationPermissionPrompt(
                                        origin: String,
                                        callback: GeolocationPermissions.Callback
                                    ) {
                                        viewModel.handleSitePermissionRequest(
                                            origin = origin,
                                            type = SitePermissionType.LOCATION,
                                            isIncognito = activeTab.isIncognito
                                        ) { allowed ->
                                            if (allowed) {
                                                pendingRuntimeCallbacks = RuntimePermissionCallbacks(
                                                    onGranted = { callback.invoke(origin, true, false) },
                                                    onDenied = { callback.invoke(origin, false, false) }
                                                )
                                                runtimePermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            } else {
                                                callback.invoke(origin, false, false)
                                            }
                                        }
                                    }

                                    override fun onGeolocationPermissionHidden() {
                                        viewModel.dismissSitePermissionPrompt()
                                    }

                                    override fun onWebPermissionPrompt(request: PermissionRequest) {
                                        val isVideo = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                                        val isAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                        if (!isVideo && !isAudio) {
                                            request.deny()
                                            return
                                        }
                                        val type = if (isVideo) SitePermissionType.CAMERA else SitePermissionType.MICROPHONE
                                        viewModel.handleSitePermissionRequest(
                                            origin = request.origin.toString(),
                                            type = type,
                                            isIncognito = activeTab.isIncognito
                                        ) { allowed ->
                                            if (allowed) {
                                                val androidPerms = buildList {
                                                    if (isVideo) add(Manifest.permission.CAMERA)
                                                    if (isAudio) add(Manifest.permission.RECORD_AUDIO)
                                                }.toTypedArray()
                                                pendingRuntimeCallbacks = RuntimePermissionCallbacks(
                                                    onGranted = { request.grant(request.resources) },
                                                    onDenied = { request.deny() }
                                                )
                                                runtimePermissionLauncher.launch(androidPerms)
                                            } else {
                                                request.deny()
                                            }
                                        }
                                    }

                                    override fun onWebPermissionCanceled(request: PermissionRequest) {
                                        viewModel.dismissSitePermissionPrompt()
                                    }
                                }
                                ).also { webView ->
                                    lastNavigationTokens[activeTab.id] = activeTab.navigationToken
                                    if (UrlValidator.isAllowedWebUrl(activeTab.url)) {
                                        webView.loadUrl(
                                            activeTab.url,
                                            OseiWebViewFactory.buildRequestHeaders(currentSettings)
                                        )
                                    }
                                }
                            }
                            (cached.parent as? ViewGroup)?.removeView(cached)
                            cached
                        },
                        update = { webView ->
                            val settingsKey = Triple(
                                currentSettings,
                                activeTab.isIncognito,
                                activeTab.isDesktopMode
                            )
                            if (appliedWebViewSettings[activeTab.id] != settingsKey) {
                                OseiWebViewFactory.applySettings(
                                    webView = webView,
                                    isIncognito = activeTab.isIncognito,
                                    isIsolatedPrivateProcess = uiState.isIsolatedPrivateProcess,
                                    settings = currentSettings,
                                    desktopMode = activeTab.isDesktopMode
                                )
                                appliedWebViewSettings[activeTab.id] = settingsKey
                            }
                            // Only issue a fresh loadUrl when navigationToken changes so redirects
                            // (e.g., google.com -> www.google.com/?...) never reload in a loop.
                            val previousToken = lastNavigationTokens[activeTab.id]
                            if (previousToken != activeTab.navigationToken) {
                                lastNavigationTokens[activeTab.id] = activeTab.navigationToken
                                if (UrlValidator.isAllowedWebUrl(activeTab.url)) {
                                    webView.loadUrl(
                                        activeTab.url,
                                        OseiWebViewFactory.buildRequestHeaders(currentSettings)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (activeTab.searchSourceLinks.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { sourcesExpanded = !sourcesExpanded }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Website Sources (${activeTab.searchSourceLinks.size})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                                Icon(
                                    imageVector = if (sourcesExpanded) {
                                        Icons.Outlined.KeyboardArrowDown
                                    } else {
                                        Icons.Outlined.KeyboardArrowUp
                                    },
                                    contentDescription = if (sourcesExpanded) "Hide sources" else "Show sources"
                                )
                            }

                            if (sourcesExpanded) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                ) {
                                    items(activeTab.searchSourceLinks, key = { it.url }) { link ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    sourcesExpanded = false
                                                    viewModel.submitAddress(link.url)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Public,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = link.title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = link.host,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Fullscreen HTML5 video overlay (hides browser chrome cleanly)
    customVideoView?.let { videoView ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = {
                    (videoView.parent as? ViewGroup)?.removeView(videoView)
                    videoView
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    uiState.pendingSslError?.let { ssl ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissSslError() },
            title = { Text("Security certificate blocked") },
            text = {
                Text("${ssl.errorMessage}\n\nHost: ${ssl.host}\n\nOsei Browser never bypasses invalid SSL certificates.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissSslError()
                    viewModel.goHome()
                }) {
                    Text("Go back to safety")
                }
            }
        )
    }

    uiState.pendingSitePermission?.let { prompt ->
        var rememberChoice by remember(prompt.host, prompt.permissionType) { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissSitePermissionPrompt() },
            title = { Text("${prompt.permissionType.displayName} request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${prompt.host} is asking to use your ${prompt.permissionType.displayName.lowercase()}.")
                    if (!activeTab.isIncognito && !uiState.isIsolatedPrivateProcess) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                            Text("Remember my decision for this site")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { prompt.onResolve(true, rememberChoice) }) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt.onResolve(false, rememberChoice) }) {
                    Text("Block")
                }
            }
        )
    }

    uiState.pendingDownload?.let { dl ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissDownloadPrompt() },
            title = { Text(if (dl.isRiskyFileType) "Potentially unsafe download" else "Download file?") },
            text = {
                val warning = dl.riskReason?.let { "\n\n$it" }.orEmpty()
                Text("File: ${dl.suggestedFilename}\nSource: ${UrlValidator.extractHost(dl.url)}$warning")
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDownload(dl) }) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDownloadPrompt() }) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.pendingExternalApp?.let { ext ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissExternalApp() },
            title = { Text("Open external app?") },
            text = { Text("A website wants to open an external \"${ext.scheme}:\" link:\n${ext.url}") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissExternalApp()
                    val uri = runCatching { Uri.parse(ext.url) }.getOrNull()
                    if (uri != null && SecurityManager.isSafeExternalScheme(uri.scheme)) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: ActivityNotFoundException) {
                            viewModel.notifyMessage("No installed app can open this link.")
                        }
                    } else {
                        viewModel.notifyMessage("Blocked unsafe external link.")
                    }
                }) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissExternalApp() }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSecuritySheet) {
        AlertDialog(
            onDismissRequest = { showSecuritySheet = false },
            title = { Text("Connection & Privacy") },
            text = {
                val detail = when (activeTab.securityState) {
                    SecurityState.HOME -> "Osei Browser internal home screen. No remote website is loaded."
                    SecurityState.SECURE_HTTPS ->
                        "Connected to ${UrlValidator.extractHost(activeTab.url)} using HTTPS.\n" +
                            "Trackers blocked on this page: ${activeTab.blockedTrackerCount}."
                    SecurityState.INSECURE_HTTP ->
                        "This connection uses unencrypted HTTP. Avoid entering sensitive information.\n" +
                            "Trackers blocked on this page: ${activeTab.blockedTrackerCount}."
                    SecurityState.SSL_ERROR -> activeTab.sslErrorSummary ?: "Invalid TLS certificate blocked."
                }
                Text(detail)
            },
            confirmButton = {
                TextButton(onClick = { showSecuritySheet = false }) {
                    Text("Close")
                }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun extractAiModeSourceLinks(
    webView: WebView,
    onExtracted: (List<SearchSourceLink>) -> Unit
) {
    val script = """
        (function() {
          try {
            var anchors = Array.prototype.slice.call(document.querySelectorAll('a[href]'));
            var seen = {};
            var results = [];
            for (var i = 0; i < anchors.length; i++) {
              var a = anchors[i];
              var href = a.href || '';
              if (!/^https?:\/\//i.test(href)) continue;
              var u = new URL(href);
              var host = (u.hostname || '').toLowerCase();
              if (!host || host === 'google.com' || host.endsWith('.google.com') ||
                  /(?:^|\.)google\.[a-z.]{2,6}$/.test(host) ||
                  host === 'gstatic.com' || host.endsWith('.gstatic.com') ||
                  host === 'googleusercontent.com' || host.endsWith('.googleusercontent.com')) {
                continue;
              }
              if (seen[href]) continue;
              seen[href] = true;
              var label = (a.innerText || a.getAttribute('aria-label') || host).trim().replace(/\s+/g, ' ');
              if (!label) label = host;
              results.push({ title: label.slice(0, 120), url: href, host: host.replace(/^www\./, '') });
              if (results.length >= 12) break;
            }
            return JSON.stringify(results);
          } catch (e) {
            return '[]';
          }
        })();
    """.trimIndent()

    webView.evaluateJavascript(script) { raw ->
        val links = parseSourceLinksJson(raw)
        onExtracted(links)
    }
}

private fun parseSourceLinksJson(rawResult: String?): List<SearchSourceLink> {
    if (rawResult.isNullOrBlank() || rawResult == "null") return emptyList()
    val unquoted = if (rawResult.length >= 2 && rawResult.startsWith("\"") && rawResult.endsWith("\"")) {
        runCatching { org.json.JSONTokener(rawResult).nextValue() as? String }.getOrNull() ?: return emptyList()
    } else {
        rawResult
    }
    return runCatching {
        val array = JSONArray(unquoted)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (!UrlValidator.isAllowedWebUrl(url)) continue
                val host = obj.optString("host").ifBlank { UrlValidator.extractHost(url) }
                val title = obj.optString("title").ifBlank { host }
                add(SearchSourceLink(title = title, url = url, host = host))
            }
        }
    }.getOrDefault(emptyList())
}
