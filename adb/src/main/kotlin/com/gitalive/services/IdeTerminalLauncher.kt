package com.gitalive.services

import com.intellij.openapi.project.Project
import com.intellij.terminal.ui.TerminalWidget
import org.jetbrains.plugins.terminal.TerminalToolWindowManager

class IdeTerminalLauncher(private val project: Project) : TerminalLauncher {

    override suspend fun resolveAdbPath(): String? = AndroidSdkLocator.cachedAdbPath(project.basePath)

    override fun executeInNewTab(title: String, command: String) {
        val widget: TerminalWidget = TerminalToolWindowManager.getInstance(project)
            .createShellWidget(null, title, true, false)
        widget.sendCommandToExecute(command)
    }
}
