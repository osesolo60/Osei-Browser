package com.osei.browser.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.osei.browser.domain.BrowserSettings
import com.osei.browser.domain.BrowserTab
import com.osei.browser.domain.SearchEngine
import com.osei.browser.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "osei_browser_settings"
)

class BrowserPreferences(private val context: Context) {

    private object Keys {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val HOMEPAGE_URL = stringPreferencesKey("homepage_url")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DOWNLOAD_DIRECTORY = stringPreferencesKey("download_directory")
        val DESKTOP_SITE_DEFAULT = booleanPreferencesKey("desktop_site_default")
        val TEXT_ZOOM_PERCENT = intPreferencesKey("text_zoom_percent")
        val JAVASCRIPT_ENABLED = booleanPreferencesKey("javascript_enabled")
        val COOKIES_ENABLED = booleanPreferencesKey("cookies_enabled")
        val THIRD_PARTY_COOKIES = booleanPreferencesKey("third_party_cookies")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val DO_NOT_TRACK = booleanPreferencesKey("do_not_track")
        val BLOCK_TRACKERS = booleanPreferencesKey("block_trackers")
        val HTTPS_UPGRADE = booleanPreferencesKey("https_upgrade_enabled")
        val HTTPS_ONLY_WARNINGS = booleanPreferencesKey("https_only_warnings")
        val BLOCK_UNSAFE_DOWNLOADS = booleanPreferencesKey("block_unsafe_downloads")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val AUTOFILL_ENABLED = booleanPreferencesKey("autofill_enabled")
        val PASSKEYS_ENABLED = booleanPreferencesKey("passkeys_enabled")
        val PAYMENT_AUTOFILL_ENABLED = booleanPreferencesKey("payment_autofill_enabled")
        val ADDRESS_AUTOFILL_ENABLED = booleanPreferencesKey("address_autofill_enabled")
        val SAVED_TABS_JSON = stringPreferencesKey("saved_normal_tabs_json")
        val SAVED_ACTIVE_TAB_ID = stringPreferencesKey("saved_active_tab_id")
    }

    val settingsFlow: Flow<BrowserSettings> = context.browserDataStore.data.map { prefs ->
        BrowserSettings(
            searchEngine = SearchEngine.fromId(prefs[Keys.SEARCH_ENGINE] ?: SearchEngine.DUCKDUCKGO.id),
            homepageUrl = prefs[Keys.HOMEPAGE_URL] ?: BrowserTab.HOME_URL,
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.id),
            downloadDirectory = prefs[Keys.DOWNLOAD_DIRECTORY] ?: "Downloads/OseiBrowser",
            desktopSiteDefault = prefs[Keys.DESKTOP_SITE_DEFAULT] ?: false,
            textZoomPercent = (prefs[Keys.TEXT_ZOOM_PERCENT] ?: 100).coerceIn(75, 200),
            javascriptEnabled = prefs[Keys.JAVASCRIPT_ENABLED] ?: true,
            cookiesEnabled = prefs[Keys.COOKIES_ENABLED] ?: true,
            thirdPartyCookiesEnabled = prefs[Keys.THIRD_PARTY_COOKIES] ?: true,
            blockPopups = prefs[Keys.BLOCK_POPUPS] ?: true,
            doNotTrack = prefs[Keys.DO_NOT_TRACK] ?: true,
            blockTrackers = prefs[Keys.BLOCK_TRACKERS] ?: true,
            httpsUpgradeEnabled = prefs[Keys.HTTPS_UPGRADE] ?: true,
            httpsOnlyWarnings = prefs[Keys.HTTPS_ONLY_WARNINGS] ?: true,
            blockUnsafeDownloads = prefs[Keys.BLOCK_UNSAFE_DOWNLOADS] ?: true,
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            autofillEnabled = prefs[Keys.AUTOFILL_ENABLED] ?: true,
            passkeysEnabled = prefs[Keys.PASSKEYS_ENABLED] ?: true,
            paymentAutofillEnabled = prefs[Keys.PAYMENT_AUTOFILL_ENABLED] ?: true,
            addressAutofillEnabled = prefs[Keys.ADDRESS_AUTOFILL_ENABLED] ?: true
        )
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.browserDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.id }
    }

    suspend fun setHomepageUrl(url: String) {
        context.browserDataStore.edit { it[Keys.HOMEPAGE_URL] = url.ifBlank { BrowserTab.HOME_URL } }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.browserDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setDownloadDirectory(directory: String) {
        context.browserDataStore.edit { it[Keys.DOWNLOAD_DIRECTORY] = directory.ifBlank { "Downloads/OseiBrowser" } }
    }

    suspend fun setDesktopSiteDefault(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DESKTOP_SITE_DEFAULT] = enabled }
    }

    suspend fun setTextZoomPercent(percent: Int) {
        context.browserDataStore.edit { it[Keys.TEXT_ZOOM_PERCENT] = percent.coerceIn(75, 200) }
    }

    suspend fun setJavascriptEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.JAVASCRIPT_ENABLED] = enabled }
    }

    suspend fun setCookiesEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.COOKIES_ENABLED] = enabled }
    }

    suspend fun setThirdPartyCookiesEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.THIRD_PARTY_COOKIES] = enabled }
    }

    suspend fun setBlockPopups(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_POPUPS] = enabled }
    }

    suspend fun setDoNotTrack(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DO_NOT_TRACK] = enabled }
    }

    suspend fun setBlockTrackers(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_TRACKERS] = enabled }
    }

    suspend fun setHttpsUpgradeEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.HTTPS_UPGRADE] = enabled }
    }

    suspend fun setHttpsOnlyWarnings(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.HTTPS_ONLY_WARNINGS] = enabled }
    }

    suspend fun setBlockUnsafeDownloads(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_UNSAFE_DOWNLOADS] = enabled }
    }

    suspend fun setSaveHistory(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setAutofillEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AUTOFILL_ENABLED] = enabled }
    }

    suspend fun setPasskeysEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.PASSKEYS_ENABLED] = enabled }
    }

    suspend fun setPaymentAutofillEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.PAYMENT_AUTOFILL_ENABLED] = enabled }
    }

    suspend fun setAddressAutofillEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.ADDRESS_AUTOFILL_ENABLED] = enabled }
    }

    suspend fun saveNormalTabs(tabsJson: String, activeTabId: String) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.SAVED_TABS_JSON] = tabsJson
            prefs[Keys.SAVED_ACTIVE_TAB_ID] = activeTabId
        }
    }

    val savedTabsFlow: Flow<Pair<String, String>> = context.browserDataStore.data.map { prefs ->
        (prefs[Keys.SAVED_TABS_JSON] ?: "") to (prefs[Keys.SAVED_ACTIVE_TAB_ID] ?: "")
    }
}
