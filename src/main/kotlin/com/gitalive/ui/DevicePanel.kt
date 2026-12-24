package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.ui.view.DeviceView
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ide.setToolTipText
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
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
import javax.swing.DefaultComboBoxModel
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
    override var onPushFile: ((String, String) -> Unit)? = null
    override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
    override var onCancelDirectoryListings: (() -> Unit)? = null

    companion object {
        private const val ADB_ROOT_COMMAND = "adb root"
        private const val ADB_REMOUNT_COMMAND = "adb remount"

        private val PUSH_DIR_PRESETS = arrayOf(
            "/sdcard/",
            "/sdcard/Download/",
            "/sdcard/Documents/",
            "/sdcard/DCIM/",
            "/data/local/tmp/"
        )
    }

    private val content = ScrollableContentPanel()
    private val pushFileField = TextFieldWithHistoryWithBrowseButton()
    private val pushDirCombo = ComboBox<String>(DefaultComboBoxModel(PUSH_DIR_PRESETS))
    private val transferStatusLabel = JLabel(" ")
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
    private var dirTreePopup: DeviceDirectoryTreePopup? = null
    private val commandStatusLabel = JLabel(" ")
    private val shellOutputArea = JTextArea(4, 20)

    init {
        add(createVerticalScroll(content), BorderLayout.CENTER)
        configurePushFileField()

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
            MyMessageBundle.message("adb.dev.reboot") to { onReboot?.invoke() },
            MyMessageBundle.message("adb.dev.tempRoot") to { onCommandRun?.invoke(ADB_ROOT_COMMAND) },
            MyMessageBundle.message("adb.dev.remountRw") to { onCommandRun?.invoke(ADB_REMOUNT_COMMAND) }
        ))
        addFileTransferSection(row++)
        addShellSection(row)
    }

    override fun setTransferStatus(message: String, tooltip: String?) {
        transferStatusLabel.text = message
        transferStatusLabel.setToolTipText(tooltip?.let { HtmlChunk.text(it) })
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

    private fun configurePushFileField() {
        HistoryFields.configureStoredInPlace(
            pushFileField.childComponent,
            HistoryFields.Keys.DEVICE_PUSH_FILE,
            "adb.device.pushFileHint",
            columns = 24
        )
        pushFileField.addActionListener {
            val descriptor = FileChooserDescriptor(true, false, false, false, false, false)
                .withTitle(MyMessageBundle.message("adb.device.pushSelectFile"))
            FileChooser.chooseFile(descriptor, project, null)?.let { pushFileField.text = it.path }
        }
        pushFileField.installLocalFileDrop { it.isFile }
        pushDirCombo.isEditable = true
        pushDirCombo.selectedItem = PUSH_DIR_PRESETS[0]
    }

    private fun currentPushDir(): String {
        val edited = pushDirCombo.editor.item?.toString()?.trim().orEmpty()
        if (edited.isNotEmpty()) return edited
        return pushDirCombo.selectedItem?.toString()?.trim().orEmpty()
    }

    private fun openDirectoryTree() {
        dirTreePopup?.cancel()
        val loader = onListDirectories ?: return
        val popup = DeviceDirectoryTreePopup(
            project = project,
            loadChildren = loader,
            cancelPendingLoads = { onCancelDirectoryListings?.invoke() },
            onPick = { path ->
                pushDirCombo.selectedItem = path
                pushDirCombo.editor.item = path
            },
        )
        dirTreePopup = popup
        popup.showUnderneathOf(pushDirCombo)
    }

    private fun addFileTransferSection(row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.device.transferTitle"))
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        pushFileField.preferredSize = Dimension(260, pushFileField.preferredSize.height)
        body.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.device.pushFileLabel")), GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            gridwidth = 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP)
        })
        body.add(pushFileField, GridBagConstraints().apply {
            gridx = 1
            gridy = 0
            gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.CONTROL_GAP, JBUI.scale(6))
        })
        val pushBtn = PrimaryButton(MyMessageBundle.message("adb.device.push"))
        pushBtn.addActionListener {
            HistoryFields.record(pushFileField.childComponent, HistoryFields.Keys.DEVICE_PUSH_FILE)
            onPushFile?.invoke(pushFileField.text, currentPushDir())
        }
        body.add(pushBtn, GridBagConstraints().apply {
            gridx = 2
            gridy = 0
            gridwidth = 1
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.CONTROL_GAP, 0)
        })

        val buttonGap = JBUI.scale(6)
        val controlOutlineInset = PrimaryButton.outlineInsetPx()
        val accentHeight = (pushBtn.preferredSize.height - 2 * controlOutlineInset)
            .coerceAtLeast(JBUI.scale(16))
        // AccentButton paints at component bounds while PrimaryButton paints an inset outline;
        // add that inset so the visible gap matches the Push row's input-to-button gap.
        val accentAdjacentGap = buttonGap + controlOutlineInset

        body.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.device.pushDirLabel")), GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            gridwidth = 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
        })
        val dirTreeBtn = AccentButton(MyMessageBundle.message("adb.device.pushDirTreeButton"))
        dirTreeBtn.toolTipText = MyMessageBundle.message("adb.device.pushDirTreeTooltip")
        dirTreeBtn.applyWrapContentSize(accentHeight, maxChars = 16)
        dirTreeBtn.addActionListener { openDirectoryTree() }
        val dirRow = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            add(pushDirCombo, GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
            add(dirTreeBtn, GridBagConstraints().apply {
                gridx = 1
                gridy = 0
                fill = GridBagConstraints.NONE
                anchor = GridBagConstraints.CENTER
                weightx = 0.0
                insets = JBUI.insetsLeft(accentAdjacentGap)
            })
        }
        body.add(dirRow, GridBagConstraints().apply {
            gridx = 1
            gridy = 1
            gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.ROW_GAP, 0)
        })

        val openExplorerBtn = AccentButton(MyMessageBundle.message("adb.device.openExplorer"))
        openExplorerBtn.applyWrapContentSize(accentHeight, maxChars = 20)
        openExplorerBtn.addActionListener {
            if (!DeviceExplorerLauncher.open(project)) {
                setTransferStatus(MyMessageBundle.message("adb.device.explorerUnavailable"), null)
            }
        }
        val explorerRow = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.device.pullHint")), GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                anchor = GridBagConstraints.CENTER
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.emptyInsets()
            })
            add(openExplorerBtn, GridBagConstraints().apply {
                gridx = 1
                gridy = 0
                anchor = GridBagConstraints.CENTER
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsLeft(buttonGap)
            })
        }
        body.add(explorerRow, GridBagConstraints().apply {
            gridx = 0
            gridy = 2
            gridwidth = 3
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })

        transferStatusLabel.font = JBUI.Fonts.smallFont()
        body.add(transferStatusLabel, GridBagConstraints().apply {
            gridx = 0
            gridy = 3
            gridwidth = 3
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        addSectionBody(section, body)
        addSection(section, row)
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
        saveBtn.applyWrapContentSize(accentHeight)
        saveBtn.addActionListener { onCommandSave?.invoke(commandField.text) }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.device.customHistory"))
        historyBtn.applyWrapContentSize(accentHeight)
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

        // Three fixed-width button columns flanked by four equal flexible spacers:
        // left margin = inter-column gaps = right margin = (contentWidth - 3 * buttonWidth) / 4.
        val columns = 3
        val buttonWidth = quickButtonWidth(buttons)
        for (spacerCol in 0..(columns * 2) step 2) {
            val spacer = JPanel()
            spacer.preferredSize = Dimension(0, 0)
            spacer.minimumSize = Dimension(0, 0)
            content.add(spacer, GridBagConstraints().apply {
                gridx = spacerCol; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 1.0
            })
        }
        for ((i, pair) in buttons.withIndex()) {
            addFixedButton(content, pair.first, buttonWidth, 1 + (i % columns) * 2, i / columns) { pair.second() }
        }

        addSectionBody(section, content)
        addSection(section, row)
    }

    /** Uniform button width that fits the widest label in the current button font. */
    private fun quickButtonWidth(buttons: List<Pair<String, () -> Unit>>): Int {
        val sample = AccentButton("")
        val metrics = sample.getFontMetrics(sample.font)
        val widest = buttons.maxOf { metrics.stringWidth(it.first) } + JBUI.scale(24)
        return maxOf(JBUI.scale(160), widest)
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

    private fun addFixedButton(
        section: JPanel, label: String, width: Int, col: Int, row: Int, action: () -> Unit
    ) {
        val btn = AccentButton(label)
        btn.preferredSize = Dimension(width, JBUI.scale(32))
        btn.addActionListener { action() }
        section.add(btn, GridBagConstraints().apply {
            gridx = col
            gridy = row
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.WEST
            weightx = 0.0
            // Horizontal gaps come from the four equal spacers, so no horizontal cell insets.
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, PanelStyle.ROW_GAP, 0)
        })
    }
}
