package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.Action
import javax.swing.DefaultListModel
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.UIManager

/**
 * Dialog displaying previously sent ADB commands (deduplicated history).
 * Clicking a record invokes [onPick] with the command string and closes the dialog.
 */
class CommandHistoryDialog(
    project: Project,
    titleText: String,
    emptyText: String,
    history: List<String>,
    private val onPick: (String) -> Unit
) : DialogWrapper(project, false) {

    private val emptyMessage = emptyText
    private val listModel = DefaultListModel<String>()

    init {
        title = titleText
        history.forEach { listModel.addElement(it) }
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, JBUI.scale(PanelStyle.ROW_GAP)))
        if (listModel.isEmpty) {
            panel.add(JLabel(emptyMessage), BorderLayout.CENTER)
        } else {
            val list = JBList(listModel)
            list.selectionMode = ListSelectionModel.SINGLE_SELECTION
            list.addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    val index = list.locationToIndex(e.point)
                    if (index < 0) return
                    val bounds = list.getCellBounds(index, index) ?: return
                    if (!bounds.contains(e.point)) return
                    onPick(listModel.getElementAt(index))
                    close(OK_EXIT_CODE)
                }
            })
            val scroll = JBScrollPane(list)
            scroll.preferredSize = Dimension(JBUI.scale(560), JBUI.scale(260))
            panel.add(scroll, BorderLayout.CENTER)
        }
        val hint = JLabel(MyMessageBundle.message("adb.history.pickHint"))
        hint.font = JBUI.Fonts.smallFont()
        hint.foreground = UIManager.getColor("Label.disabledForeground")
        panel.add(hint, BorderLayout.SOUTH)
        return panel
    }

    override fun createActions(): Array<Action> = arrayOf(okAction)
}
