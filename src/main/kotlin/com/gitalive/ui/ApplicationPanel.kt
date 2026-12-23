package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.IntentCommand
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentExtra
import com.gitalive.domain.IntentFields
import com.gitalive.ui.view.ApplicationView
import com.intellij.ide.setToolTipText
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.JBColor
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import javax.swing.BorderFactory
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListModel
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.TransferHandler
import javax.swing.TransferHandler.TransferSupport
import javax.swing.UIManager

/**
 * Application management view: install APK, package selection (device list / search / history), actions.
 */
class ApplicationPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), ApplicationView {

    companion object {
        private const val APK_EXTENSION = "apk"
        private const val EXTRA_FIELD_COLUMNS = 10

        private val INTENT_COMMAND_LABELS: Array<String> = IntentCommand.entries.map { command ->
            MyMessageBundle.message(
                when (command) {
                    IntentCommand.BROADCAST -> "adb.intent.type.broadcast"
                    IntentCommand.START -> "adb.intent.type.start"
                    IntentCommand.START_SERVICE -> "adb.intent.type.startService"
                    IntentCommand.START_FOREGROUND_SERVICE -> "adb.intent.type.startForegroundService"
                }
            )
        }.toTypedArray()
    }

    override var onInstall: ((String) -> Unit)? = null
    override var onLoadPackages: (() -> Unit)? = null
    override var onStartApp: ((String) -> Unit)? = null
    override var onForceStopApp: ((String) -> Unit)? = null
    override var onWipeData: ((String) -> Unit)? = null
    override var onUninstallApp: ((String) -> Unit)? = null
    override var onIntentSend: ((IntentFields) -> Unit)? = null
    override var onIntentCopy: ((IntentFields) -> Unit)? = null
    override var onIntentHistory: (() -> Unit)? = null

    private val packageCombo = ComboBox<String>(DefaultComboBoxModel())
    private val apkField = TextFieldWithHistoryWithBrowseButton()
    private val listModel = DefaultListModel<String>()
    private val pkgList = JBList(listModel)
    private val statusLabel = JLabel(" ")
    private val installStatusLabel = JLabel(" ")
    private val intentStatusLabel = JLabel(" ")

    // Generic intent section fields
    private val intentTypeCombo = ComboBox<String>(DefaultComboBoxModel(INTENT_COMMAND_LABELS))
    private val intentActionField = HistoryFields.stored(HistoryFields.Keys.INTENT_ACTION, "adb.intent.actionHint")
    private val intentDataField = HistoryFields.stored(HistoryFields.Keys.INTENT_DATA, "adb.intent.dataHint")
    private val intentMimeField = HistoryFields.stored(HistoryFields.Keys.INTENT_MIME, "adb.intent.mimeHint")
    private val intentCategoryField = HistoryFields.stored(HistoryFields.Keys.INTENT_CATEGORY, "adb.intent.categoryHint")
    private val intentComponentField = HistoryFields.stored(HistoryFields.Keys.INTENT_COMPONENT, "adb.intent.componentHint")
    private val intentPackageField = HistoryFields.stored(HistoryFields.Keys.INTENT_PACKAGE, "adb.intent.packageHint")
    private val intentFlagsField = HistoryFields.stored(HistoryFields.Keys.INTENT_FLAGS, "adb.intent.flagsHint")
    private val intentOptionsField = HistoryFields.stored(HistoryFields.Keys.INTENT_OPTIONS, "adb.intent.optionsHint")
    private val extrasRows = mutableListOf<ExtraRow>()
    private val extrasRowsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private var removeExtraButton: AccentButton? = null

    private class ExtraRow(
        val typeCombo: ComboBox<String>,
        val keyField: TextFieldWithStoredHistory,
        val valueField: TextFieldWithStoredHistory,
    )

