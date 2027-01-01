package com.osei.browser.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import com.osei.browser.database.DownloadEntity
import com.osei.browser.domain.DownloadStatus
import com.osei.browser.repository.BrowserRepository
import com.osei.browser.security.SecurityManager
import com.osei.browser.security.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OseiDownloadManager(
    private val context: Context,
    private val repository: BrowserRepository
) {
    private val systemManager: DownloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null

    private val completeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id > 0L) {
                scope.launch { syncSingleDownload(id) }
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            completeReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun enqueueDownload(
        url: String,
        filename: String,
        mimeType: String?,
        subDirectory: String = "OseiBrowser",
        blockUnsafe: Boolean = true
    ): Result<Long> {
        if (!UrlValidator.isAllowedWebUrl(url)) {
            return Result.failure(IllegalArgumentException("Unsupported or unsafe download URL."))
        }

        val assessment = SecurityManager.assessDownload(url, null, mimeType)
        val safeName = SecurityManager.sanitizeFilename(filename.ifBlank { assessment.sanitizedFilename })

        if (blockUnsafe && assessment.isRisky && !UrlValidator.isHttpsUrl(url)) {
            scope.launch {
                repository.insertDownload(
                    DownloadEntity(
                        filename = safeName,
                        url = url,
                        mimeType = mimeType,
                        status = DownloadStatus.BLOCKED_UNSAFE.name,
                        errorReason = assessment.reason
                    )
                )
            }
            return Result.failure(SecurityException(assessment.reason ?: "Blocked unsafe download."))
        }

        return try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(safeName)
                setDescription("Downloading with Osei Browser")
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                val cleanSubDir = SecurityManager.sanitizeSubDirectory(subDirectory)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "$cleanSubDir/$safeName")
            }

            val systemId = systemManager.enqueue(request)
            scope.launch {
                repository.insertDownload(
                    DownloadEntity(
                        systemDownloadId = systemId,
                        filename = safeName,
                        url = url,
                        mimeType = mimeType,
                        status = DownloadStatus.RUNNING.name
                    )
                )
                startProgressPolling()
            }
            Result.success(systemId)
        } catch (e: Exception) {
            scope.launch {
                repository.insertDownload(
                    DownloadEntity(
                        filename = safeName,
                        url = url,
                        mimeType = mimeType,
                        status = DownloadStatus.FAILED.name,
                        errorReason = e.localizedMessage ?: "Download could not be started."
                    )
                )
            }
            Result.failure(e)
        }
    }

    fun openDownloadedFile(entry: DownloadEntity): Result<Unit> {
        val uriString = entry.localUri ?: return Result.failure(
            IllegalStateException("File location is unavailable.")
        )
        val uri = Uri.parse(uriString)
        val scheme = uri.scheme?.lowercase()
        // Never allow downloaded-file ACTION_VIEW to redirect into an external web browser.
        if (scheme != "content" && scheme != "file") {
            return Result.failure(IllegalStateException("Unsupported local file link."))
        }
        val safeMime = entry.mimeType?.takeIf { it.isNotBlank() && !it.contains('\n') } ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, safeMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            Result.success(Unit)
        } catch (_: ActivityNotFoundException) {
            Result.failure(IllegalStateException("No installed app can open this file type."))
        }
    }

    suspend fun syncSingleDownload(systemId: Long) {
        val entity = repository.findDownloadBySystemId(systemId) ?: return
        val query = DownloadManager.Query().setFilterById(systemId)
        systemManager.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return
            val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedCol = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            val reasonCol = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

            val rawStatus = if (statusCol >= 0) cursor.getInt(statusCol) else DownloadManager.STATUS_FAILED
            val downloaded = if (downloadedCol >= 0) cursor.getLong(downloadedCol) else 0L
            val total = if (totalCol >= 0) cursor.getLong(totalCol) else -1L
            val localUri = if (uriCol >= 0) cursor.getString(uriCol) else null
            val reason = if (reasonCol >= 0) cursor.getInt(reasonCol) else 0

            val mappedStatus = when (rawStatus) {
                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                else -> DownloadStatus.FAILED
            }

            val contentUri = if (mappedStatus == DownloadStatus.COMPLETED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                systemManager.getUriForDownloadedFile(systemId)?.toString() ?: localUri
            } else {
                localUri
            }

            repository.updateDownload(
                entity.copy(
                    status = mappedStatus.name,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    localUri = contentUri,
                    errorReason = if (mappedStatus == DownloadStatus.FAILED) "Download error code $reason" else null
                )
            )
        }
    }

    private fun startProgressPolling() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                var hasActive = false
                val query = DownloadManager.Query().setFilterByStatus(
                    DownloadManager.STATUS_PENDING or
                        DownloadManager.STATUS_RUNNING or
                        DownloadManager.STATUS_PAUSED
                )
                systemManager.query(query)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                    while (cursor.moveToNext()) {
                        hasActive = true
                        if (idCol >= 0) {
                            syncSingleDownload(cursor.getLong(idCol))
                        }
                    }
                }
                if (!hasActive) break
                delay(1000L)
            }
        }
    }

    fun release() {
        pollJob?.cancel()
        try {
            context.unregisterReceiver(completeReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered
        }
    }
}
