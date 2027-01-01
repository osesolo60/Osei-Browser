package com.osei.browser

import com.osei.browser.security.SecurityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityManagerTest {

    @Test
    fun sanitizeFilename_removesPathTraversalAndControlChars() {
        assertEquals("report.pdf", SecurityManager.sanitizeFilename("../../etc/report.pdf"))
        assertEquals("setup.apk", SecurityManager.sanitizeFilename("C:\\temp\\setup.apk"))
        assertEquals("download.bin", SecurityManager.sanitizeFilename("   "))
    }

    @Test
    fun assessDownload_flagsApkAndExecutableFiles() {
        val apk = SecurityManager.assessDownload(
            url = "https://example.com/app.apk",
            contentDisposition = "attachment; filename=\"app.apk\"",
            mimeType = "application/vnd.android.package-archive"
        )
        assertTrue(apk.isRisky)
        assertTrue(apk.reason.orEmpty().contains("Android app installer"))

        val pdf = SecurityManager.assessDownload(
            url = "https://example.com/guide.pdf",
            contentDisposition = "attachment; filename=\"guide.pdf\"",
            mimeType = "application/pdf"
        )
        assertFalse(pdf.isRisky)
    }

    @Test
    fun assessDownload_flagsUnencryptedHttp() {
        val httpFile = SecurityManager.assessDownload(
            url = "http://example.com/notes.txt",
            contentDisposition = null,
            mimeType = "text/plain"
        )
        assertTrue(httpFile.isRisky)
    }

    @Test
    fun isSafeExternalScheme_allowsOnlyStandardSchemes() {
        assertTrue(SecurityManager.isSafeExternalScheme("mailto"))
        assertTrue(SecurityManager.isSafeExternalScheme("tel"))
        assertFalse(SecurityManager.isSafeExternalScheme("javascript"))
        assertFalse(SecurityManager.isSafeExternalScheme("file"))
    }

    @Test
    fun sanitizeSubDirectory_blocksTraversalAndInvalidSegments() {
        assertEquals("evil", SecurityManager.sanitizeSubDirectory("../../evil"))
        assertEquals("Osei", SecurityManager.sanitizeSubDirectory("Downloads/Osei/../../.."))
        assertEquals("OseiBrowser", SecurityManager.sanitizeSubDirectory("../../.."))
        assertEquals("OseiBrowser", SecurityManager.sanitizeSubDirectory("   "))
        assertEquals("temp/a", SecurityManager.sanitizeSubDirectory("..\\temp\\a"))
    }
}
