package com.osei.browser

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.osei.browser.database.BookmarkEntity
import com.osei.browser.database.OseiDatabase
import com.osei.browser.repository.BrowserRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OseiDatabaseTest {

    private lateinit var db: OseiDatabase
    private lateinit var repository: BrowserRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OseiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BrowserRepository(
            bookmarkDao = db.bookmarkDao(),
            historyDao = db.historyDao(),
            downloadDao = db.downloadDao(),
            sitePermissionDao = db.sitePermissionDao()
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun bookmarks_addEditAndDeleteWork() = runTest {
        val id = repository.addBookmark("Example", "https://example.com", "Reading")!!
        val stored = repository.observeBookmarks().first()
        assertEquals(1, stored.size)
        assertEquals("Reading", stored.first().folder)

        repository.updateBookmark(BookmarkEntity(id = id, title = "Updated", url = "https://example.com", folder = "Work"))
        assertEquals("Updated", repository.observeBookmarks().first().first().title)

        repository.removeBookmark(id)
        assertTrue(repository.observeBookmarks().first().isEmpty())
    }

    @Test
    fun history_skipsIncognitoVisitsAndSupportsSearchAndClear() = runTest {
        repository.recordVisit("Normal Site", "https://normal.example", isIncognito = false, saveHistoryEnabled = true)
        repository.recordVisit("Secret Site", "https://secret.example", isIncognito = true, saveHistoryEnabled = true)

        val all = repository.observeHistory().first()
        assertEquals(1, all.size)
        assertEquals("Normal Site", all.first().title)

        val searched = repository.observeHistory("normal").first()
        assertEquals(1, searched.size)

        repository.clearAllHistory()
        assertTrue(repository.observeHistory().first().isEmpty())
    }
}
