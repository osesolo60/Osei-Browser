package com.osei.browser.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.osei.browser.domain.SecurityState
import com.osei.browser.security.UrlValidator

/**
 * Optional Chrome Custom Tabs fallback for validated HTTP/HTTPS URLs when a user chooses
 * to open a site externally or when a site rejects embedded Android WebView.
 *
 * Security invariants:
 * - Never launches URLs with non-web schemes (javascript:, file:, content:, intent:, etc.).
 * - Never bypasses invalid SSL certificates (blocked when SecurityState.SSL_ERROR).
 * - Never loops back into Osei Browser itself when resolving external browser packages.
 */
object CustomTabsLauncher {

    fun canLaunchUrl(
        url: String?,
        securityState: SecurityState = SecurityState.SECURE_HTTPS
    ): Boolean {
        if (securityState == SecurityState.SSL_ERROR) return false
        return UrlValidator.isAllowedWebUrl(url)
    }

    fun launch(
        context: Context,
        url: String,
        toolbarColorArgb: Int,
        securityState: SecurityState = SecurityState.SECURE_HTTPS
    ): Result<Unit> {
        if (!canLaunchUrl(url, securityState)) {
            return Result.failure(
                IllegalArgumentException(
                    if (securityState == SecurityState.SSL_ERROR) {
                        "Blocked opening a page with an invalid SSL certificate."
                    } else {
                        "Only valid HTTP or HTTPS links can open in Chrome Custom Tabs."
                    }
                )
            )
        }

        val parsedUri = Uri.parse(url)
        val colorParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColorArgb)
            .build()

        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .setDefaultColorSchemeParams(colorParams)
            .build()

        val customTabPackage = runCatching {
            CustomTabsClient.getPackageName(context, null)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != context.packageName }

        val targetPackage = customTabPackage ?: findExternalBrowserPackage(context, parsedUri)
        if (targetPackage == null) {
            return Result.failure(
                IllegalStateException(
                    "No compatible Chrome Custom Tabs browser (such as Chrome) is installed on this device."
                )
            )
        }

        customTabsIntent.intent.setPackage(targetPackage)
        return runCatching {
            customTabsIntent.launchUrl(context, parsedUri)
        }
    }

    private fun findExternalBrowserPackage(context: Context, uri: Uri): String? {
        val viewIntent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                viewIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }

        return resolved
            .asSequence()
            .mapNotNull { it.activityInfo?.packageName }
            .firstOrNull { pkg -> pkg.isNotBlank() && pkg != context.packageName }
    }
}
