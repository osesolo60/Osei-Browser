package com.osei.browser.autofill

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager

sealed class AutofillLaunchOutcome {
    data class Launched(val targetLabel: String) : AutofillLaunchOutcome()
    data class Unavailable(
        val title: String,
        val message: String,
        val webFallbackLabel: String? = null,
        val webFallbackUrl: String? = null
    ) : AutofillLaunchOutcome()
}

/**
 * Interfaces with Android's AutofillManager and system/Google settings intents.
 * Never logs credentials, card numbers, identity records, or private user fields,
 * and checks Intent resolution before starting external activities.
 */
object AutofillIntegrationManager {

    private const val GMS_PACKAGE = "com.google.android.gms"
    private const val GOOGLE_WALLET_PACKAGE = "com.google.android.apps.walletnfcrel"
    private const val ACTION_GMS_CREDENTIAL_MANAGER =
        "com.google.android.gms.credential.manager.ACTION_OPEN_CREDENTIAL_MANAGER"
    private const val ACTION_GMS_PASSWORD_MANAGER =
        "com.google.android.gms.account.settings.ACTION_PASSWORD_MANAGER"
    private const val ACTION_ANDROID_AUTOFILL_SETTINGS =
        "android.settings.AUTOFILL_SETTINGS"

    fun inspectAutofillStatus(context: Context): AutofillProviderStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return AutofillProviderStatus(
                isSupported = false,
                hasEnabledService = false
            )
        }

        val manager = runCatching {
            context.getSystemService(AutofillManager::class.java)
        }.getOrNull() ?: return AutofillProviderStatus(
            isSupported = false,
            hasEnabledService = false
        )

        val isSupported = runCatching { manager.isAutofillSupported }.getOrDefault(false)
        val hasEnabled = runCatching { manager.hasEnabledAutofillServices() }.getOrDefault(false)

        var providerLabel: String? = null
        var providerPackage: String? = null

        if (hasEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val component = runCatching { manager.autofillServiceComponentName }.getOrNull()
            if (component != null) {
                providerPackage = component.packageName
                providerLabel = resolveComponentLabel(context.packageManager, component.packageName, component)
            }
        }

        if (hasEnabled && providerLabel.isNullOrBlank()) {
            providerLabel = if (providerPackage == GMS_PACKAGE) "Google" else providerPackage
        }

        return AutofillProviderStatus(
            isSupported = isSupported,
            hasEnabledService = hasEnabled,
            providerLabel = providerLabel,
            providerPackage = providerPackage
        )
    }

    fun openGooglePasswordManager(context: Context): AutofillLaunchOutcome {
        val candidates = buildList {
            add(
                "Google Password Manager" to Intent(ACTION_GMS_CREDENTIAL_MANAGER)
                    .setPackage(GMS_PACKAGE)
            )
            add(
                "Google Password Manager" to Intent(ACTION_GMS_PASSWORD_MANAGER)
                    .setPackage(GMS_PACKAGE)
            )
            add("Android Autofill Settings" to Intent(ACTION_ANDROID_AUTOFILL_SETTINGS))
        }

        launchFirstResolvable(context, candidates)?.let { return it }

        return AutofillLaunchOutcome.Unavailable(
            title = "Google Password Manager unavailable",
            message = "Native Google Password Manager integration is not available on this device or Android build. You can manage saved passwords securely in your browser or choose a system autofill provider.",
            webFallbackLabel = "Open passwords.google.com",
            webFallbackUrl = "https://passwords.google.com"
        )
    }

    fun openPaymentAutofillSettings(context: Context): AutofillLaunchOutcome {
        val candidates = buildList {
            context.packageManager.getLaunchIntentForPackage(GOOGLE_WALLET_PACKAGE)?.let { intent ->
                add("Google Wallet" to intent)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add("Android Autofill Settings" to Intent(ACTION_ANDROID_AUTOFILL_SETTINGS))
            }
        }

        launchFirstResolvable(context, candidates)?.let { return it }

        return AutofillLaunchOutcome.Unavailable(
            title = "Payment settings unavailable",
            message = "Google Wallet is not installed on this device. Osei Browser never stores card numbers or CVV values locally; payment autofill uses your system provider or supported WebView Payment Request apps.",
            webFallbackLabel = "Open Google Pay on the web",
            webFallbackUrl = "https://pay.google.com"
        )
    }

    fun openContactAutofillSettings(context: Context): AutofillLaunchOutcome {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add("Android Autofill Settings" to Intent(ACTION_ANDROID_AUTOFILL_SETTINGS))
            }
            add("Android Privacy Settings" to Intent(Settings.ACTION_PRIVACY_SETTINGS))
        }

        launchFirstResolvable(context, candidates)?.let { return it }

        return AutofillLaunchOutcome.Unavailable(
            title = "Contact autofill settings unavailable",
            message = "Your Android system does not expose a dedicated Autofill contact settings screen. HTML name, phone, email, and address autofill still remain active when supported by your device autofill service.",
            webFallbackLabel = "Manage Google Account info",
            webFallbackUrl = "https://myaccount.google.com/personal-info"
        )
    }

    fun openIdentityDocsSettings(context: Context): AutofillLaunchOutcome {
        // Android's general Autofill settings are not an identity-document provider.
        // Only open Google Wallet when the app is actually installed and launchable.
        val walletIntent = runCatching {
            context.packageManager.getLaunchIntentForPackage(GOOGLE_WALLET_PACKAGE)
        }.getOrNull()

        if (walletIntent != null) {
            val launched = launchFirstResolvable(
                context,
                listOf("Google Wallet" to walletIntent)
            )
            if (launched != null) return launched
        }

        return AutofillLaunchOutcome.Unavailable(
            title = "Digital ID provider not available",
            message = "No supported digital identity provider was found on this device. Google Wallet or digital ID features may also depend on your country, device, and the ID issuer. Android Autofill Settings only manage form autofill; they do not provide digital ID support. Osei Browser does not create, verify, or store identity documents."
        )
    }

    fun openTravelAutofillSettings(context: Context): AutofillLaunchOutcome {
        val candidates = buildList {
            context.packageManager.getLaunchIntentForPackage(GOOGLE_WALLET_PACKAGE)?.let { intent ->
                add("Google Wallet" to intent)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add("Android Autofill Settings" to Intent(ACTION_ANDROID_AUTOFILL_SETTINGS))
            }
        }

        launchFirstResolvable(context, candidates)?.let { return it }

        return AutofillLaunchOutcome.Unavailable(
            title = "Travel autofill unavailable",
            message = "No travel or vehicle autofill integration is installed on this device. Osei Browser does not create or store fake travel records."
        )
    }

    fun openSystemAutofillSettings(context: Context): AutofillLaunchOutcome {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add("Android Autofill Settings" to Intent(ACTION_ANDROID_AUTOFILL_SETTINGS))
            }
            add("Android Settings" to Intent(Settings.ACTION_SETTINGS))
        }

        launchFirstResolvable(context, candidates)?.let { return it }

        return AutofillLaunchOutcome.Unavailable(
            title = "Autofill settings unavailable",
            message = "Android Autofill system settings could not be opened on this device."
        )
    }

    private fun launchFirstResolvable(
        context: Context,
        candidates: List<Pair<String, Intent>>
    ): AutofillLaunchOutcome.Launched? {
        val pm = context.packageManager
        for ((label, intent) in candidates) {
            val resolved = runCatching {
                intent.resolveActivity(pm) != null
            }.getOrDefault(false)
            if (resolved) {
                val started = runCatching {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (started) {
                    return AutofillLaunchOutcome.Launched(label)
                }
            }
        }
        return null
    }

    private fun resolveComponentLabel(
        pm: PackageManager,
        packageName: String,
        component: android.content.ComponentName
    ): String? {
        val serviceLabel = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getServiceInfo(component, PackageManager.ComponentInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getServiceInfo(component, 0)
            }
            info.loadLabel(pm).toString().trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }

        if (serviceLabel != null) return serviceLabel

        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString().trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
