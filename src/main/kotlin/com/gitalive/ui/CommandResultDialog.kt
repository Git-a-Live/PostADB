package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.datatransfer.StringSelection
import javax.swing.Action
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JTextArea

/**
 * Displays the summary and full output of an ADB command in a scrollable dialog.
 */
class CommandResultDialog(
    project: Project,
    titleText: String,
    private val summary: String,
    private val output: String,
) : DialogWrapper(project, false) {

    init {
        title = titleText
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, JBUI.scale(PanelStyle.ROW_GAP)))
        val summaryArea = JTextArea(summary).apply {
            isEditable = false
            isFocusable = false
            lineWrap = true
            wrapStyleWord = true
            font = JBUI.Fonts.label()
            border = JBUI.Borders.empty()
            margin = JBUI.emptyInsets()
            background = panel.background
        }
        panel.add(summaryArea, BorderLayout.NORTH)

        val showOutput = output.isNotBlank() && output.trim() != summary.trim()
        if (showOutput) {
            val outputArea = JTextArea(output).apply {
                isEditable = false
                lineWrap = true
                wrapStyleWord = false
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.Fonts.label().size)
                caretPosition = 0
            }
            val scroll = JBScrollPane(outputArea)
            scroll.preferredSize = Dimension(JBUI.scale(560), JBUI.scale(260))
            panel.add(scroll, BorderLayout.CENTER)
        }

        val copyButton = AccentButton(MyMessageBundle.message("adb.result.copy")).apply {
            addActionListener {
                val text = if (showOutput) output else summary
                CopyPasteManager.getInstance().setContents(StringSelection(text))
            }
        }
        val footer = JPanel(BorderLayout()).apply {
            add(copyButton, BorderLayout.WEST)
        }
        panel.add(footer, BorderLayout.SOUTH)
        return panel
    }

    override fun createActions(): Array<Action> = arrayOf(okAction)
}
