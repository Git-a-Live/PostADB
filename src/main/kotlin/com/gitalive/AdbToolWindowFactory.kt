package com.gitalive

import com.gitalive.ui.AdbToolPanel
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.JComponent

private const val TOOL_WINDOW_ID = "ADBToolsWithGUI"
private val LOG = logger<AdbToolWindowFactory>()
private const val FALLBACK_PADDING = 16

class AdbToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) =
        buildContent(project, toolWindow)
}

/** Rebuilds open tool windows so localized labels reflect the newly selected language. */
fun refreshToolWindow() {
    ApplicationManager.getApplication().invokeLater {
        val projects = try {
            ProjectManager.getInstance().openProjects
        } catch (t: Throwable) {
            LOG.warn("ADBToolsWithGUI tool window refresh skipped: project manager unavailable", t)
            return@invokeLater
        }
        projects.forEach { project ->
            try {
                val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID)
                    ?: return@forEach
                toolWindow.contentManager.removeAllContents(true)
                buildContent(project, toolWindow)
            } catch (t: Throwable) {
                LOG.warn("ADBToolsWithGUI tool window refresh failed", t)
            }
        }
    }
}

private fun buildContent(project: Project, toolWindow: ToolWindow) {
    val panel: JComponent = try {
        AdbToolPanel(project)
    } catch (t: Throwable) {
        LOG.warn("ADBToolsWithGUI tool window failed to initialize", t)
        createFallbackPanel()
    }
    val content = ContentFactory.getInstance().createContent(panel, null, false)
    if (panel is Disposable) {
        content.setDisposer(panel)
    }
    toolWindow.contentManager.addContent(content)
}

private fun createFallbackPanel(): JComponent =
    JBPanel<JBPanel<*>>(BorderLayout()).apply {
        border = JBUI.Borders.empty(FALLBACK_PADDING)
        add(JBLabel(MyMessageBundle.message("adb.error.initFailed")), BorderLayout.CENTER)
    }
