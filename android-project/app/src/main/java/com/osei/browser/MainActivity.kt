package com.osei.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.osei.browser.browser.BrowserViewModel
import com.osei.browser.browser.BrowserViewModelFactory
import com.osei.browser.domain.ThemeMode
import com.osei.browser.navigation.OseiBrowserNavGraph
import com.osei.browser.security.UrlValidator
import com.osei.browser.ui.theme.OseiBrowserTheme

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels {
        val app = application as OseiBrowserApplication
        BrowserViewModelFactory(app.container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (uiState.settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            OseiBrowserTheme(
                darkTheme = darkTheme,
                incognito = uiState.activeTab?.isIncognito == true
            ) {
                OseiBrowserNavGraph(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val dataString = intent.dataString ?: return
        if (UrlValidator.isAllowedWebUrl(dataString)) {
            viewModel.openInNewTab(dataString, isIncognito = false)
        }
    }
}
