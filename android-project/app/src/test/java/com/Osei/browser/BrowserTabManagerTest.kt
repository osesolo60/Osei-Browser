package com.Osei.browser

import com.Osei.browser.browser.BrowserTabManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTabManagerTest {

    @Test
    fun openSwitchAndCloseTabs_tracksCountsAndActiveSelection() {
        val manager = BrowserTabManager()
        assertEquals(1, manager.state.value.totalCount)

        val second = manager.openTab(url = "https://example.com", title = "Example")
        assertEquals(2, manager.state.value.totalCount)
        assertEquals(second.id, manager.state.value.activeTabId)

        val firstId = manager.state.value.tabs.first().id
        manager.selectTab(firstId)
        assertEquals(firstId, manager.state.value.activeTabId)

        manager.closeTab(second.id)
        assertEquals(1, manager.state.value.totalCount)
    }

    @Test
    fun closingLastIncognitoTab_triggersSessionWipeCallback() {
        var sessionCleared = false
        val manager = BrowserTabManager(onIncognitoSessionEnded = { sessionCleared = true })

        val p1 = manager.openTab(url = "https://private.example", isIncognito = true)
        val p2 = manager.openTab(url = "https://private2.example", isIncognito = true)

        assertFalse(manager.closeTab(p1.id))
        assertFalse(sessionCleared)

        assertTrue(manager.closeTab(p2.id))
        assertTrue(sessionCleared)
    }

    @Test
    fun closeAllIncognito_preservesNormalTabs() {
        val manager = BrowserTabManager()
        manager.openTab(url = "https://normal.example", isIncognito = false)
        manager.openTab(url = "https://incognito.example", isIncognito = true)

        manager.closeAllTabs(incognitoOnly = true)
        assertEquals(0, manager.state.value.incognitoTabs.size)
        assertEquals(2, manager.state.value.normalTabs.size)
    }
}
