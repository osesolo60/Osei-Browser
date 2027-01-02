package com.osei.browser.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.osei.browser.BuildConfig
import com.osei.browser.autofill.AutofillIntegrationManager
import com.osei.browser.autofill.AutofillPolicy
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.domain.BrowserSettings
import com.osei.browser.domain.BrowserTab
import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.ThemeMode
import com.osei.browser.security.TrackerBlocker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    viewModel: BrowserViewModel,
    onOpenAutofillPasswords: () -> Unit = {},
    onOpenSitePermissions: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val autofillStatus = remember { AutofillIntegrationManager.inspectAutofillStatus(context) }
    val providerSummary = AutofillPolicy.formatProviderSummary(autofillStatus, android.os.Build.VERSION.SDK_INT)
    var showEngineDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showHomepageDialog by remember { mutableStateOf(false) }
    var showDownloadDirDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            item { SectionHeader("General") }
            item {
                ClickableSettingRow(
                    title = "Default search engine",
                    subtitle = settings.searchEngine.displayName,
                    onClick = { showEngineDialog = true }
                )
            }
            item {
                ClickableSettingRow(
                    title = "Theme",
                    subtitle = settings.themeMode.displayName,
                    onClick = { showThemeDialog = true }
                )
            }
            item {
                ClickableSettingRow(
                    title = "Homepage",
                    subtitle = if (settings.homepageUrl == BrowserTab.HOME_URL) "Osei Browser Home" else settings.homepageUrl,
                    onClick = { showHomepageDialog = true }
                )
            }
            item {
                ClickableSettingRow(
                    title = "Default download location",
                    subtitle = settings.downloadDirectory,
                    onClick = { showDownloadDirDialog = true }
                )
            }

            item { SectionHeader("Autofill and passwords") }
            item {
                ClickableSettingRow(
                    title = "Autofill and passwords",
                    subtitle = "Google Password Manager, Payments, Contact info, Identity docs, Travel · $providerSummary",
                    onClick = onOpenAutofillPasswords
                )
            }

            item { SectionHeader("Display & Accessibility") }
            item {
                SwitchSettingRow(
                    title = "Desktop site mode by default",
                    subtitle = "Request desktop layouts for newly opened tabs",
                    checked = settings.desktopSiteDefault,
                    onCheckedChange = { viewModel.setDesktopSiteDefault(it) }
                )
            }
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Text size (${settings.textZoomPercent}%)", style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = settings.textZoomPercent.toFloat(),
                        onValueChange = { viewModel.setTextZoomPercent(it.toInt()) },
                        valueRange = 75f..200f,
                        steps = 4
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item { SectionHeader("Privacy & Security") }
            item {
                SwitchSettingRow(
                    title = "Block known trackers & ad scripts",
                    subtitle = "Local third-party filter (${TrackerBlocker.ruleCount()} domains)",
                    checked = settings.blockTrackers,
                    onCheckedChange = { viewModel.setBlockTrackers(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Upgrade HTTP links to HTTPS",
                    subtitle = "Automatically prefer encrypted connections",
                    checked = settings.httpsUpgradeEnabled,
                    onCheckedChange = { viewModel.setHttpsUpgradeEnabled(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Allow JavaScript",
                    subtitle = "Required for most modern websites",
                    checked = settings.javascriptEnabled,
                    onCheckedChange = { viewModel.setJavascriptEnabled(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Allow cookies",
                    subtitle = "Keep you signed in on websites in normal tabs",
                    checked = settings.cookiesEnabled,
                    onCheckedChange = { viewModel.setCookiesEnabled(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Block third-party cookies",
                    subtitle = "Recommended for better cross-site privacy",
                    checked = !settings.thirdPartyCookiesEnabled,
                    onCheckedChange = { viewModel.setThirdPartyCookiesEnabled(!it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Block pop-ups",
                    subtitle = "Stop sites from opening unwanted windows",
                    checked = settings.blockPopups,
                    onCheckedChange = { viewModel.setBlockPopups(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Send Do Not Track & GPC headers",
                    subtitle = "Ask websites not to track or sell your activity",
                    checked = settings.doNotTrack,
                    onCheckedChange = { viewModel.setDoNotTrack(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Block unsafe downloads",
                    subtitle = "Warn and stop unencrypted high-risk installers",
                    checked = settings.blockUnsafeDownloads,
                    onCheckedChange = { viewModel.setBlockUnsafeDownloads(it) }
                )
            }
            item {
                SwitchSettingRow(
                    title = "Save browsing history",
                    subtitle = "Normal tabs only; private tabs never save history",
                    checked = settings.saveHistory,
                    onCheckedChange = { viewModel.setSaveHistory(it) }
                )
            }
            item {
                ClickableSettingRow(
                    title = "Website permissions",
                    subtitle = "Manage saved camera, microphone, and location rules",
                    onClick = onOpenSitePermissions
                )
            }
            item {
                ClickableSettingRow(
                    title = "Clear browsing data",
                    subtitle = "History, cookies, cached storage, and site permissions",
                    onClick = { showClearDialog = true }
                )
            }

            item { SectionHeader("About") }
            item {
                ClickableSettingRow(
                    title = "About Osei Browser",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} · com.osei.browser",
                    onClick = { showAboutDialog = true }
                )
            }
        }
    }

    if (showEngineDialog) {
        AlertDialog(
            onDismissRequest = { showEngineDialog = false },
            title = { Text("Search engine") },
            text = {
                Column {
                    SearchEngine.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setSearchEngine(engine)
                                    showEngineDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = engine == settings.searchEngine,
                                onClick = {
                                    viewModel.setSearchEngine(engine)
                                    showEngineDialog = false
                                }
                            )
                            Text(engine.displayName, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEngineDialog = false }) { Text("Close") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = mode == settings.themeMode,
                                onClick = {
                                    viewModel.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Text(mode.displayName, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            }
        )
    }

    if (showHomepageDialog) {
        var homepageDraft by remember { mutableStateOf(settings.homepageUrl) }
        AlertDialog(
            onDismissRequest = { showHomepageDialog = false },
            title = { Text("Homepage URL") },
            text = {
                OutlinedTextField(
                    value = homepageDraft,
                    onValueChange = { homepageDraft = it },
                    label = { Text("URL or osei://home") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setHomepageUrl(homepageDraft.trim().ifBlank { BrowserTab.HOME_URL })
                    showHomepageDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showHomepageDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDownloadDirDialog) {
        var dirDraft by remember { mutableStateOf(settings.downloadDirectory) }
        AlertDialog(
            onDismissRequest = { showDownloadDirDialog = false },
            title = { Text("Download folder") },
            text = {
                OutlinedTextField(
                    value = dirDraft,
                    onValueChange = { dirDraft = it },
                    label = { Text("Subfolder inside Downloads") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setDownloadDirectory(dirDraft.trim().ifBlank { "Downloads/OseiBrowser" })
                    showDownloadDirDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDirDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearDialog) {
        var clearHistory by remember { mutableStateOf(true) }
        var clearCookies by remember { mutableStateOf(true) }
        var clearStorage by remember { mutableStateOf(true) }
        var clearPerms by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear browsing data") },
            text = {
                Column {
                    CheckboxRow("Browsing history", clearHistory) { clearHistory = it }
                    CheckboxRow("Cookies and site sessions", clearCookies) { clearCookies = it }
                    CheckboxRow("Cached site storage", clearStorage) { clearStorage = it }
                    CheckboxRow("Saved site permissions", clearPerms) { clearPerms = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearBrowsingData(clearHistory, clearCookies, clearStorage, clearPerms)
                    showClearDialog = false
                }) {
                    Text("Clear data")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("Osei Browser") },
            text = {
                Text(
                    "Version ${BuildConfig.VERSION_NAME}\nPackage: com.osei.browser\n\n" +
                        "An original Android web browser built with Kotlin, Jetpack Compose, Material 3, Room, and hardened Android WebView."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun ClickableSettingRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun CheckboxRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, modifier = Modifier.padding(start = 6.dp))
    }
}
