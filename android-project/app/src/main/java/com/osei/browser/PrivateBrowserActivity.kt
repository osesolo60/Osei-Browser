package com.osei.browser

import android.os.Bundle
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.browser.BrowserViewModelFactory
import com.osei.browser.navigation.OseiBrowserNavGraph
import com.osei.browser.security.PrivateBrowsingPolicy
import com.osei.browser.ui.theme.OseiBrowserTheme
import java.io.File

/**
 * Process-isolated private browsing activity (android:process=":private").
 * On Android 9 (API 28+), this process uses its own WebView data directory suffix
 * ("osei_private"), guaranteeing that private cookies and WebStorage never leak
 * into or destroy the user's normal browsing session.
 */
class PrivateBrowserActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels {
        val app = application as OseiBrowserApplication
        BrowserViewModelFactory(app.container, privateProcessMode = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent OS screenshots and recent-apps previews of private tabs.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            OseiBrowserTheme(
                darkTheme = true,
                incognito = true
            ) {
                OseiBrowserNavGraph(
                    viewModel = viewModel,
                    onExitPrivateWindow = {
                        wipeIsolatedPrivateData()
                        finishAndRemoveTask()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            wipeIsolatedPrivateData()
        }
        super.onDestroy()
    }

    private fun wipeIsolatedPrivateData() {
        val app = application as OseiBrowserApplication
        if (!PrivateBrowsingPolicy.canSafelyWipeWebViewData(isIsolatedPrivateProcess = app.isPrivateProcess)) {
            return
        }
        runCatching {
            WebStorage.getInstance().deleteAllData()
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            val privateDir = File(dataDir, "app_webview_${PrivateBrowsingPolicy.PRIVATE_DATA_DIR_SUFFIX}")
            if (privateDir.exists()) {
                privateDir.deleteRecursively()
            }
        }
    }
}
