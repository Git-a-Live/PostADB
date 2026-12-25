package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.model.KeyCodes
import com.gitalive.ui.view.DeviceView
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.JBPanel
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.plaf.basic.BasicComboBoxEditor

/**
 * Device operations view: built-in quick commands, file transfer, key events
 * (dpad / system keys / manual key entry) and text sending.
 */
class DevicePanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null
    override var onPushFile: ((String, String) -> Unit)? = null
    override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
    override var onCancelDirectoryListings: (() -> Unit)? = null
    override var onKeyClick: ((Int) -> Unit)? = null
    override var onManualKeySend: ((String) -> Unit)? = null
    override var onTextSend: ((String) -> Unit)? = null
    override var onKeyCompletionQuery: ((String) -> List<String>)? = null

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
    private val pushDirCombo = ComboBox<String>(DefaultComboBoxModel(PUSH_DIR_PRESETS)).applyWrapContentWidth()
    private val quickCommandStatusLabel = JLabel(" ")
    private val transferStatusLabel = JLabel(" ")
    private val inputCombo = ComboBox<String>(DefaultComboBoxModel())
    private val keyField = TextFieldWithCompletion(
        project,
        object : TextFieldCompletionProvider(true) {
            override fun addCompletionVariants(
                text: String, offset: Int, prefix: String, result: CompletionResultSet
            ) {
                val query = text.trim()
                val allMatcher = result.withPrefixMatcher(PlainPrefixMatcher(""))
                onKeyCompletionQuery?.invoke(query).orEmpty()
                    .forEach { variant ->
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

            override fun applyPrefixMatcher(
                result: CompletionResultSet, prefix: String
            ): CompletionResultSet = result.withPrefixMatcher(PlainPrefixMatcher(""))
        },
        "",
        true,
        true,
        false
    )
    private var dirTreePopup: DeviceDirectoryTreePopup? = null

    private class HintComboBoxEditor : BasicComboBoxEditor() {
        override fun createEditorComponent(): JBTextField = JBTextField()
    }

    init {
        add(createVerticalScroll(content), BorderLayout.CENTER)
        configurePushFileField()
        keyField.setPlaceholder(MyMessageBundle.message("adb.remote.keyHint"))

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
            MyMessageBundle.message("adb.dev.tempRoot") to { onQuickCommand?.invoke(ADB_ROOT_COMMAND) },
            MyMessageBundle.message("adb.dev.remountRw") to { onQuickCommand?.invoke(ADB_REMOUNT_COMMAND) }
        ))
        addFileTransferSection(row++)
        addSection(createKeyEventsSection(), row++)
        addSection(createTextSection(), row)
    }

    override fun showHistory(records: List<String>) {
        val model = DefaultComboBoxModel<String>()
        records.forEach { model.addElement(it) }
        inputCombo.model = model
    }

    override fun clearTextInput() {
        inputCombo.editor.item = ""
    }

    override fun setQuickCommandStatus(message: String, tooltip: String?) {
        quickCommandStatusLabel.text = message
        quickCommandStatusLabel.toolTipText = htmlTooltip(tooltip)
    }

    override fun setTransferStatus(message: String, tooltip: String?) {
        transferStatusLabel.text = message
        transferStatusLabel.toolTipText = htmlTooltip(tooltip)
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

    private fun createKeyEventsSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.keyEvents"))

        val body = JBPanel<JBPanel<*>>(GridBagLayout())
        val bodyGbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.WEST
            insets = JBUI.insetsBottom(PanelStyle.BLOCK_GAP)
        }
        body.add(createDpad(), bodyGbc.apply { gridy = 0 })
        body.add(createSystemKeys(), bodyGbc.apply { gridy = 1; insets = JBUI.emptyInsets() })

        val gbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        }
        section.add(body, gbc.apply { gridy = 0 })
        section.add(createManualKeyRow(), gbc.apply { gridy = 1 })
        return section
    }

    private fun createTextSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.textTitle"))

        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.text.label")), BorderLayout.WEST)

        val textEditor = HintComboBoxEditor()
        (textEditor.editorComponent as? JBTextField)?.emptyText?.text =
            MyMessageBundle.message("adb.remote.textHint")
        inputCombo.setEditor(textEditor)
        inputCombo.isEditable = true
        row.add(inputCombo, BorderLayout.CENTER)

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.text.send"))
        sendBtn.addActionListener { onTextSend?.invoke(inputCombo.editor.item?.toString() ?: "") }
        row.add(sendBtn, BorderLayout.EAST)

        section.add(row, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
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

    private fun createDpad(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        val gbc = GridBagConstraints()
        addKey(panel, gbc, "▲", KeyCodes.DPAD_UP, 1, 0)
        addKey(panel, gbc, "◀", KeyCodes.DPAD_LEFT, 0, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.ok"), KeyCodes.DPAD_CENTER, 1, 1)
        addKey(panel, gbc, "▶", KeyCodes.DPAD_RIGHT, 2, 1)
        addKey(panel, gbc, "▼", KeyCodes.DPAD_DOWN, 1, 2)
        return panel
    }

    private fun createSystemKeys(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        val gbc = GridBagConstraints()
        addKey(panel, gbc, MyMessageBundle.message("adb.key.back"), KeyCodes.BACK, 0, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.home"), KeyCodes.HOME, 1, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.menu"), KeyCodes.MENU, 2, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.volDown"), KeyCodes.VOLUME_DOWN, 0, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.del"), KeyCodes.DEL, 1, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.volUp"), KeyCodes.VOLUME_UP, 2, 1)
        return panel
    }

    private fun createManualKeyRow(): JPanel {
        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.remote.keyLabel")), BorderLayout.WEST)
        val height = JBUI.CurrentTheme.ComboBox.minimumSize().height + JBUI.scale(6)
        keyField.preferredSize = Dimension(JBUI.scale(200), height)
        row.add(keyField, BorderLayout.CENTER)
        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.remote.keySend"))
        sendBtn.addActionListener { onManualKeySend?.invoke(keyField.text) }
        row.add(sendBtn, BorderLayout.EAST)
        return row
    }

    private fun addKey(panel: JPanel, gbc: GridBagConstraints, label: String, keyCode: Int, x: Int, y: Int) {
        gbc.gridx = x
        gbc.gridy = y
        gbc.fill = GridBagConstraints.BOTH
        gbc.weightx = 0.0
        gbc.weighty = 1.0
        gbc.insets = JBUI.insets(
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP
        )
        val btn = AccentButton(label)
        btn.preferredSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.maximumSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.addActionListener { onKeyClick?.invoke(keyCode) }
        panel.add(btn, gbc)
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

        quickCommandStatusLabel.font = JBUI.Fonts.smallFont()
        content.add(quickCommandStatusLabel, GridBagConstraints().apply {
            gridx = 0
            gridy = (buttons.size + columns - 1) / columns
            gridwidth = columns * 2 + 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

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
