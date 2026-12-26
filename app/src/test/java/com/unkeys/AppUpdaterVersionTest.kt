package com.unkeys

import com.unkeys.data.AppUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterVersionTest {
    @Test
    fun comparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdater.isNewerVersion("1.1.0", "1.0.2"))
        assertTrue(AppUpdater.isNewerVersion("1.0.10", "1.0.2"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.2", "1.0.2"))
        assertFalse(AppUpdater.isNewerVersion("1.0.1", "1.0.2"))
        assertTrue(AppUpdater.isNewerVersion("1.1.0", "1.1.0-dev"))
        assertFalse(AppUpdater.isNewerVersion("1.1.0-beta", "1.1.0"))
    }
}
