package com.osei.browser.repository

import com.osei.browser.database.BookmarkDao
import com.osei.browser.database.BookmarkEntity
import com.osei.browser.database.DownloadDao
import com.osei.browser.database.DownloadEntity
import com.osei.browser.database.HistoryDao
import com.osei.browser.database.HistoryEntity
import com.osei.browser.database.SitePermissionDao
import com.osei.browser.database.SitePermissionEntity
import com.osei.browser.domain.SitePermissionType
import com.osei.browser.security.UrlValidator
import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val downloadDao: DownloadDao,
    private val sitePermissionDao: SitePermissionDao
) {
    fun observeBookmarks(): Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    fun observeBookmarkFolders(): Flow<List<String>> = bookmarkDao.observeFolders()

    fun observeHistory(query: String = ""): Flow<List<HistoryEntity>> =
        if (query.isBlank()) historyDao.observeRecent() else historyDao.search(query.trim())

    fun observeDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    fun observeSitePermissions(): Flow<List<SitePermissionEntity>> = sitePermissionDao.observeAll()

    suspend fun addBookmark(title: String, url: String, folder: String = "General"): Long? {
        if (!UrlValidator.isAllowedWebUrl(url)) return null
        val safeTitle = title.trim().ifBlank { UrlValidator.extractHost(url).ifBlank { url } }
        val safeFolder = folder.trim().ifBlank { "General" }
        return bookmarkDao.insert(BookmarkEntity(title = safeTitle, url = url, folder = safeFolder))
    }

    suspend fun updateBookmark(bookmark: BookmarkEntity) {
        if (!UrlValidator.isAllowedWebUrl(bookmark.url)) return
        bookmarkDao.update(
            bookmark.copy(
                title = bookmark.title.trim().ifBlank { bookmark.url },
                folder = bookmark.folder.trim().ifBlank { "General" }
            )
        )
    }

    suspend fun removeBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun isBookmarked(url: String): Boolean = bookmarkDao.findByUrl(url) != null

    /**
     * Records a visited page ONLY when not in incognito mode and history saving is enabled.
     */
    suspend fun recordVisit(
        title: String,
        url: String,
        isIncognito: Boolean,
        saveHistoryEnabled: Boolean
    ) {
        if (isIncognito || !saveHistoryEnabled) return
        if (!UrlValidator.isAllowedWebUrl(url)) return
        val safeTitle = title.trim().ifBlank { UrlValidator.extractHost(url).ifBlank { url } }
        historyDao.insert(HistoryEntity(title = safeTitle, url = url))
    }

    suspend fun deleteHistoryItem(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clearAllHistory() {
        historyDao.clearAll()
    }

    suspend fun insertDownload(entry: DownloadEntity): Long = downloadDao.insert(entry)

    suspend fun updateDownload(entry: DownloadEntity) = downloadDao.update(entry)

    suspend fun findDownloadBySystemId(systemId: Long): DownloadEntity? =
        downloadDao.findBySystemId(systemId)

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)

    suspend fun clearDownloads() = downloadDao.clearAll()

    suspend fun getSitePermission(host: String, type: SitePermissionType): Boolean? {
        return sitePermissionDao.find(host.lowercase(), type.name)?.allowed
    }

    suspend fun setSitePermission(host: String, type: SitePermissionType, allowed: Boolean) {
        val normalizedHost = host.trim().lowercase()
        if (normalizedHost.isBlank()) return
        val existing = sitePermissionDao.find(normalizedHost, type.name)
        val entity = existing?.copy(allowed = allowed, updatedAt = System.currentTimeMillis())
            ?: SitePermissionEntity(host = normalizedHost, permissionType = type.name, allowed = allowed)
        sitePermissionDao.upsert(entity)
    }

    suspend fun deleteSitePermission(id: Long) = sitePermissionDao.deleteById(id)

    suspend fun clearSitePermissions() = sitePermissionDao.clearAll()
}
