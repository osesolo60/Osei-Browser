package com.Osei.browser.data

import android.content.Context
import com.Osei.browser.browser.BrowserTabManager
import com.Osei.browser.database.OseiDatabase
import com.Osei.browser.downloads.OseiDownloadManager
import com.Osei.browser.repository.BrowserRepository

class AppContainer(context: Context) {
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
