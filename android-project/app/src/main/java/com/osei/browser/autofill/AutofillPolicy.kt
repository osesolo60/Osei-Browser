package com.osei.browser.autofill

enum class AutofillSectionOption(
    val id: String,
    val title: String
) {
    GOOGLE_PASSWORD_MANAGER("google_password_manager", "Google Password Manager"),
    PAYMENTS("payments", "Payments"),
    CONTACT_INFO("contact_info", "Contact info"),
    IDENTITY_DOCS("identity_docs", "Identity docs"),
    TRAVEL("travel", "Travel"),
    AUTOFILL_SETTINGS("autofill_settings", "Autofill settings");

    companion object {
        fun fromId(id: String?): AutofillSectionOption? =
            entries.firstOrNull { it.id == id }
    }
}

data class AutofillProviderStatus(
    val isSupported: Boolean,
    val hasEnabledService: Boolean,
    val providerLabel: String? = null,
    val providerPackage: String? = null
)

/**
 * Pure-Kotlin security and privacy policy for WebView Autofill, Passkeys (WebAuthn),
 * and PaymentRequest integration.
 *
 * Security guarantees:
 * - Private / incognito tabs NEVER participate in Android Autofill, WebAuthn, PaymentRequest,
 *   or legacy WebSettings.saveFormData so browsing credentials and form inputs do not leak.
 * - Osei Browser never stores passwords, card numbers, CVVs, identity documents, or travel records
 *   in plain text or local databases; it delegates autofill strictly to Android's Autofill
 *   Framework and the user's chosen system/Google provider.
 */
object AutofillPolicy {

    const val ANDROID_AUTOFILL_MIN_SDK = 26

    // Mirrors android.view.View.IMPORTANT_FOR_AUTOFILL_YES / IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    const val IMPORTANT_FOR_AUTOFILL_YES_VALUE = 1
    const val IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS_VALUE = 8

    fun shouldEnableWebViewAutofill(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean,
        autofillSettingEnabled: Boolean
    ): Boolean = !isIncognitoTab && !isIsolatedPrivateProcess && autofillSettingEnabled

    fun resolveImportantForAutofillValue(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean,
        autofillSettingEnabled: Boolean
    ): Int {
        return if (shouldEnableWebViewAutofill(
                isIncognitoTab = isIncognitoTab,
                isIsolatedPrivateProcess = isIsolatedPrivateProcess,
                autofillSettingEnabled = autofillSettingEnabled
            )
        ) {
            IMPORTANT_FOR_AUTOFILL_YES_VALUE
        } else {
            IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS_VALUE
        }
    }

    fun shouldEnableWebAuthnPasskeys(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean,
        autofillSettingEnabled: Boolean,
        passkeysEnabled: Boolean
    ): Boolean = shouldEnableWebViewAutofill(
        isIncognitoTab = isIncognitoTab,
        isIsolatedPrivateProcess = isIsolatedPrivateProcess,
        autofillSettingEnabled = autofillSettingEnabled
    ) && passkeysEnabled

    fun shouldEnablePaymentRequest(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean,
        autofillSettingEnabled: Boolean,
        paymentAutofillEnabled: Boolean
    ): Boolean = shouldEnableWebViewAutofill(
        isIncognitoTab = isIncognitoTab,
        isIsolatedPrivateProcess = isIsolatedPrivateProcess,
        autofillSettingEnabled = autofillSettingEnabled
    ) && paymentAutofillEnabled

    fun shouldEnableSaveFormData(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean,
        autofillSettingEnabled: Boolean,
        addressAutofillEnabled: Boolean
    ): Boolean = shouldEnableWebViewAutofill(
        isIncognitoTab = isIncognitoTab,
        isIsolatedPrivateProcess = isIsolatedPrivateProcess,
        autofillSettingEnabled = autofillSettingEnabled
    ) && addressAutofillEnabled

    fun formatProviderSummary(status: AutofillProviderStatus, sdkInt: Int): String {
        return when {
            sdkInt < ANDROID_AUTOFILL_MIN_SDK || !status.isSupported ->
                "System Autofill requires Android 8.0 (API 26) or higher"
            !status.hasEnabledService ->
                "No autofill provider selected · Tap to choose"
            !status.providerLabel.isNullOrBlank() ->
                "Current provider: ${status.providerLabel}"
            else ->
                "Android Autofill service active"
        }
    }
}
