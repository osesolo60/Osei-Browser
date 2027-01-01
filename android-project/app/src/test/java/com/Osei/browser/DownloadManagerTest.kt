package com.Osei.browser

import com.Osei.browser.domain.DownloadStatus
import com.Osei.browser.security.SecurityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadManagerTest {

    @Test
    fun downloadStatuses_includeSafetyAndFailureStates() {
        val values = DownloadStatus.entries.map { it.name }.toSet()
        assertTrue("RUNNING" in values)
        assertTrue("COMPLETED" in values)
        assertTrue("FAILED" in values)
        assertTrue("BLOCKED_UNSAFE" in values)
    }

    @Test
    fun executableDownload_receivesSafeFilenameAndWarning() {
        val result = SecurityManager.assessDownload(
            url = "https://example.org/files/installer.exe",
            contentDisposition = null,
            mimeType = "application/x-msdownload"
        )
        assertEquals("installer.exe", result.sanitizedFilename)
        assertTrue(result.isRisky)
    }
}
