package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidToolWindowLaunchersTest {

    @Test
    fun resolvesLogcatWindowId() {
        assertEquals("Logcat", LogcatLauncher.resolveToolWindowId(listOf("Project", "Logcat")))
        assertEquals("Android Logcat", LogcatLauncher.resolveToolWindowId(listOf("Project", "Android Logcat")))
        assertNull(LogcatLauncher.resolveToolWindowId(listOf("Project", "Messages")))
    }

    @Test
    fun resolvesProfilerWindowId() {
        assertEquals(
            "Android Profiler",
            ProfilerLauncher.resolveToolWindowId(listOf("Project", "Android Profiler"))
        )
        assertEquals("Profiler", ProfilerLauncher.resolveToolWindowId(listOf("Project", "Profiler")))
        assertNull(ProfilerLauncher.resolveToolWindowId(listOf("Project", "Logcat")))
    }
}
