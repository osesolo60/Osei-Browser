package com.osei.browser

import com.osei.browser.security.PrivateBrowsingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateBrowsingPolicyTest {

    @Test
    fun processIsolationRequiresApi28OrHigher() {
        assertFalse(PrivateBrowsingPolicy.isProcessIsolationSupported(24))
        assertFalse(PrivateBrowsingPolicy.isProcessIsolationSupported(27))
        assertTrue(PrivateBrowsingPolicy.isProcessIsolationSupported(28))
        assertTrue(PrivateBrowsingPolicy.isProcessIsolationSupported(35))
    }

    @Test
    fun neverWipesWebViewDataInMainProcessWithoutExplicitUserAction() {
        assertFalse(
            PrivateBrowsingPolicy.canSafelyWipeWebViewData(
                isIsolatedPrivateProcess = false,
                userExplicitlyRequestedClearAll = false
            )
        )
        assertTrue(
            PrivateBrowsingPolicy.canSafelyWipeWebViewData(
                isIsolatedPrivateProcess = false,
                userExplicitlyRequestedClearAll = true
            )
        )
        assertTrue(
            PrivateBrowsingPolicy.canSafelyWipeWebViewData(
                isIsolatedPrivateProcess = true,
                userExplicitlyRequestedClearAll = false
            )
        )
    }

    @Test
    fun neverMutatesGlobalCookieSettingsForMainProcessPrivateTabs() {
        assertTrue(
            PrivateBrowsingPolicy.canMutateGlobalCookieSettings(
                isIncognitoTab = false,
                isIsolatedPrivateProcess = false
            )
        )
        assertFalse(
            PrivateBrowsingPolicy.canMutateGlobalCookieSettings(
                isIncognitoTab = true,
                isIsolatedPrivateProcess = false
            )
        )
        assertTrue(
            PrivateBrowsingPolicy.canMutateGlobalCookieSettings(
                isIncognitoTab = true,
                isIsolatedPrivateProcess = true
            )
        )
    }

    @Test
    fun describePrivacyModeIsHonestAboutIsolation() {
        val isolated = PrivateBrowsingPolicy.describePrivacyMode(
            sdkInt = 35,
            isIsolatedPrivateProcess = true
        )
        assertTrue(isolated.contains("isolated", ignoreCase = true))
        assertTrue(isolated.contains("ISP", ignoreCase = true))

        val legacy = PrivateBrowsingPolicy.describePrivacyMode(
            sdkInt = 26,
            isIsolatedPrivateProcess = false
        )
        assertTrue(legacy.contains("shares a single WebView storage process", ignoreCase = true))
        assertTrue(legacy.contains("preserves your normal session cookies", ignoreCase = true))
    }
}
