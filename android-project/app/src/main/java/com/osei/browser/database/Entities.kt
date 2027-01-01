package com.osei.browser.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.osei.browser.domain.DownloadStatus
import com.osei.browser.domain.SitePermissionType

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val folder: String = "General",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "history",
    indices = [Index(value = ["visitedAt"])]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "downloads",
    indices = [Index(value = ["systemDownloadId"])]
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val systemDownloadId: Long = -1L,
    val filename: String,
    val url: String,
    val mimeType: String? = null,
    val localUri: String? = null,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = DownloadStatus.PENDING.name,
    val errorReason: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "site_permissions",
    indices = [Index(value = ["host", "permissionType"], unique = true)]
)
data class SitePermissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val host: String,
    val permissionType: String = SitePermissionType.LOCATION.name,
    val allowed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
