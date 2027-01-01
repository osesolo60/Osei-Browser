package com.osei.browser.data

import android.content.Context
import com.osei.browser.browser.BrowserTabManager
import com.osei.browser.database.OseiDatabase
import com.osei.browser.downloads.OseiDownloadManager
import com.osei.browser.repository.BrowserRepository

class AppContainer(
    context: Context,
    val isIsolatedPrivateProcess: Boolean = false
) {
    val database: OseiDatabase = OseiDatabase.getInstance(context)
    val preferences: BrowserPreferences = BrowserPreferences(context)
    val repository: BrowserRepository = BrowserRepository(
        bookmarkDao = database.bookmarkDao(),
        historyDao = database.historyDao(),
        downloadDao = database.downloadDao(),
        sitePermissionDao = database.sitePermissionDao()
    )
    val tabManager: BrowserTabManager = BrowserTabManager()
    val downloadManager: OseiDownloadManager = OseiDownloadManager(
        context = context.applicationContext,
        repository = repository
    )
}
