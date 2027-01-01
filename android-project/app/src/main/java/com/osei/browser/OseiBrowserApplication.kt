package com.osei.browser

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.webkit.WebView
import com.osei.browser.data.AppContainer
import com.osei.browser.security.PrivateBrowsingPolicy
import java.io.File

class OseiBrowserApplication : Application() {

    lateinit var container: AppContainer
        private set

    var isPrivateProcess: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()

        val processName = resolveCurrentProcessName()
        isPrivateProcess = processName.endsWith(PrivateBrowsingPolicy.PRIVATE_PROCESS_SUFFIX)

        // MUST execute before any WebView or CookieManager instance is created in this process.
        if (
            isPrivateProcess &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            PrivateBrowsingPolicy.isProcessIsolationSupported(Build.VERSION.SDK_INT)
        ) {
            WebView.setDataDirectorySuffix(PrivateBrowsingPolicy.PRIVATE_DATA_DIR_SUFFIX)
        }

        container = AppContainer(this, isIsolatedPrivateProcess = isPrivateProcess)

        if (!isPrivateProcess) {
            createDownloadNotificationChannel()
        }
    }

    private fun resolveCurrentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        return try {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n')
        } catch (_: Exception) {
            packageName
        }
    }

    private fun createDownloadNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                DOWNLOAD_CHANNEL_ID,
                getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.download_channel_description)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val DOWNLOAD_CHANNEL_ID = "osei_downloads"
    }
}
