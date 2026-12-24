package com.gitalive

import com.gitalive.ui.AdbToolPanel
import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.JComponent

class AdbToolWindowFactory : ToolWindowFactory {
    companion object {
        private val LOG = logger<AdbToolWindowFactory>()
        private const val FALLBACK_PADDING = 16
    }

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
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
}
