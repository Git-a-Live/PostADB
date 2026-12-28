package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.SettingsEntry
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.UIManager
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.table.AbstractTableModel

/**
 * Shows a device namespace's `key=value` entries read by `settings list`. The user filters by key
 * or value and picks one row to fill the Settings form fields.
 */
internal class SettingsEntriesDialog(
    project: Project,
    namespace: String,
    entries: List<SettingsEntry>,
    private val onPick: (SettingsEntry) -> Unit,
) : DialogWrapper(project, false) {

    private val allEntries: List<SettingsEntry> = entries
    private val filterField = JBTextField()
    private val tableModel = EntriesTableModel(entries)
    private val table = object : JBTable(tableModel) {
        override fun getToolTipText(e: MouseEvent): String? {
            val row = rowAtPoint(e.point)
            val column = columnAtPoint(e.point)
            if (row < 0 || column < 0) return null
            return getValueAt(row, column)?.toString()
        }
    }

    init {
        title = MyMessageBundle.message("adb.setting.deviceEntries.title", namespace)
        filterField.emptyText.text = MyMessageBundle.message("adb.setting.deviceEntries.filter")
        init()
        filterField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = applyFilter()
            override fun removeUpdate(e: DocumentEvent) = applyFilter()
            override fun changedUpdate(e: DocumentEvent) = applyFilter()
        })
        table.selectionModel.addListSelectionListener {
            okAction.isEnabled = table.selectedRow >= 0
        }
        okAction.isEnabled = false
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, JBUI.scale(PanelStyle.ROW_GAP)))
        panel.add(filterField, BorderLayout.NORTH)

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN)
        table.columnModel.getColumn(0).preferredWidth = JBUI.scale(220)
        table.columnModel.getColumn(1).preferredWidth = JBUI.scale(420)
        table.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount != 2) return
                val row = table.rowAtPoint(e.point)
                if (row < 0) return
                table.setRowSelectionInterval(row, row)
                doOKAction()
            }
        })
        val scroll = JBScrollPane(table)
        scroll.preferredSize = Dimension(JBUI.scale(680), JBUI.scale(360))
        panel.add(scroll, BorderLayout.CENTER)

        val hint = JLabel(MyMessageBundle.message("adb.history.pickHint"))
        hint.font = JBUI.Fonts.smallFont()
        hint.foreground = UIManager.getColor("Label.disabledForeground")
        panel.add(hint, BorderLayout.SOUTH)
        return panel
    }

    override fun doOKAction() {
        val row = table.selectedRow
        if (row < 0) return
        onPick(tableModel.entryAt(row))
        super.doOKAction()
    }

    private fun applyFilter() {
        val query = filterField.text.trim()
        val filtered = if (query.isEmpty()) {
            allEntries
        } else {
            allEntries.filter {
                it.key.contains(query, ignoreCase = true) || it.value.contains(query, ignoreCase = true)
            }
        }
        tableModel.setEntries(filtered)
        okAction.isEnabled = false
    }

    private class EntriesTableModel(entries: List<SettingsEntry>) : AbstractTableModel() {
        private var entries: List<SettingsEntry> = entries

        fun setEntries(entries: List<SettingsEntry>) {
            this.entries = entries
            fireTableDataChanged()
        }

        fun entryAt(row: Int): SettingsEntry = entries[row]

        override fun getRowCount(): Int = entries.size

        override fun getColumnCount(): Int = 2

        override fun getColumnName(column: Int): String = MyMessageBundle.message(
            if (column == 0) "adb.setting.deviceEntries.columnKey" else "adb.setting.deviceEntries.columnValue"
        )

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any =
            if (columnIndex == 0) entries[rowIndex].key else entries[rowIndex].value
    }
}
