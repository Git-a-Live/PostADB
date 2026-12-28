package com.gitalive.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Opens the Android Studio Logcat tool window. The window id is registered by the bundled
 * Android plugin's logcat.xml as "Logcat".
 */
object LogcatLauncher {

    const val TOOL_WINDOW_ID = "Logcat"

    /** Picks the Logcat window id from registered tool window ids. */
    fun resolveToolWindowId(ids: Collection<String>): String? =
        ids.firstOrNull { it == TOOL_WINDOW_ID }
            ?: ids.firstOrNull { it.contains("Logcat", ignoreCase = true) }

    /** Shows and activates Logcat; returns false when the tool window is unavailable. */
    fun open(project: Project): Boolean {
        val manager = ToolWindowManager.getInstance(project)
        val id = resolveToolWindowId(manager.toolWindowIds.toList()) ?: return false
        val toolWindow = manager.getToolWindow(id) ?: return false
        toolWindow.show()
        toolWindow.activate(null)
        return true
    }
}
