package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.CustomCommandLine
import com.gitalive.model.CustomCommand
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CustomCommandsView
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.ui.components.labels.LinkListener
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.ScrollPaneConstants
import javax.swing.UIManager

/**
 * Custom commands view: command input, execution in the IDE terminal,
 * a persisted command list with per-item run/delete actions and batch selection.
 */
class CustomCommandsPanel(private val project: Project) :
    JBPanel<JBPanel<*>>(BorderLayout()), CustomCommandsView {

    companion object {
        private const val COMMAND_AREA_ROWS = 5

        /** Accent button height aligned with PrimaryButton's visible painted height. */
        private fun accentButtonHeight(): Int =
            (PrimaryButton.controlHeight() - 2 * PrimaryButton.outlineInsetPx())
                .coerceAtLeast(JBUI.scale(16))
    }

    override var onExecuteInput: ((remark: String, command: String) -> Unit)? = null
    override var onSaveInput: ((remark: String, command: String) -> Unit)? = null
    override var onOpenAdbHelp: (() -> Unit)? = null
    override var onExecuteItem: ((CustomCommand) -> Unit)? = null
    override var onDeleteItem: ((CustomCommand) -> Unit)? = null
    override var onDeleteItems: ((List<CustomCommand>) -> Unit)? = null

    private val content = ScrollableContentPanel()
    private val commandArea = HintTextArea(COMMAND_AREA_ROWS, 20).apply {
        font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.Fonts.label().size)
        lineWrap = true
        wrapStyleWord = false
        margin = JBUI.insets(4, 6)
    }
    private val commandScroll = JBScrollPane(commandArea).apply {
        horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        verticalScrollBar.unitIncrement = JBUI.scale(16)
    }
    private val remarkField = JBTextField()
    private val statusLabel = JLabel(" ").apply { font = JBUI.Fonts.smallFont() }
    private val itemsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private val countLabel = JBLabel().apply { font = JBUI.Fonts.smallFont() }
    private val batchDeleteButton = AccentButton(MyMessageBundle.message("adb.custom.batchDelete")).apply {
        applyWrapContentSize(accentButtonHeight())
        addActionListener { enterSelectionMode() }
    }
    private val confirmBatchButton = AccentButton(MyMessageBundle.message("adb.custom.batchConfirm", 0)).apply {
        applyWrapContentSize(accentButtonHeight())
        isEnabled = false
        addActionListener {
            val selected = selectedCommands()
            if (selected.isNotEmpty()) onDeleteItems?.invoke(selected)
        }
    }
    private val cancelBatchButton = AccentButton(MyMessageBundle.message("adb.custom.batchCancel")).apply {
        applyWrapContentSize(accentButtonHeight())
        addActionListener { exitSelectionMode() }
    }
    private val batchBar = JBPanel<JBPanel<*>>(GridBagLayout()).apply { isVisible = false }
    private val itemCheckBoxes = mutableListOf<Pair<CustomCommand, JBCheckBox>>()
    private var selectionMode = false
    private var shownCommands: List<CustomCommand> = emptyList()

    init {
        commandArea.hintText = MyMessageBundle.message("adb.custom.commandHint")
        commandArea.toolTipText = MyMessageBundle.message("adb.custom.commandHint")
        remarkField.emptyText.text = MyMessageBundle.message("adb.custom.remarkHint")
        add(createVerticalScroll(content), BorderLayout.CENTER)
        content.add(createInputSection(), sectionConstraints(0, PanelStyle.SECTION_GAP))
        content.add(createListSection(), sectionConstraints(1, 0))
        showCommands(emptyList())
    }

    override fun showCommands(commands: List<CustomCommand>) {
        shownCommands = commands
        selectionMode = false
        batchBar.isVisible = false
        batchBar.revalidate()
        batchBar.repaint()
        batchDeleteButton.isEnabled = commands.isNotEmpty()
        countLabel.text = "${commands.size} / ${AdbToolsSettings.MAX_CUSTOM_COMMANDS}"
        rebuildItems()
    }

    override fun clearInputs() {
        commandArea.text = ""
        remarkField.text = ""
    }

    override fun setStatus(message: String) {
        statusLabel.text = message.ifBlank { " " }
    }

    override fun confirm(title: String, message: String): Boolean =
        confirmAction(project, title, message)

    override fun showNotice(message: String) {
        Messages.showInfoMessage(project, message, MyMessageBundle.message("adb.custom.noticeTitle"))
    }

    private fun sectionConstraints(row: Int, bottomGap: Int) = GridBagConstraints().apply {
        gridx = 0
        gridy = row
        fill = GridBagConstraints.HORIZONTAL
        weightx = 1.0
        insets = JBUI.insets(0, PanelStyle.SECTION_PADDING, bottomGap, PanelStyle.SECTION_PADDING)
    }

    private fun createInputSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.tab.custom"))
        val body = JBPanel<JBPanel<*>>(GridBagLayout())
        val rowGap = PanelStyle.ROW_GAP

        body.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.custom.commandLabel")), GridBagConstraints().apply {
            gridx = 0; gridy = 0
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(JBUI.scale(4), 0, rowGap, PanelStyle.CONTROL_GAP)
        })
        body.add(commandScroll, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(rowGap)
        })
        val adbHelpLink = LinkLabel<Unit>(
            MyMessageBundle.message("adb.custom.adbHelpLink"),
            AllIcons.Actions.IntentionBulb,
            LinkListener { _, _ -> onOpenAdbHelp?.invoke() }
        ).apply {
            toolTipText = MyMessageBundle.message("adb.custom.adbHelpTooltip")
        }
        body.add(adbHelpLink, GridBagConstraints().apply {
            gridx = 1; gridy = 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            insets = JBUI.insetsBottom(rowGap)
        })
        val runButton = PrimaryButton(MyMessageBundle.message("adb.custom.run")).apply {
            addActionListener { onExecuteInput?.invoke(remarkField.text, commandArea.text) }
        }
        val accentHeight = accentButtonHeight()
        val saveButton = AccentButton(MyMessageBundle.message("adb.custom.save")).apply {
            applyWrapContentSize(accentHeight)
            addActionListener { onSaveInput?.invoke(remarkField.text, commandArea.text) }
        }
        val buttonGap = PanelStyle.BUTTON_GAP
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx())
            .coerceAtLeast(PanelStyle.CONTROL_GAP)
        val remarkRow = JBPanel<JBPanel<*>>(GridBagLayout())
        remarkRow.add(remarkField, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            anchor = GridBagConstraints.WEST
            insets = JBUI.emptyInsets()
        })
        remarkRow.add(saveButton, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            anchor = GridBagConstraints.EAST
            insets = JBUI.insetsLeft(buttonGap)
        })
        remarkRow.add(runButton, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            anchor = GridBagConstraints.EAST
            insets = JBUI.insetsLeft(accentToPrimaryGap)
        })
        body.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.custom.remarkLabel")), GridBagConstraints().apply {
            gridx = 0; gridy = 2
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(0, 0, 0, PanelStyle.CONTROL_GAP)
        })
        body.add(remarkRow, GridBagConstraints().apply {
            gridx = 1; gridy = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })
        body.add(statusLabel, GridBagConstraints().apply {
            gridx = 0; gridy = 3
            gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(rowGap, 0, 0, 0)
        })
        section.add(body, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        })
        return section
    }

    private fun createListSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.custom.listTitle"))
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        val header = JPanel(BorderLayout())
        header.add(countLabel, BorderLayout.WEST)
        header.add(batchDeleteButton, BorderLayout.EAST)
        body.add(header, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(PanelStyle.ROW_GAP)
        })
        body.add(itemsPanel, GridBagConstraints().apply {
            gridx = 0; gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })

        batchBar.add(JPanel(), GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
        })
        batchBar.add(cancelBatchButton, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
        })
        batchBar.add(confirmBatchButton, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            insets = JBUI.emptyInsets()
        })
        body.add(batchBar, GridBagConstraints().apply {
            gridx = 0; gridy = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        section.add(body, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        })
        return section
    }

    private fun rebuildItems() {
        itemsPanel.removeAll()
        itemCheckBoxes.clear()
        if (shownCommands.isEmpty()) {
            itemsPanel.add(JBLabel(MyMessageBundle.message("adb.custom.listEmpty")), GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(PanelStyle.ROW_GAP, 0, PanelStyle.ROW_GAP, 0)
            })
        } else {
            shownCommands.forEachIndexed { index, command ->
                itemsPanel.add(createItemRow(command), GridBagConstraints().apply {
                    gridx = 0; gridy = index
                    fill = GridBagConstraints.HORIZONTAL
                    weightx = 1.0
                    insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, 0)
                })
            }
        }
        itemsPanel.revalidate()
        itemsPanel.repaint()
    }

    private fun createItemRow(command: CustomCommand): JComponent {
        val row = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(JBColor.border()),
                JBUI.Borders.empty(JBUI.scale(6), JBUI.scale(8))
            )
        }
        val checkBox = JBCheckBox().apply {
            isVisible = selectionMode
            addActionListener { updateBatchSelection() }
        }
        itemCheckBoxes += command to checkBox

        val remarkLabel = EllipsisLabel(
            CustomCommandLine.remarkText(command.remark, command.command),
            maxPreferredChars = 20,
            bold = true,
        )
        val commandLabel = EllipsisLabel(command.command, maxPreferredChars = 36)
        val textColumn = JBPanel<JBPanel<*>>(GridBagLayout())
        textColumn.add(remarkLabel, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
        })
        textColumn.add(commandLabel, GridBagConstraints().apply {
            gridx = 0; gridy = 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, 0, 0)
        })

        val actionButtonSize = accentButtonHeight()
        val runButton = AccentButton("").apply {
            border = JBUI.Borders.empty()
            icon = AllIcons.Actions.Execute
            toolTipText = MyMessageBundle.message("adb.custom.itemRun")
            accessibleContext.accessibleName = toolTipText
            preferredSize = Dimension(actionButtonSize, actionButtonSize)
            minimumSize = Dimension(actionButtonSize, actionButtonSize)
            addActionListener { onExecuteItem?.invoke(command) }
        }
        val deleteButton = AccentButton("-").apply {
            border = JBUI.Borders.empty()
            toolTipText = MyMessageBundle.message("adb.custom.itemDelete")
            accessibleContext.accessibleName = toolTipText
            preferredSize = Dimension(actionButtonSize, actionButtonSize)
            minimumSize = Dimension(actionButtonSize, actionButtonSize)
            addActionListener { onDeleteItem?.invoke(command) }
        }

        row.add(checkBox, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(0, 0, 0, PanelStyle.BUTTON_GAP)
        })
        row.add(textColumn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            anchor = GridBagConstraints.WEST
        })
        row.add(runButton, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            insets = JBUI.insets(0, JBUI.scale(8), 0, PanelStyle.BUTTON_GAP)
        })
        row.add(deleteButton, GridBagConstraints().apply {
            gridx = 3; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            insets = JBUI.emptyInsets()
        })
        return row
    }

    private fun enterSelectionMode() {
        if (selectionMode || shownCommands.isEmpty()) return
        selectionMode = true
        batchDeleteButton.isEnabled = false
        batchBar.isVisible = true
        itemCheckBoxes.forEach { (_, checkBox) ->
            checkBox.isSelected = false
            checkBox.isVisible = true
        }
        updateBatchSelection()
        itemsPanel.revalidate()
        itemsPanel.repaint()
        batchBar.revalidate()
        batchBar.repaint()
    }

    private fun exitSelectionMode() {
        if (!selectionMode) return
        selectionMode = false
        batchBar.isVisible = false
        itemCheckBoxes.forEach { (_, checkBox) ->
            checkBox.isSelected = false
            checkBox.isVisible = false
        }
        updateBatchSelection()
        itemsPanel.revalidate()
        itemsPanel.repaint()
        batchBar.revalidate()
        batchBar.repaint()
    }

    private fun selectedCommands(): List<CustomCommand> =
        itemCheckBoxes.filter { it.second.isSelected }.map { it.first }

    private fun updateBatchSelection() {
        val selectedCount = itemCheckBoxes.count { it.second.isSelected }
        confirmBatchButton.text = MyMessageBundle.message("adb.custom.batchConfirm", selectedCount)
        confirmBatchButton.isEnabled = selectedCount > 0
    }
}

