package com.screenshotorganiser

import com.screenshotorganiser.update.AppUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun semverComparisonDetectsNewerReleases() {
        assertTrue(AppUpdater.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(AppUpdater.isNewerVersion("v1.0.0", "0.9.9"))
        assertTrue(AppUpdater.isNewerVersion("0.1.1", "0.1.0"))
        assertFalse(AppUpdater.isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(AppUpdater.isNewerVersion("v0.0.9", "0.1.0"))
        assertFalse(AppUpdater.isNewerVersion("invalid-tag", "0.1.0"))
    }
}

