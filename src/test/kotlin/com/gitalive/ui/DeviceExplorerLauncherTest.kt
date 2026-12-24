package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceExplorerLauncherTest {

    @Test
    fun resolvesKnownToolWindowIds() {
        assertEquals(
            "Device File Explorer",
            DeviceExplorerLauncher.resolveToolWindowId(listOf("Project", "Device File Explorer"))
        )
        assertEquals(
            "Device Explorer",
            DeviceExplorerLauncher.resolveToolWindowId(listOf("Project", "Device Explorer"))
        )
    }

    @Test
    fun fallsBackToMatchingIdWhenRenamed() {
        assertEquals(
            "Android Device Explorer",
            DeviceExplorerLauncher.resolveToolWindowId(listOf("Project", "Android Device Explorer"))
        )
        assertNull(DeviceExplorerLauncher.resolveToolWindowId(listOf("Project", "Logcat")))
    }
}
