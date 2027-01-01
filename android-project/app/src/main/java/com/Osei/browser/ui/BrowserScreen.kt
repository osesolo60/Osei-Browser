package com.Osei.browser.ui

import android.content.Intent
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.Osei.browser.browser.BrowserUiState
import com.Osei.browser.browser.BrowserViewModel
import com.Osei.browser.browser.BrowserWebViewCallbacks
import com.Osei.browser.browser.OseiWebViewFactory
import com.Osei.browser.components.AddressBar
import com.Osei.browser.components.BottomToolbar
import com.Osei.browser.domain.PendingDownloadRequest
import com.Osei.browser.domain.PendingExternalAppRequest
import com.Osei.browser.domain.PendingSslErrorInfo
import com.Osei.browser.domain.SecurityState
import com.Osei.browser.security.UrlValidator

@Composable
fun BrowserScreen(
    uiState: BrowserUiState,
    viewModel: BrowserViewModel,
    onOpenTabs: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val activeTab = uiState.activeTab ?: return
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showSecuritySheet by remember { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        fileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        fileCallback = null
    }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Box(modifier = Modifier.statusBarsPadding()) {
                AddressBar(
                    tab = activeTab,
                    tabCount = uiState.totalTabCount,
                    onSubmitUrl = { viewModel.submitAddress(it) },
                    onReloadOrStop = {
                        if (activeTab.isLoading) activeWebView?.stopLoading()
                        else activeWebView?.reload()
                    },
                    onOpenTabs = onOpenTabs,
                    onOpenMenu = { menuExpanded = true },
                    onSecurityClick = { showSecuritySheet = true }
                )
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 48.dp)) {
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("New Tab") }, onClick = {
                            menuExpanded = false
                            viewModel.openInNewTab(isIncognito = false)
                        })
                        DropdownMenuItem(text = { Text("New Private Tab") }, onClick = {
                            menuExpanded = false
                            viewModel.openInNewTab(isIncognito = true)
                        })
                        if (!activeTab.isHome && !activeTab.isIncognito) {
                            DropdownMenuItem(text = { Text("Bookmark this page") }, onClick = {
                                menuExpanded = false
                                viewModel.addCurrentPageBookmark()
                            })
                        }
                        DropdownMenuItem(
                            text = { Text(if (activeTab.isDesktopMode) "Mobile site" else "Desktop site") },
                            onClick = {
                                menuExpanded = false
                                viewModel.toggleDesktopModeForActiveTab()
                                activeWebView?.reload()
                            }
                        )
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
                        DropdownMenuItem(text = { Text("Settings") }, onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        })
                    }
                }
            }
        },
        bottomBar = {
            BottomToolbar(
                canGoBack = activeTab.canGoBack,
                canGoForward = activeTab.canGoForward,
                tabCount = uiState.totalTabCount,
                onBack = { activeWebView?.goBack() },
                onForward = { activeWebView?.goForward() },
                onHome = { viewModel.goHome() },
                onTabs = onOpenTabs,
                onMenu = { menuExpanded = true }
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
                    searchEngine = uiState.settings.searchEngine,
                    shortcuts = uiState.quickShortcuts,
                    recentHistory = uiState.recentHistory,
                    onSearchEngineSelected = { viewModel.setSearchEngine(it) },
                    onSubmitQuery = { viewModel.submitAddress(it) },
                    onOpenUrl = { viewModel.submitAddress(it) },
                    onViewHistory = onOpenHistory
                )
            } else if (activeTab.errorDescription != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (activeTab.securityState == SecurityState.SSL_ERROR) {
                            "Connection blocked for your security"
                        } else {
                            "This page couldn't be loaded"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = activeTab.errorDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(onClick = { viewModel.submitAddress(activeTab.url) }) {
                        Text("Try again")
                    }
                    TextButton(onClick = { viewModel.goHome() }) {
                        Text("Back to Home")
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        OseiWebViewFactory.create(
                            context = ctx,
                            isIncognito = activeTab.isIncognito,
                            settings = uiState.settings,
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

                                override fun onPageError(description: String) {
                                    viewModel.onWebError(activeTab.id, description)
                                }

                                override fun onDownloadRequested(request: PendingDownloadRequest) {
                                    viewModel.requestDownload(request)
                                }

                                override fun onExternalAppRequested(request: PendingExternalAppRequest) {
                                    viewModel.requestExternalApp(request)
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
                                    fileChooserLauncher.launch(mimeTypes)
                                    return true
                                }

                                override fun onGeolocationPermissionPrompt(
                                    origin: String,
                                    callback: GeolocationPermissions.Callback
                                ) {
                                    // Deny by default unless explicitly granted via site permissions.
                                    callback.invoke(origin, false, false)
                                }

                                override fun onWebPermissionPrompt(request: PermissionRequest) {
                                    // Never auto-grant camera/microphone requests from arbitrary websites.
                                    request.deny()
                                }
                            }
                        ).also { webView ->
                            activeWebView = webView
                            if (UrlValidator.isAllowedWebUrl(activeTab.url)) {
                                webView.loadUrl(
                                    activeTab.url,
                                    OseiWebViewFactory.buildRequestHeaders(uiState.settings)
                                )
                            }
                        }
                    },
                    update = { webView ->
                        activeWebView = webView
                        OseiWebViewFactory.applySettings(
                            webView = webView,
                            isIncognito = activeTab.isIncognito,
                            settings = uiState.settings,
                            desktopMode = activeTab.isDesktopMode
                        )
                        if (webView.url != activeTab.url && UrlValidator.isAllowedWebUrl(activeTab.url)) {
                            webView.loadUrl(
                                activeTab.url,
                                OseiWebViewFactory.buildRequestHeaders(uiState.settings)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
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
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ext.url)))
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
            title = { Text("Connection details") },
            text = {
                val detail = when (activeTab.securityState) {
                    SecurityState.HOME -> "Osei Browser internal home screen. No remote website is loaded."
                    SecurityState.SECURE_HTTPS -> "Connected to ${UrlValidator.extractHost(activeTab.url)} using HTTPS."
                    SecurityState.INSECURE_HTTP -> "This connection uses unencrypted HTTP. Avoid entering sensitive information."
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