    init {
        packageCombo.isEditable = true
        packageCombo.preferredSize = Dimension(280, packageCombo.preferredSize.height)
        intentTypeCombo.preferredSize = Dimension(JBUI.scale(220), intentTypeCombo.preferredSize.height)
        HistoryFields.configureStoredInPlace(
            apkField.childComponent,
            HistoryFields.Keys.APP_APK,
            "adb.app.apkHint",
            columns = 24
        )

        val content = ScrollableContentPanel()
        fun addRow(section: JPanel, row: Int, last: Boolean) {
            content.add(section, GridBagConstraints().apply {
                gridx = 0; this.gridy = row
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.SECTION_PADDING,
                    if (last) PanelStyle.SECTION_PADDING else PanelStyle.SECTION_GAP,
                    PanelStyle.SECTION_PADDING
                )
            })
        }
        addRow(createInstallSection(), 0, false)
        addRow(createPackageSection(), 1, false)
        addExtraRow()
        addRow(createIntentSection(), 2, true)
        add(createVerticalScroll(content), BorderLayout.CENTER)
    }

    override fun setInstallStatus(message: String, tooltip: String?) {
        installStatusLabel.text = message
        installStatusLabel.setToolTipText(tooltip?.let { HtmlChunk.text(it) })
    }

    override fun setStatus(message: String) {
        statusLabel.text = message
    }

    override fun setPackages(packages: List<String>) {
        packages.forEach { listModel.addElement(it) }
    }

    override fun clearPackages() {
        listModel.clear()
    }

    override fun setPackageHistory(history: List<String>) {
        val model = DefaultComboBoxModel<String>()
        history.forEach { model.addElement(it) }
        packageCombo.model = model
    }

    override fun setIntentStatus(message: String, tooltip: String?) {
        intentStatusLabel.text = message
        intentStatusLabel.setToolTipText(tooltip?.let { HtmlChunk.text(it) })
    }

    override fun setIntentFields(fields: IntentFields) {
        intentTypeCombo.selectedIndex = fields.command.ordinal
        intentActionField.text = fields.action
        intentDataField.text = fields.data
        intentMimeField.text = fields.mimeType
        intentCategoryField.text = fields.category
        intentComponentField.text = fields.component
        intentPackageField.text = fields.packageName
        intentFlagsField.text = fields.flags
        intentOptionsField.text = fields.options
        extrasRows.clear()
        fields.extras.ifEmpty { listOf(IntentExtra()) }
            .forEachIndexed { index, extra -> extrasRows += createExtraRow(extra, index) }
        rebuildExtrasPanel()
    }

    override fun copyToClipboard(text: String) {
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    override fun showIntentHistory(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.intent.historyTitle"),
            MyMessageBundle.message("adb.intent.historyEmpty"),
            history,
            onPick
        ).show()
    }

    private fun currentPackageText(): String {
        val text = packageCombo.editor.item?.toString()?.trim() ?: ""
        if (text.isNotEmpty()) return text
        return packageCombo.selectedItem?.toString()?.trim() ?: ""
    }

    private fun recordIntentHistory() {
        HistoryFields.record(intentActionField)
        HistoryFields.record(intentDataField)
        HistoryFields.record(intentMimeField)
        HistoryFields.record(intentCategoryField)
        HistoryFields.record(intentComponentField)
        HistoryFields.record(intentPackageField)
        HistoryFields.record(intentFlagsField)
        HistoryFields.record(intentOptionsField)
        extrasRows.forEach { row ->
            HistoryFields.record(row.keyField)
            HistoryFields.record(row.valueField)
        }
    }

    private fun currentIntentFields(): IntentFields {
        val command = IntentCommand.entries.getOrElse(intentTypeCombo.selectedIndex) { IntentCommand.BROADCAST }
        val extras = extrasRows.map { row ->
            IntentExtra(
                flag = row.typeCombo.selectedItem?.toString()?.trim().orEmpty(),
                key = row.keyField.text.trim(),
                value = row.valueField.text.trim(),
            )
        }
        return IntentFields(
            command = command,
            action = intentActionField.text.trim(),
            data = intentDataField.text.trim(),
            mimeType = intentMimeField.text.trim(),
            category = intentCategoryField.text.trim(),
            component = intentComponentField.text.trim(),
            packageName = intentPackageField.text.trim(),
            flags = intentFlagsField.text.trim(),
            options = intentOptionsField.text.trim(),
            extras = extras,
        )
    }

    private fun createExtraRow(extra: IntentExtra, index: Int): ExtraRow {
        val flag = extra.flag.trim().ifEmpty { IntentCommandCodec.DEFAULT_EXTRA_FLAG }
        val extraFlags = IntentCommandCodec.EXTRA_FLAGS.toTypedArray()
        val flagsWithCustom = if (flag in IntentCommandCodec.EXTRA_FLAGS) extraFlags else extraFlags + flag
        val typeCombo = ComboBox<String>(DefaultComboBoxModel(flagsWithCustom)).apply {
            selectedItem = flag
            preferredSize = Dimension(JBUI.scale(86), preferredSize.height)
        }
        val keyField = HistoryFields.stored(
            HistoryFields.Keys.intentExtraKey(index),
            "adb.intent.extraKeyHint",
            EXTRA_FIELD_COLUMNS
        ).apply { text = extra.key }
        val valueField = HistoryFields.stored(
            HistoryFields.Keys.intentExtraValue(index),
            "adb.intent.extraValueHint",
            EXTRA_FIELD_COLUMNS
        ).apply { text = extra.value }
        return ExtraRow(typeCombo, keyField, valueField)
    }

    private fun addExtraRow(extra: IntentExtra = IntentExtra()) {
        extrasRows += createExtraRow(extra, extrasRows.size)
        rebuildExtrasPanel()
    }

    private fun removeLastExtraRow() {
        if (extrasRows.size <= 1) return
        extrasRows.removeAt(extrasRows.lastIndex)
        rebuildExtrasPanel()
    }

    private fun rebuildExtrasPanel() {
        extrasRowsPanel.removeAll()
        extrasRows.forEachIndexed { index, row ->
            extrasRowsPanel.add(row.typeCombo, GridBagConstraints().apply {
                gridx = 0; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 0.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            extrasRowsPanel.add(row.keyField, GridBagConstraints().apply {
                gridx = 1; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            extrasRowsPanel.add(row.valueField, GridBagConstraints().apply {
                gridx = 2; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(PanelStyle.ROW_GAP)
            })
        }
        removeExtraButton?.isEnabled = extrasRows.size > 1
        extrasRowsPanel.revalidate()
        extrasRowsPanel.repaint()
    }

    private fun installFileDrop(field: TextFieldWithHistoryWithBrowseButton) {
        fun droppedFiles(support: TransferSupport): List<File>? {
            if (!support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return null
            return runCatching {
                support.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
            }.getOrNull()?.filterIsInstance<File>()
        }

        fun isApk(file: File): Boolean = file.isFile && file.extension.equals(APK_EXTENSION, ignoreCase = true)

        val textEditor = field.childComponent.textEditor
        val handler = object : TransferHandler() {
            // Only check the flavor here: some platforms refuse to materialize the file list
            // during drag-over. Extension validation happens strictly in importData.
            override fun canImport(support: TransferSupport): Boolean =
                support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)

            override fun importData(support: TransferSupport): Boolean {
                val file = droppedFiles(support)?.firstOrNull(::isApk) ?: return false
                val path = file.absolutePath
                UIUtil.invokeLaterIfNeeded {
                    field.text = path
                    textEditor.caretPosition = path.length
                }
                return true
            }
        }
        // Attach to the inner text field and the surrounding composite so drops land anywhere on the control.
        textEditor.transferHandler = handler
        field.transferHandler = handler
    }

    private fun createInstallSection(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        panel.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.app.install")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )
        apkField.preferredSize = Dimension(260, packageCombo.preferredSize.height)
        apkField.addActionListener {
            val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor(APK_EXTENSION)
                .withTitle(MyMessageBundle.message("adb.app.chooseApk"))
            FileChooser.chooseFile(descriptor, project, null)?.let { apkField.text = it.path }
        }
        installFileDrop(apkField)

        panel.add(apkField, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsRight(JBUI.scale(6))
        })
        val installBtn = PrimaryButton(MyMessageBundle.message("adb.app.installBtn"))
        installBtn.addActionListener {
            HistoryFields.record(apkField.childComponent, HistoryFields.Keys.APP_APK)
            onInstall?.invoke(apkField.text)
        }
        panel.add(installBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })

        val hint = PanelStyle.leftLabel(MyMessageBundle.message("adb.app.installDropHint"))
        hint.font = JBUI.Fonts.smallFont()
        hint.foreground = UIManager.getColor("Label.disabledForeground") ?: JBColor.GRAY
        panel.add(hint, GridBagConstraints().apply {
            gridx = 0; gridy = 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsTop(PanelStyle.ROW_GAP)
        })

        installStatusLabel.font = JBUI.Fonts.smallFont()
        panel.add(installStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = 1
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, JBUI.scale(6), 0, 0)
        })
        return panel
    }

    private fun createPackageSection(): JPanel {
        val panel = JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.SECTION_PADDING, PanelStyle.BLOCK_GAP))
        panel.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.app.actions")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )

        // Top: package input + load button
        val topBar = JBPanel<JBPanel<*>>(BorderLayout(6, 0))
        topBar.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.app.package")), BorderLayout.WEST)
        topBar.add(packageCombo, BorderLayout.CENTER)

        val loadBtn = PrimaryButton(MyMessageBundle.message("adb.app.loadPackages"))
        loadBtn.addActionListener { onLoadPackages?.invoke() }
        topBar.add(loadBtn, BorderLayout.EAST)
        panel.add(topBar, BorderLayout.NORTH)

        // Center: package list
        pkgList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        pkgList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    pkgList.selectedValue?.let { packageCombo.editor.item = it }
                }
            }
        })
        val scroll = JBScrollPane(pkgList)
        scroll.preferredSize = Dimension(JBUI.scale(300), JBUI.scale(140))
        panel.add(scroll, BorderLayout.CENTER)

        // Bottom: action buttons
        val btnPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        val buttons = listOf(
            MyMessageBundle.message("adb.app.start") to Runnable { onStartApp?.invoke(currentPackageText()) },
            MyMessageBundle.message("adb.app.forceStop") to Runnable { onForceStopApp?.invoke(currentPackageText()) },
            MyMessageBundle.message("adb.app.wipeData") to Runnable { onWipeData?.invoke(currentPackageText()) },
            MyMessageBundle.message("adb.app.uninstall") to Runnable { onUninstallApp?.invoke(currentPackageText()) }
        )
        // Equal-gap distribution: first/last buttons flush to section content edges,
        // spacers absorb equal shares of the remaining width so all gaps match.
        for ((i, pair) in buttons.withIndex()) {
            if (i > 0) {
                val spacer = JBPanel<JBPanel<*>>()
                spacer.preferredSize = Dimension(0, 0)
                spacer.minimumSize = Dimension(0, 0)
                btnPanel.add(spacer, GridBagConstraints().apply {
                    gridx = i * 2 - 1; gridy = 0
                    fill = GridBagConstraints.NONE
                    weightx = 1.0
                    insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.CONTROL_GAP, 0)
                })
            }
            val btn = AccentButton(pair.first)
            btn.preferredSize = Dimension(JBUI.scale(110), JBUI.scale(32))
            btn.addActionListener { pair.second.run() }
            btnPanel.add(btn, GridBagConstraints().apply {
                gridx = i * 2; gridy = 0
                fill = GridBagConstraints.NONE
                anchor = GridBagConstraints.CENTER
                weightx = 0.0
            })
        }
        // Bottom: action buttons + their operation result, kept inside this section
        statusLabel.font = JBUI.Fonts.smallFont()
        statusLabel.border = JBUI.Borders.emptyLeft(PanelStyle.LABEL_ALIGN_INSET)
        val bottom = JBPanel<JBPanel<*>>(BorderLayout(0, PanelStyle.ROW_GAP))
        bottom.add(btnPanel, BorderLayout.NORTH)
        bottom.add(statusLabel, BorderLayout.SOUTH)
        panel.add(bottom, BorderLayout.SOUTH)

        return panel
    }

    private fun createIntentSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.intent.title"))
        val content = JBPanel<JBPanel<*>>(GridBagLayout())
        val rowGap = PanelStyle.ROW_GAP
        val controlHeight = intentTypeCombo.preferredSize.height
        val outlineInset = PrimaryButton.outlineInsetPx()
        // Text controls paint their outline inset from component bounds; AccentButton paints at bounds.
        val fieldVisualInset = intentActionField.insets.left.coerceAtLeast(0)
        val visibleControlHeight = (controlHeight - 2 * fieldVisualInset).coerceAtLeast(JBUI.scale(16))
        val buttonGap = JBUI.scale(6)

        fun labeledRow(label: String, y: Int) {
            content.add(PanelStyle.leftLabel(label), GridBagConstraints().apply {
                gridx = 0; gridy = y; gridwidth = 1
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(0, 0, rowGap, PanelStyle.CONTROL_GAP)
            })
        }
        fun field(f: JComponent, y: Int) {
            content.add(f, GridBagConstraints().apply {
                gridx = 1; gridy = y; gridwidth = 3
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(rowGap)
            })
        }

        var y = 0
        labeledRow(MyMessageBundle.message("adb.intent.typeLabel"), y)
        content.add(intentTypeCombo, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 1.0
            insets = JBUI.insetsBottom(rowGap)
        })
        y++
        labeledRow(MyMessageBundle.message("adb.intent.actionLabel"), y); field(intentActionField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.dataLabel"), y); field(intentDataField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.mimeLabel"), y); field(intentMimeField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.categoryLabel"), y); field(intentCategoryField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.componentLabel"), y); field(intentComponentField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.packageLabel"), y); field(intentPackageField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.flagsLabel"), y); field(intentFlagsField, y); y++
        labeledRow(MyMessageBundle.message("adb.intent.optionsLabel"), y); field(intentOptionsField, y); y++

        val extraLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.intent.extraLabel"))
        val extraLabelTop = ((controlHeight - extraLabel.preferredSize.height) / 2).coerceAtLeast(0)
        content.add(extraLabel, GridBagConstraints().apply {
            gridx = 0; gridy = y
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(extraLabelTop, 0, 0, PanelStyle.CONTROL_GAP)
        })
        content.add(extrasRowsPanel, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })
        y++

        val addExtraBtn = AccentButton(MyMessageBundle.message("adb.intent.addExtra")).apply {
            toolTipText = MyMessageBundle.message("adb.intent.addExtraTooltip")
            preferredSize = Dimension(visibleControlHeight, visibleControlHeight)
            addActionListener { addExtraRow() }
        }
        val removeExtraBtn = AccentButton(MyMessageBundle.message("adb.intent.removeExtra")).apply {
            toolTipText = MyMessageBundle.message("adb.intent.removeExtraTooltip")
            preferredSize = Dimension(visibleControlHeight, visibleControlHeight)
            addActionListener { removeLastExtraRow() }
            isEnabled = extrasRows.size > 1
        }
        removeExtraButton = removeExtraBtn
        val extrasButtonsRow = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            add(addExtraBtn, GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsRight(buttonGap)
            })
            add(removeExtraBtn, GridBagConstraints().apply {
                gridx = 1; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.emptyInsets()
            })
        }
        // AccentButton paints at its bounds while text controls paint an inset outline; offset the
        // row by that inset and keep gaps equal to the visible field-to-field spacing.
        val visibleRowGap = rowGap + 2 * fieldVisualInset
        content.add(extrasButtonsRow, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(
                fieldVisualInset,
                fieldVisualInset,
                (visibleRowGap - outlineInset).coerceAtLeast(0),
                0
            )
        })
        y++

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.intent.send"))
        sendBtn.addActionListener {
            recordIntentHistory()
            onIntentSend?.invoke(currentIntentFields())
        }
        // AccentButton paints its frame over the full component bounds while PrimaryButton's
        // visible outline is inset by outlineInsetPx(); shrink Accent height so both visible
        // button heights match Send exactly.
        val accentHeight = (sendBtn.preferredSize.height - 2 * outlineInset)
            .coerceAtLeast(JBUI.scale(16))
        val historyBtn = AccentButton(MyMessageBundle.message("adb.intent.history"))
        historyBtn.preferredSize = Dimension(JBUI.scale(100), accentHeight)
        historyBtn.addActionListener { onIntentHistory?.invoke() }
        val copyBtn = AccentButton(MyMessageBundle.message("adb.intent.copy"))
        copyBtn.preferredSize = Dimension(JBUI.scale(90), accentHeight)
        copyBtn.addActionListener {
            recordIntentHistory()
            onIntentCopy?.invoke(currentIntentFields())
        }
        val actionsRow = JBPanel<JBPanel<*>>(GridBagLayout())
        // History/Accent draw their border at component bounds; Send's visible outline is inset
        // by outlineInsetPx(), so trim that amount from the History->Send component gap to make
        // both visible button gaps equal.
        val accentToPrimaryGap = (buttonGap - outlineInset).coerceAtLeast(JBUI.scale(2))
        actionsRow.add(copyBtn, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(buttonGap)
        })
        actionsRow.add(historyBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(accentToPrimaryGap)
        })
        actionsRow.add(sendBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        content.add(actionsRow, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 1.0
            insets = JBUI.insetsLeft(PanelStyle.CONTROL_GAP)
        })
        y++
        intentStatusLabel.font = JBUI.Fonts.smallFont()
        content.add(intentStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 1.0
            insets = JBUI.insets(
                (visibleRowGap - outlineInset).coerceAtLeast(0),
                PanelStyle.CONTROL_GAP,
                0,
                fieldVisualInset
            )
        })

        section.add(content, GridBagConstraints().apply {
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
}
