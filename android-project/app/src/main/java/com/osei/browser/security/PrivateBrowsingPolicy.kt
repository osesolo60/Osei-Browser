package com.osei.browser.security

/**
 * Defines honest, Android-version-aware private browsing isolation policy.
 *
 * Android WebView shares a single process-wide CookieManager and WebStorage
 * singleton per OS process. On Android 9 (API 28) and above, calling
 * WebView.setDataDirectorySuffix("osei_private") inside a dedicated ":private"
 * process gives private tabs a genuinely separate on-disk cookie, cache, and
 * storage directory. On API 24–27, separate WebView data directories are not
 * supported by Android, so exiting private tabs MUST NOT wipe global cookies
 * or WebStorage used by normal tabs.
 */
object PrivateBrowsingPolicy {

    const val PRIVATE_PROCESS_SUFFIX = ":private"
    const val PRIVATE_DATA_DIR_SUFFIX = "osei_private"

    fun isProcessIsolationSupported(sdkInt: Int): Boolean = sdkInt >= 28

    /**
     * Returns true strictly when clearing CookieManager and WebStorage cannot
     * destroy normal browsing sessions.
     */
    fun canSafelyWipeWebViewData(
        isIsolatedPrivateProcess: Boolean,
        userExplicitlyRequestedClearAll: Boolean = false
    ): Boolean {
        return isIsolatedPrivateProcess || userExplicitlyRequestedClearAll
    }

    /**
     * Returns true only when mutating process-wide CookieManager settings
     * applies to the session owned by this process.
     */
    fun canMutateGlobalCookieSettings(
        isIncognitoTab: Boolean,
        isIsolatedPrivateProcess: Boolean
    ): Boolean {
        return if (isIsolatedPrivateProcess) true else !isIncognitoTab
    }

    fun describePrivacyMode(sdkInt: Int, isIsolatedPrivateProcess: Boolean): String {
        return when {
            isIsolatedPrivateProcess && isProcessIsolationSupported(sdkInt) ->
                "This private window runs in an isolated Android process with its own separate WebView cookie and storage directory. Closing private mode wipes this window's local data without touching normal tabs. Websites, Wi-Fi networks, and your ISP may still observe your traffic."
            else ->
                "This Android version (API $sdkInt) shares a single WebView storage process. Osei Browser does not save private history, form data, or DOM storage, and preserves your normal session cookies when closing private tabs. Websites, networks, and your ISP may still observe your traffic."
        }
    }
}
