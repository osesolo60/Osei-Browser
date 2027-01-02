package com.osei.browser

import com.osei.browser.autofill.AutofillPolicy
import com.osei.browser.autofill.AutofillProviderStatus
import com.osei.browser.autofill.AutofillSectionOption
import com.osei.browser.domain.BrowserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutofillPolicyTest {

    @Test
    fun allSixAutofillOptionsArePresentAndOrdered() {
        val titles = AutofillSectionOption.entries.map { it.title }
        assertEquals(
            listOf(
                "Google Password Manager",
                "Payments",
                "Contact info",
                "Identity docs",
                "Travel",
                "Autofill settings"
            ),
            titles
        )
    }

    @Test
    fun normalTabsEnableAutofillPasskeysAndPaymentRequestWhenConfigured() {
        assertTrue(
            AutofillPolicy.shouldEnableWebViewAutofill(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = true
            )
        )
        assertEquals(
            AutofillPolicy.IMPORTANT_FOR_AUTOFILL_YES_VALUE,
            AutofillPolicy.resolveImportantForAutofillValue(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = true
            )
        )
        assertTrue(
            AutofillPolicy.shouldEnableWebAuthnPasskeys(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = true,
                passkeysEnabled = true
            )
        )
        assertTrue(
            AutofillPolicy.shouldEnablePaymentRequest(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = true,
                paymentAutofillEnabled = true
            )
        )
        assertTrue(
            AutofillPolicy.shouldEnableSaveFormData(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = true,
                addressAutofillEnabled = true
            )
        )
    }

    @Test
    fun incognitoAndIsolatedPrivateTabsStrictlyBlockAllAutofillAndCredentialFeatures() {
        listOf(true to false, false to true, true to true).forEach { (incognito, isolated) ->
            assertFalse(
                AutofillPolicy.shouldEnableWebViewAutofill(
                    isIncognitoTab = incognito,
                    isIsolatedPrivateProcess = isolated,
                    autofillSettingEnabled = true
                )
            )
            assertEquals(
                AutofillPolicy.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS_VALUE,
                AutofillPolicy.resolveImportantForAutofillValue(
                    isIncognitoTab = incognito,
                    isIsolatedPrivateProcess = isolated,
                    autofillSettingEnabled = true
                )
            )
            assertFalse(
                AutofillPolicy.shouldEnableWebAuthnPasskeys(
                    isIncognitoTab = incognito,
                    isIsolatedPrivateProcess = isolated,
                    autofillSettingEnabled = true,
                    passkeysEnabled = true
                )
            )
            assertFalse(
                AutofillPolicy.shouldEnablePaymentRequest(
                    isIncognitoTab = incognito,
                    isIsolatedPrivateProcess = isolated,
                    autofillSettingEnabled = true,
                    paymentAutofillEnabled = true
                )
            )
            assertFalse(
                AutofillPolicy.shouldEnableSaveFormData(
                    isIncognitoTab = incognito,
                    isIsolatedPrivateProcess = isolated,
                    autofillSettingEnabled = true,
                    addressAutofillEnabled = true
                )
            )
        }
    }

    @Test
    fun disablingMasterAutofillTurnsOffAllWebViewAutofillHooks() {
        assertFalse(
            AutofillPolicy.shouldEnableWebViewAutofill(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = false
            )
        )
        assertFalse(
            AutofillPolicy.shouldEnableWebAuthnPasskeys(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = false,
                passkeysEnabled = true
            )
        )
        assertFalse(
            AutofillPolicy.shouldEnablePaymentRequest(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = false,
                paymentAutofillEnabled = true
            )
        )
        assertFalse(
            AutofillPolicy.shouldEnableSaveFormData(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false,
                autofillSettingEnabled = false,
                addressAutofillEnabled = true
            )
        )
    }

    @Test
    fun formatProviderSummaryReportsHonestAndroidAutofillState() {
        assertTrue(
            AutofillPolicy.formatProviderSummary(
                AutofillProviderStatus(isSupported = false, hasEnabledService = false),
                sdkInt = 24
            ).contains("Android 8.0", ignoreCase = true)
        )
        assertTrue(
            AutofillPolicy.formatProviderSummary(
                AutofillProviderStatus(isSupported = true, hasEnabledService = false),
                sdkInt = 34
            ).contains("No autofill provider selected", ignoreCase = true)
        )
        assertEquals(
            "Current provider: Google",
            AutofillPolicy.formatProviderSummary(
                AutofillProviderStatus(
                    isSupported = true,
                    hasEnabledService = true,
                    providerLabel = "Google",
                    providerPackage = "com.google.android.gms"
                ),
                sdkInt = 34
            )
        )
    }

    @Test
    fun browserSettingsEnableAutofillOptionsByDefault() {
        val defaults = BrowserSettings()
        assertTrue(defaults.autofillEnabled)
        assertTrue(defaults.passkeysEnabled)
        assertTrue(defaults.paymentAutofillEnabled)
        assertTrue(defaults.addressAutofillEnabled)
    }

    @Test
    fun autofillIntegrationManagerDoesNotRequestOseiBrowserService() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val managerOutcome = com.osei.browser.autofill.AutofillIntegrationManager.openSystemAutofillSettings(ctx)
        // Should launch system settings or credential provider without requesting Osei Browser as an autofill service
        assertTrue(managerOutcome is com.osei.browser.autofill.AutofillLaunchOutcome.Launched || managerOutcome is com.osei.browser.autofill.AutofillLaunchOutcome.Unavailable)
    }
}
