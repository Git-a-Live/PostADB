package com.gitalive.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Opens the Android Studio Device Explorer tool window so files can be pulled
 * from the connected device using the IDE's own file browser.
 */
object DeviceExplorerLauncher {

    /** Known Android Studio tool window ids across releases (renamed from Device File Explorer to Device Explorer). */
    private val KNOWN_TOOL_WINDOW_IDS = listOf("Device File Explorer", "Device Explorer")

    /** Picks the Device Explorer window id from registered tool window ids. */
    fun resolveToolWindowId(ids: Collection<String>): String? =
        ids.firstOrNull { it in KNOWN_TOOL_WINDOW_IDS }
            ?: ids.firstOrNull { id ->
                id.contains("Device", ignoreCase = true) && id.contains("Explorer", ignoreCase = true)
            }

    /** Shows Device Explorer; returns false when the tool window is unavailable in this IDE. */
    fun open(project: Project): Boolean {
        val manager = ToolWindowManager.getInstance(project)
        val id = resolveToolWindowId(manager.toolWindowIds.toList()) ?: return false
        val toolWindow = manager.getToolWindow(id) ?: return false
        toolWindow.show()
        toolWindow.activate(null)
        return true
    }
}
