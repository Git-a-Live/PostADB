package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.SystemInfoItem
import com.intellij.icons.AllIcons
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.datatransfer.StringSelection
import javax.swing.Action
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.Timer

/**
 * Shows a list of device system information items; every row has a copy button that places the
 * item value on the clipboard. The item label is not copied, only the value.
 */
class SystemInfoDialog(
    private val items: List<SystemInfoItem>,
) : DialogWrapper(true) {

    init {
        title = MyMessageBundle.message("adb.sysinfo.title")
        init()
    }

    override fun createCenterPanel(): JComponent {
        val content = JBPanel<JBPanel<*>>(GridBagLayout())
        content.border = JBUI.Borders.empty(JBUI.scale(PanelStyle.SECTION_PADDING))

        if (items.isEmpty()) {
            content.add(JBLabel(MyMessageBundle.message("adb.sysinfo.empty")), GridBagConstraints().apply {
                gridx = 0; gridy = 0
                anchor = GridBagConstraints.WEST
                weightx = 1.0
            })
        } else {
            var row = 0
            items.forEachIndexed { index, item ->
                addItemRow(content, row, item)
                row++
                if (index != items.lastIndex) {
                    val separatorConstraints = GridBagConstraints().apply {
                        gridx = 0
                        gridy = row
                        gridwidth = 3
                        fill = GridBagConstraints.HORIZONTAL
                        weightx = 1.0
                        insets = JBUI.emptyInsets()
                    }
                    content.add(createSeparator(), separatorConstraints)
                    row++
                }
            }
        }

        val scroll = JBScrollPane(content)
        scroll.preferredSize = Dimension(JBUI.scale(560), JBUI.scale(460))
        scroll.border = JBUI.Borders.empty()
        return scroll
    }

    private fun addItemRow(content: JPanel, rowIndex: Int, item: SystemInfoItem) {
        val rowPad = JBUI.scale(5)
        val label = JLabel(item.label).apply {
            font = JBUI.Fonts.label().deriveFont(java.awt.Font.BOLD)
        }
        val value = JBLabel(item.value).apply {
            toolTipText = item.value
        }
        val copyButton = createCopyButton(item.value)

        content.add(label, GridBagConstraints().apply {
            gridx = 0; gridy = rowIndex
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(rowPad, 0, rowPad, JBUI.scale(PanelStyle.BLOCK_GAP))
        })
        content.add(value, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(rowPad, 0, rowPad, JBUI.scale(PanelStyle.BUTTON_GAP))
        })
        content.add(copyButton, GridBagConstraints().apply {
            gridx = 2; gridy = rowIndex
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(rowPad, 0, rowPad, 0)
        })
    }

    private fun createSeparator(): JComponent = JBPanel<JBPanel<*>>().apply {
        background = JBColor.border()
        isOpaque = true
        preferredSize = Dimension(1, 1)
        minimumSize = Dimension(1, 1)
    }

    private fun createCopyButton(value: String): JButton {
        val copyIcon: Icon = AllIcons.General.Copy
        val button = JButton(copyIcon).apply {
            toolTipText = MyMessageBundle.message("adb.sysinfo.copy")
            isContentAreaFilled = false
            isBorderPainted = false
            isFocusPainted = false
            isOpaque = false
            border = JBUI.Borders.empty(2)
            margin = JBUI.emptyInsets()
            accessibleContext.accessibleName = MyMessageBundle.message("adb.sysinfo.copy")
            addActionListener {
                CopyPasteManager.getInstance().setContents(StringSelection(value))
                toolTipText = MyMessageBundle.message("adb.sysinfo.copied")
                val reset = Timer(800) { toolTipText = MyMessageBundle.message("adb.sysinfo.copy") }
                reset.isRepeats = false
                reset.start()
            }
        }
        return button
    }

    override fun createActions(): Array<Action> = arrayOf(okAction)
}
