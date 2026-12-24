package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.ui.view.DeviceView
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.project.Project
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBPanel
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea

/**
 * Device operations view: built-in quick commands and the shell console that also
 * hosts custom commands (saved command buttons, history completion and output area).
 */
class DevicePanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null
    override var onCommandRun: ((String) -> Unit)? = null
    override var onCommandSave: ((String) -> Unit)? = null
    override var onCommandDelete: ((String) -> Unit)? = null
    override var onCommandHistory: (() -> Unit)? = null
    override var onCommandCompletionQuery: ((String) -> List<String>)? = null

    private val content = ScrollableContentPanel()
    private val commandField = TextFieldWithCompletion(
        project,
        object : TextFieldCompletionProvider(true) {
            override fun addCompletionVariants(
                text: String, offset: Int, prefix: String, result: CompletionResultSet
            ) {
                val query = text.trim()
                val allMatcher = result.withPrefixMatcher(PlainPrefixMatcher(""))
                onCommandCompletionQuery?.invoke(query).orEmpty().forEach { variant ->
                    allMatcher.addElement(
                        LookupElementBuilder.create(variant).withInsertHandler { context, item ->
                            val replacement = item.lookupString
                            val document = context.document
                            document.replaceString(0, document.textLength, replacement)
                            context.editor.caretModel.moveToOffset(replacement.length)
                            context.commitDocument()
                        }
                    )
                }
            }

            override fun applyPrefixMatcher(result: CompletionResultSet, prefix: String): CompletionResultSet =
                result.withPrefixMatcher(PlainPrefixMatcher(""))
        },
        "",
        false,
        true,
        false
    )
    private val customCommandsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private val commandStatusLabel = JLabel(" ")
    private val shellOutputArea = JTextArea(4, 20)

    init {
        add(createVerticalScroll(content), BorderLayout.CENTER)

        var row = 0
        addButtonSection(MyMessageBundle.message("adb.tab.device"), row++, listOf(
            MyMessageBundle.message("adb.dev.screenOff") to { onQuickCommand?.invoke(AdbShellCommands.SCREEN_OFF) },
            MyMessageBundle.message("adb.dev.wake") to { onQuickCommand?.invoke(AdbShellCommands.WAKE) },
            MyMessageBundle.message("adb.dev.rotateCw") to { onQuickCommand?.invoke(AdbShellCommands.ROTATE_CW) },
            MyMessageBundle.message("adb.dev.rotateCcw") to { onQuickCommand?.invoke(AdbShellCommands.ROTATE_CCW) },
            MyMessageBundle.message("adb.dev.dayMode") to { onQuickCommand?.invoke(AdbShellCommands.DAY_MODE) },
            MyMessageBundle.message("adb.dev.nightMode") to { onQuickCommand?.invoke(AdbShellCommands.NIGHT_MODE) },
            MyMessageBundle.message("adb.dev.wifiOn") to { onQuickCommand?.invoke(AdbShellCommands.WIFI_ON) },
            MyMessageBundle.message("adb.dev.wifiOff") to { onQuickCommand?.invoke(AdbShellCommands.WIFI_OFF) },
            MyMessageBundle.message("adb.dev.dataOn") to { onQuickCommand?.invoke(AdbShellCommands.DATA_ON) },
            MyMessageBundle.message("adb.dev.dataOff") to { onQuickCommand?.invoke(AdbShellCommands.DATA_OFF) },
            MyMessageBundle.message("adb.dev.layoutBounds") to { onQuickCommand?.invoke(AdbShellCommands.TOGGLE_LAYOUT_BOUNDS) },
            MyMessageBundle.message("adb.dev.reboot") to { onReboot?.invoke() }
        ))
        addShellSection(row)
    }

    override fun setOutput(text: String) {
        shellOutputArea.text = text
        shellOutputArea.caretPosition = 0
    }

    override fun setCustomCommands(commands: List<String>) {
        customCommandsPanel.removeAll()
        if (commands.isEmpty()) {
            customCommandsPanel.add(JLabel(MyMessageBundle.message("adb.device.customEmpty")).apply {
                font = JBUI.Fonts.smallFont()
                foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
            }, GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                anchor = GridBagConstraints.WEST
            })
        } else {
            commands.forEachIndexed { index, command ->
                customCommandsPanel.add(createCustomCommandCell(command), GridBagConstraints().apply {
                    gridx = index % 2
                    gridy = index / 2
                    anchor = GridBagConstraints.WEST
                    fill = GridBagConstraints.NONE
                    insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.CONTROL_GAP, JBUI.scale(6))
                })
            }
        }
        customCommandsPanel.revalidate()
        customCommandsPanel.repaint()
    }

    override fun setCommandStatus(message: String) {
        commandStatusLabel.text = message
    }

    override fun setCommandInput(text: String) {
        commandField.text = text
    }

    override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.device.customHistoryTitle"),
            MyMessageBundle.message("adb.device.customHistoryEmpty"),
            history,
            onPick
        ).show()
    }

    private fun createCustomCommandCell(command: String): JPanel {
        val cell = JBPanel<JBPanel<*>>(GridBagLayout())
        val runBtn = AccentButton(command)
        runBtn.preferredSize = Dimension(JBUI.scale(180), JBUI.scale(32))
        runBtn.addActionListener { onCommandRun?.invoke(command) }
        cell.add(runBtn, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.NONE
            insets = JBUI.insetsRight(JBUI.scale(4))
        })
        val deleteBtn = AccentButton("\u00D7")
        deleteBtn.preferredSize = Dimension(JBUI.scale(28), JBUI.scale(32))
        deleteBtn.toolTipText = MyMessageBundle.message("adb.device.customDeleteTooltip")
        deleteBtn.addActionListener { onCommandDelete?.invoke(command) }
        cell.add(deleteBtn, GridBagConstraints().apply {
            gridx = 1
            gridy = 0
            fill = GridBagConstraints.NONE
            insets = JBUI.emptyInsets()
        })
        return cell
    }

    private fun addShellSection(row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.device.shellTitle"))
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        commandField.setPlaceholder(MyMessageBundle.message("adb.device.customHint"))
        val inputScroll = JBScrollPane(commandField)
        inputScroll.preferredSize = Dimension(JBUI.scale(300), JBUI.scale(96))
        body.add(inputScroll, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, 0, 0)
        })

        val runBtn = PrimaryButton(MyMessageBundle.message("adb.device.shellRun"))
        runBtn.addActionListener { onCommandRun?.invoke(commandField.text) }
        val accentHeight = (runBtn.preferredSize.height - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))
        val saveBtn = AccentButton(MyMessageBundle.message("adb.device.customSave"))
        saveBtn.preferredSize = Dimension(JBUI.scale(90), accentHeight)
        saveBtn.addActionListener { onCommandSave?.invoke(commandField.text) }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.device.customHistory"))
        historyBtn.preferredSize = Dimension(JBUI.scale(90), accentHeight)
        historyBtn.addActionListener { onCommandHistory?.invoke() }

        val buttonGap = JBUI.scale(6)
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx()).coerceAtLeast(JBUI.scale(2))
        val actions = JBPanel<JBPanel<*>>(GridBagLayout())
        actions.add(saveBtn, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(buttonGap)
        })
        actions.add(historyBtn, GridBagConstraints().apply {
            gridx = 1
            gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(accentToPrimaryGap)
        })
        actions.add(runBtn, GridBagConstraints().apply {
            gridx = 2
            gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        body.add(actions, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            gridwidth = 2
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        body.add(customCommandsPanel, GridBagConstraints().apply {
            gridx = 0
            gridy = 2
            gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        commandStatusLabel.font = JBUI.Fonts.smallFont()
        body.add(commandStatusLabel, GridBagConstraints().apply {
            gridx = 0
            gridy = 3
            gridwidth = 2
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        shellOutputArea.isEditable = false
        shellOutputArea.lineWrap = true
        shellOutputArea.wrapStyleWord = false
        shellOutputArea.font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.Fonts.label().size)
        val outputScroll = JBScrollPane(shellOutputArea)
        outputScroll.preferredSize = Dimension(JBUI.scale(300), JBUI.scale(220))
        body.add(outputScroll, GridBagConstraints().apply {
            gridx = 0
            gridy = 4
            gridwidth = 2
            fill = GridBagConstraints.BOTH
            weightx = 1.0
            weighty = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        addSectionBody(section, body, weighty = 1.0)
        addSection(section, row, weighty = 1.0)
    }

    private fun addButtonSection(title: String, row: Int, buttons: List<Pair<String, () -> Unit>>) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val content = JBPanel<JBPanel<*>>(GridBagLayout())

        // Two fixed-width button columns flanked by three equal flexible spacers:
        // left margin = middle gap = right margin = (contentWidth - 2 * buttonWidth) / 3.
        for ((i, pair) in buttons.withIndex()) {
            addFixedButton(content, pair.first, 1 + (i % 2) * 2, i / 2) { pair.second() }
        }
        for (spacerCol in intArrayOf(0, 2, 4)) {
            val spacer = JPanel()
            spacer.preferredSize = Dimension(0, 0)
            spacer.minimumSize = Dimension(0, 0)
            content.add(spacer, GridBagConstraints().apply {
                gridx = spacerCol; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 1.0
            })
        }

        addSectionBody(section, content)
        addSection(section, row)
    }

    /** Inner content inset matches Remote panel sections: 4 logical px from the titled border. */
    private fun addSectionBody(section: JPanel, content: JPanel, weighty: Double = 0.0) {
        section.add(content, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = if (weighty > 0.0) GridBagConstraints.BOTH else GridBagConstraints.HORIZONTAL
            weightx = 1.0
            this.weighty = weighty
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        })
    }

    private fun addSection(section: JPanel, row: Int, weighty: Double = 0.0) {
        val gbc = GridBagConstraints().apply {
            gridx = 0
            gridy = row
            fill = if (weighty > 0.0) GridBagConstraints.BOTH else GridBagConstraints.HORIZONTAL
            weightx = 1.0
            this.weighty = weighty
            // 相邻区块间距 = 上行 bottom(SECTION_GAP) + 下行 top(0)
            insets = JBUI.insets(
                0,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_GAP,
                PanelStyle.SECTION_PADDING
            )
        }
        content.add(section, gbc)
    }

    private fun addFixedButton(section: JPanel, label: String, col: Int, row: Int, action: () -> Unit) {
        val btn = AccentButton(label)
        btn.preferredSize = Dimension(JBUI.scale(180), JBUI.scale(32))
        btn.addActionListener { action() }
        section.add(btn, GridBagConstraints().apply {
            gridx = col
            gridy = row
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.WEST
            weightx = 0.0
            // Horizontal gaps come from the three equal spacers, so no horizontal cell insets.
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.SECTION_PADDING, 0)
        })
    }
}