/**
 * Single-line label that clips its text with an ellipsis to the available width.
 * Preferred width is capped by [maxPreferredChars] so long commands never widen the tool window.
 */
internal class EllipsisLabel(
    fullText: String,
    private val maxPreferredChars: Int,
    bold: Boolean = false,
) : JLabel() {

    private var sourceText: String? = null

    init {
        sourceText = fullText.replace('\r', ' ').replace('\n', ' ')
        if (bold) font = font.deriveFont(Font.BOLD)
        toolTipText = fullText
    }

    override fun getText(): String {
        val source = sourceText ?: return super.getText()
        val available = width - insets.left - insets.right
        return if (available <= 0) {
            CustomCommandLine.shorten(source, maxPreferredChars)
        } else {
            ellipsize(source, getFontMetrics(font), available)
        }
    }
}

private fun ellipsize(text: String, metrics: FontMetrics, maxWidth: Int): String {
    if (maxWidth <= 0) return ""
    if (metrics.stringWidth(text) <= maxWidth) return text
    val ellipsis = "\u2026"
    val ellipsisWidth = metrics.stringWidth(ellipsis)
    if (ellipsisWidth > maxWidth) return ""
    var low = 0
    var high = text.length
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (metrics.stringWidth(text.substring(0, mid)) + ellipsisWidth <= maxWidth) {
            low = mid
        } else {
            high = mid - 1
        }
    }
    return text.substring(0, low).trimEnd() + ellipsis
}

