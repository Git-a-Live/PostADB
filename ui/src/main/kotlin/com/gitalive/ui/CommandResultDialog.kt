package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBLabel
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
    project: Project?,
    titleText: String,
    private val summary: String,
    private val output: String,
    private val isError: Boolean = false,
) : DialogWrapper(project, false) {

    init {
        title = titleText
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, JBUI.scale(PanelStyle.ROW_GAP)))
        // JBLabel reports the wrapped text's natural preferred size, so the dialog opens at a
        // readable width; a wrapping JTextArea has a 1px preferred width and squeezes the dialog.
        val summaryLabel = JBLabel(htmlText(summary)).apply {
            font = JBUI.Fonts.label()
            foreground = if (isError) {
                JBUI.CurrentTheme.Label.errorForeground()
            } else {
                JBUI.CurrentTheme.ContextHelp.FOREGROUND
            }
        }
        panel.add(summaryLabel, BorderLayout.NORTH)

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

    /** Escapes markup characters so plain summary text stays literal inside an HTML label. */
    private fun htmlText(text: String): String =
        "<html>" + text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;") + "</html>"
}
