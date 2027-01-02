package com.osei.browser.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ContactPage
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.osei.browser.autofill.AutofillIntegrationManager
import com.osei.browser.autofill.AutofillLaunchOutcome
import com.osei.browser.autofill.AutofillPolicy
import com.osei.browser.autofill.AutofillSectionOption
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.domain.BrowserSettings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutofillPasswordsScreen(
    settings: BrowserSettings,
    isIncognito: Boolean,
    viewModel: BrowserViewModel,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var providerStatus by remember {
        mutableStateOf(AutofillIntegrationManager.inspectAutofillStatus(context))
    }
    var activeDialogOption by remember { mutableStateOf<AutofillSectionOption?>(null) }
    var unavailableInfo by remember { mutableStateOf<AutofillLaunchOutcome.Unavailable?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                providerStatus = AutofillIntegrationManager.inspectAutofillStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun handleLaunchOutcome(outcome: AutofillLaunchOutcome) {
        when (outcome) {
            is AutofillLaunchOutcome.Launched -> {
                scope.launch {
                    snackbarHostState.showSnackbar("Opened ${outcome.targetLabel}")
                }
            }
            is AutofillLaunchOutcome.Unavailable -> {
                unavailableInfo = outcome
            }
        }
    }

    val providerSummary = AutofillPolicy.formatProviderSummary(providerStatus, Build.VERSION.SDK_INT)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Autofill and passwords",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isIncognito) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Private tab active: WebView Autofill, passkeys, and form saving are strictly disabled in incognito mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.VpnKey,
                    title = AutofillSectionOption.GOOGLE_PASSWORD_MANAGER.title,
                    subtitle = if (settings.autofillEnabled && settings.passkeysEnabled) {
                        "Saved passwords & WebAuthn passkeys via Android / Google"
                    } else if (settings.autofillEnabled) {
                        "Saved passwords via system autofill · Passkeys off"
                    } else {
                        "WebView autofill paused · Tap to manage"
                    },
                    onClick = { activeDialogOption = AutofillSectionOption.GOOGLE_PASSWORD_MANAGER }
                )
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.CreditCard,
                    title = AutofillSectionOption.PAYMENTS.title,
                    subtitle = if (settings.autofillEnabled && settings.paymentAutofillEnabled) {
                        "Payment methods, Google Pay & HTML card autocomplete"
                    } else {
                        "Payment form autofill paused"
                    },
                    onClick = { activeDialogOption = AutofillSectionOption.PAYMENTS }
                )
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.ContactPage,
                    title = AutofillSectionOption.CONTACT_INFO.title,
                    subtitle = if (settings.autofillEnabled && settings.addressAutofillEnabled) {
                        "Names, phone numbers & addresses via Android Autofill"
                    } else {
                        "Contact & address form autofill off"
                    },
                    onClick = { activeDialogOption = AutofillSectionOption.CONTACT_INFO }
                )
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.Badge,
                    title = AutofillSectionOption.IDENTITY_DOCS.title,
                    subtitle = "Checks for an installed digital ID provider",
                    onClick = { activeDialogOption = AutofillSectionOption.IDENTITY_DOCS }
                )
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.Flight,
                    title = AutofillSectionOption.TRAVEL.title,
                    subtitle = "Supported travel & vehicle autofill providers",
                    onClick = { activeDialogOption = AutofillSectionOption.TRAVEL }
                )
            }

            item {
                AutofillOptionCard(
                    icon = Icons.Outlined.AutoFixHigh,
                    title = AutofillSectionOption.AUTOFILL_SETTINGS.title,
                    subtitle = providerSummary,
                    onClick = { activeDialogOption = AutofillSectionOption.AUTOFILL_SETTINGS }
                )
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GppGood,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "WebView Autofill & Privacy Controls",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = "Osei Browser integrates HTML autocomplete attributes (username, password, name, phone, address, and payment fields) directly with Android's Autofill Framework in normal tabs. Passwords, card numbers, CVVs, IDs, and travel records are never saved in plain text or exposed in logs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleLine(
                            label = "Enable WebView Autofill (normal tabs)",
                            checked = settings.autofillEnabled,
                            onCheckedChange = { viewModel.setAutofillEnabled(it) }
                        )
                    }
                }
            }
        }
    }

    activeDialogOption?.let { option ->
        when (option) {
            AutofillSectionOption.GOOGLE_PASSWORD_MANAGER -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.VpnKey, contentDescription = null) },
                    title = { Text("Google Password Manager") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Manage saved website passwords and WebAuthn passkeys through Google Password Manager and Android Autofill. Osei Browser never reads or stores passwords in plain text.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            ToggleLine(
                                label = "Passkeys (WebAuthn) in WebView",
                                checked = settings.passkeysEnabled,
                                onCheckedChange = { viewModel.setPasskeysEnabled(it) }
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openGooglePasswordManager(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Google Password Manager")
                            }
                            OutlinedButton(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openSystemAutofillSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Choose Android Autofill provider")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }

            AutofillSectionOption.PAYMENTS -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.CreditCard, contentDescription = null) },
                    title = { Text("Payments") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Support payment method autofill and WebView Payment Request on checkout pages. Osei Browser never stores card numbers or CVV codes locally.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            ToggleLine(
                                label = "Payment Request & card autofill",
                                checked = settings.paymentAutofillEnabled,
                                onCheckedChange = { viewModel.setPaymentAutofillEnabled(it) }
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openPaymentAutofillSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Google / Payment settings")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }

            AutofillSectionOption.CONTACT_INFO -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.ContactPage, contentDescription = null) },
                    title = { Text("Contact info") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Autofill names, phone numbers, email addresses, and street addresses in web forms using HTML autocomplete attributes and your Android Autofill provider.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            ToggleLine(
                                label = "Addresses & contact autofill",
                                checked = settings.addressAutofillEnabled,
                                onCheckedChange = { viewModel.setAddressAutofillEnabled(it) }
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openContactAutofillSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Manage in Android settings")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }

            AutofillSectionOption.IDENTITY_DOCS -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                    title = { Text("Identity docs") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Osei Browser checks whether Google Wallet is installed. Digital ID availability depends on your country, device, and the organisation that issued your ID. Android Autofill Settings do not provide digital ID support. Osei Browser never creates, verifies, or stores identity documents.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openIdentityDocsSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Check Google Wallet")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }

            AutofillSectionOption.TRAVEL -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.Flight, contentDescription = null) },
                    title = { Text("Travel") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Access supported travel and vehicle autofill information via Google Wallet or your Android Autofill provider. Osei Browser never generates or saves mock travel records.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openTravelAutofillSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open travel autofill settings")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }

            AutofillSectionOption.AUTOFILL_SETTINGS -> {
                AlertDialog(
                    onDismissRequest = { activeDialogOption = null },
                    icon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null) },
                    title = { Text("Autofill settings") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = providerSummary,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Text(
                                text = "Select Google or another installed password/autofill manager in Android System Settings to autofill websites across Osei Browser.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    activeDialogOption = null
                                    handleLaunchOutcome(
                                        AutofillIntegrationManager.openSystemAutofillSettings(context)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose autofill provider")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { activeDialogOption = null }) { Text("Close") }
                    }
                )
            }
        }
    }

    unavailableInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { unavailableInfo = null },
            title = { Text(info.title) },
            text = { Text(info.message) },
            confirmButton = {
                val url = info.webFallbackUrl
                val label = info.webFallbackLabel
                if (url != null && label != null && !isIncognito) {
                    TextButton(onClick = {
                        unavailableInfo = null
                        onOpenUrl(url)
                    }) {
                        Text(label)
                    }
                } else {
                    TextButton(onClick = { unavailableInfo = null }) {
                        Text("OK")
                    }
                }
            },
            dismissButton = if (info.webFallbackUrl != null && !isIncognito) {
                {
                    TextButton(onClick = { unavailableInfo = null }) {
                        Text("Close")
                    }
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun AutofillOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToggleLine(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