/**
 * Multi-line input area that paints [hintText] while empty, wrapped to the current width.
 */
private class HintTextArea(rows: Int, columns: Int) : JTextArea(rows, columns) {

    var hintText: String? = null

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val hint = hintText
        if (text.isNotEmpty() || hint.isNullOrEmpty()) return
        val left = insets.left + margin.left
        val availableWidth = width - insets.left - insets.right - margin.left - margin.right
        if (availableWidth <= 0) return
        val g2 = g.create() as Graphics2D
        try {
            g2.color = UIManager.getColor("Label.disabledForeground") ?: foreground
            g2.font = font
            val metrics = g2.fontMetrics
            var y = insets.top + margin.top + metrics.ascent
            for (line in wrapHintText(hint, metrics, availableWidth)) {
                g2.drawString(line, left, y)
                y += metrics.height
            }
        } finally {
            g2.dispose()
        }
    }
}

private fun wrapHintText(text: String, metrics: FontMetrics, maxWidth: Int): List<String> {
    val lines = mutableListOf<String>()
    val line = StringBuilder()
    for (ch in text) {
        if (ch == '\n') {
            lines += line.toString()
            line.setLength(0)
            continue
        }
        line.append(ch)
        if (line.length > 1 && metrics.stringWidth(line.toString()) > maxWidth) {
            val overflow = line.last()
            line.setLength(line.length - 1)
            lines += line.toString().trimEnd()
            line.setLength(0)
            if (!overflow.isWhitespace()) line.append(overflow)
        }
    }
    if (line.isNotEmpty()) lines += line.toString()
    return lines
}
