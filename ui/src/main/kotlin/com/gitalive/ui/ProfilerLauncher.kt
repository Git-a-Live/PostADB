package com.gitalive.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Opens the Android Studio Profiler tool window. The window id is registered by the bundled
 * Android plugin's profilers.xml as "Android Profiler".
 */
object ProfilerLauncher {

    private val KNOWN_TOOL_WINDOW_IDS = listOf("Android Profiler", "Profiler")

    /** Picks the Profiler window id from registered tool window ids. */
    fun resolveToolWindowId(ids: Collection<String>): String? =
        ids.firstOrNull { it in KNOWN_TOOL_WINDOW_IDS }
            ?: ids.firstOrNull { it.contains("Profiler", ignoreCase = true) }

    /** Shows and activates Profiler; returns false when the tool window is unavailable. */
    fun open(project: Project): Boolean {
        val manager = ToolWindowManager.getInstance(project)
        val id = resolveToolWindowId(manager.toolWindowIds.toList()) ?: return false
        val toolWindow = manager.getToolWindow(id) ?: return false
        toolWindow.show()
        toolWindow.activate(null)
        return true
    }
}
