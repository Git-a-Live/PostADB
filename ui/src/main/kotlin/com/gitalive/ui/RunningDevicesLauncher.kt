package com.gitalive.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Opens the Android Studio Running Devices tool window (embedded emulators and mirrored
 * physical devices). The window id is registered by the bundled Android plugin's
 * streaming.xml as "Running Devices".
 */
object RunningDevicesLauncher {

    const val TOOL_WINDOW_ID = "Running Devices"

    /** Shows and activates Running Devices; returns false when the tool window is unavailable. */
    fun open(project: Project): Boolean {
        val manager = ToolWindowManager.getInstance(project)
        val toolWindow = manager.getToolWindow(TOOL_WINDOW_ID) ?: return false
        toolWindow.show()
        toolWindow.activate(null)
        return true
    }
}
