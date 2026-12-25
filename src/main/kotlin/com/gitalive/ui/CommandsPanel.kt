package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentCommand
import com.gitalive.domain.WmFields
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentExtra
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionFields
import com.gitalive.ui.view.CommandsView
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.datatransfer.StringSelection
import javax.swing.DefaultComboBoxModel
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Structured commands view: secondary tabs for Intent, Permission, Monkey, Deeplink
 * and Content Provider builders.
 */
class CommandsPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), CommandsView {

    companion object {
        private const val EXTRA_FIELD_COLUMNS = 10

        private fun intentCommandLabels(): Array<String> = IntentCommand.entries.map { command ->
            "${MyMessageBundle.message(IntentCommandCodec.commandLabelKey(command))}：${command.subcommand}"
        }.toTypedArray()
    }

    private fun extraFlagLabel(flag: String): String {
        val key = IntentCommandCodec.extraFlagLabelKey(flag) ?: return flag
        return "${MyMessageBundle.message(key)}：$flag"
    }

    override var onIntentSend: ((IntentFields) -> Unit)? = null
    override var onIntentCopy: ((IntentFields) -> Unit)? = null
    override var onIntentHistory: (() -> Unit)? = null
    override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkHistory: (() -> Unit)? = null
    override var onMonkeyRun: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyStop: (() -> Unit)? = null
    override var onMonkeyCopy: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyHistory: (() -> Unit)? = null
    override var onContentRun: ((ContentFields) -> Unit)?
        get() = contentSection.onRun
        set(value) { contentSection.onRun = value }
    override var onContentCopy: ((ContentFields) -> Unit)?
        get() = contentSection.onCopy
        set(value) { contentSection.onCopy = value }
    override var onContentHistory: (() -> Unit)?
        get() = contentSection.onHistory
        set(value) { contentSection.onHistory = value }
    override var onPermissionRun: ((PermissionFields) -> Unit)?
        get() = permissionSection.onRun
        set(value) { permissionSection.onRun = value }
    override var onPermissionCopy: ((PermissionFields) -> Unit)?
        get() = permissionSection.onCopy
        set(value) { permissionSection.onCopy = value }
    override var onPermissionHistory: (() -> Unit)?
        get() = permissionSection.onHistory
        set(value) { permissionSection.onHistory = value }
    override var onInputRun: ((InputFields) -> Unit)?
        get() = inputSection.onRun
        set(value) { inputSection.onRun = value }
    override var onInputCopy: ((InputFields) -> Unit)?
        get() = inputSection.onCopy
        set(value) { inputSection.onCopy = value }
    override var onInputHistory: (() -> Unit)?
        get() = inputSection.onHistory
        set(value) { inputSection.onHistory = value }
    override var onWmRun: ((WmFields) -> Unit)?
        get() = wmSection.onRun
        set(value) { wmSection.onRun = value }
    override var onWmCopy: ((WmFields) -> Unit)?
        get() = wmSection.onCopy
        set(value) { wmSection.onCopy = value }
    override var onWmHistory: (() -> Unit)?
        get() = wmSection.onHistory
        set(value) { wmSection.onHistory = value }

    private val tabs = JBTabbedPane()
    private val contentSection = ContentSection(project)
    private val permissionSection = PermissionSection(project)
    private val inputSection = InputSection(project)
    private val wmSection = WmSection(project)
    private val intentTypeCombo = ComboBox(DefaultComboBoxModel(intentCommandLabels())).applyWrapContentWidth()
    private val intentActionField = HistoryFields.stored(HistoryFields.Keys.INTENT_ACTION, "adb.intent.actionHint")
    private val intentDataField = HistoryFields.stored(HistoryFields.Keys.INTENT_DATA, "adb.intent.dataHint")
    private val intentMimeField = HistoryFields.stored(HistoryFields.Keys.INTENT_MIME, "adb.intent.mimeHint")
    private val intentCategoryField = HistoryFields.stored(HistoryFields.Keys.INTENT_CATEGORY, "adb.intent.categoryHint")
    private val intentComponentField = HistoryFields.stored(HistoryFields.Keys.INTENT_COMPONENT, "adb.intent.componentHint")
    private val intentPackageField = HistoryFields.stored(HistoryFields.Keys.INTENT_PACKAGE, "adb.intent.packageHint")
    private val intentFlagsField = HistoryFields.stored(HistoryFields.Keys.INTENT_FLAGS, "adb.intent.flagsHint")
    private val intentOptionsField = HistoryFields.stored(HistoryFields.Keys.INTENT_OPTIONS, "adb.intent.optionsHint")
    private val intentDisplayField = HistoryFields.stored(HistoryFields.Keys.DISPLAY_ID, "adb.intent.displayHint", 6)
    private val extrasRows = mutableListOf<ExtraRow>()
    private val extrasRowsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private var removeExtraButton: AccentButton? = null

    private class ExtraRow(
        val typeCombo: ComboBox<String>,
        val keyField: TextFieldWithStoredHistory,
        val valueField: TextFieldWithStoredHistory,
    )

    private val actionField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_ACTION,
        "adb.deeplink.actionHint"
    ).apply { text = DeeplinkCommandCodec.ACTION_VIEW }
    private val schemeField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_SCHEME,
        "adb.deeplink.schemeHint",
        columns = 8
    )
    private val hostField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_HOST,
        "adb.deeplink.hostHint",
        columns = 12
    )
    private val pathField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_PATH,
        "adb.deeplink.pathHint",
        columns = 12
    )
    private val queryField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_QUERY,
        "adb.deeplink.queryHint",
        columns = 14
    )
    private val deeplinkDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID,
        "adb.deeplink.displayHint",
        columns = 6
    )
    private val monkeyPackageField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_PACKAGE,
        "adb.monkey.packageHint"
    )
    private val monkeyCountField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_COUNT,
        "adb.monkey.countHint"
    ).apply { text = MonkeyCommandCodec.DEFAULT_EVENT_COUNT }
    private val monkeySeedField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_SEED,
        "adb.monkey.seedHint"
    )
    private val monkeyThrottleField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_THROTTLE,
        "adb.monkey.throttleHint"
    )
    private val monkeyVerbosityCombo = ComboBox(arrayOf(
        MyMessageBundle.message("adb.monkey.verbosityLabel0"),
        MyMessageBundle.message("adb.monkey.verbosityLabel1"),
        MyMessageBundle.message("adb.monkey.verbosityLabel2"),
        MyMessageBundle.message("adb.monkey.verbosityLabel3")
    )).applyWrapContentWidth().apply {
        selectedIndex = 1
    }
    private val monkeyIgnoreCrashesCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreCrashes"))
    private val monkeyIgnoreTimeoutsCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreTimeouts"))
    private val monkeyOptionsField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_OPTIONS,
        "adb.monkey.optionsHint"
    )
    init {
        addExtraRow()
        addSectionTab("adb.intent.title") { createIntentSection() }
        addSectionTab("adb.permission.title") { permissionSection.component }
        addSectionTab("adb.monkey.title") { createMonkeySection() }
        addSectionTab("adb.tab.deeplink") { createDeeplinkSection() }
        addSectionTab("adb.input.title") { inputSection.component }
        addSectionTab("adb.wm.title") { wmSection.component }
        addSectionTab("adb.content.title") { contentSection.component }
        add(tabs, BorderLayout.CENTER)
    }

    private fun addSectionTab(titleKey: String, create: () -> JComponent) {
        val wrapper = ScrollableContentPanel().apply {
            add(create(), GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
        }
        tabs.addTab(MyMessageBundle.message(titleKey), createVerticalScroll(wrapper))
    }

    override fun showResultDialog(title: String, summary: String, output: String) {
        CommandResultDialog(project, title, summary, output).show()
    }

    override fun setContentFields(fields: ContentFields) = contentSection.setFields(fields)

    override fun showContentHistory(history: List<String>, onPick: (String) -> Unit) =
        contentSection.showHistory(history, onPick)

    override fun setPermissionFields(fields: PermissionFields) = permissionSection.setFields(fields)

    override fun showPermissionHistory(history: List<String>, onPick: (String) -> Unit) =
        permissionSection.showHistory(history, onPick)

    override fun setInputFields(fields: InputFields) = inputSection.setFields(fields)

    override fun showInputHistory(history: List<String>, onPick: (String) -> Unit) =
        inputSection.showHistory(history, onPick)

    override fun setWmFields(fields: WmFields) = wmSection.setFields(fields)

    override fun showWmHistory(history: List<String>, onPick: (String) -> Unit) =
        wmSection.showHistory(history, onPick)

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
        intentDisplayField.text = fields.displayId
        extrasRows.clear()
        fields.extras.ifEmpty { listOf(IntentExtra()) }
            .forEachIndexed { index, extra -> extrasRows += createExtraRow(extra, index) }
        rebuildExtrasPanel()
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

    private fun recordIntentHistory() {
        HistoryFields.record(intentActionField)
        HistoryFields.record(intentDataField)
        HistoryFields.record(intentMimeField)
        HistoryFields.record(intentCategoryField)
        HistoryFields.record(intentComponentField)
        HistoryFields.record(intentPackageField)
        HistoryFields.record(intentFlagsField)
        HistoryFields.record(intentOptionsField)
        HistoryFields.record(intentDisplayField)
        extrasRows.forEach { row ->
            HistoryFields.record(row.keyField)
            HistoryFields.record(row.valueField)
        }
    }

    private fun currentIntentFields(): IntentFields {
        val command = IntentCommand.entries.getOrElse(intentTypeCombo.selectedIndex) { IntentCommand.BROADCAST }
        val extras = extrasRows.map { row ->
            IntentExtra(
                flag = IntentCommandCodec.flagFromLabel(row.typeCombo.selectedItem?.toString().orEmpty()),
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
            displayId = intentDisplayField.text.trim(),
        )
    }

    private fun createExtraRow(extra: IntentExtra, index: Int): ExtraRow {
        val flag = extra.flag.trim().ifEmpty { IntentCommandCodec.DEFAULT_EXTRA_FLAG }
        val extraFlags = IntentCommandCodec.EXTRA_FLAGS.toTypedArray()
        val labels = extraFlags.map { extraFlagLabel(it) }
        val flagsWithCustom = if (flag in IntentCommandCodec.EXTRA_FLAGS) labels else labels + flag
        val typeCombo: ComboBox<String> = ComboBox<String>(DefaultComboBoxModel(flagsWithCustom.toTypedArray())).apply {
            selectedItem = if (flag in IntentCommandCodec.EXTRA_FLAGS) extraFlagLabel(flag) else flag
        }
        typeCombo.applyWrapContentWidth()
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

    override fun setDeeplinkFields(fields: DeeplinkFields) {
        actionField.text = fields.action
        schemeField.text = fields.scheme
        hostField.text = fields.host
        pathField.text = fields.path
        queryField.text = fields.query
        deeplinkDisplayField.text = fields.displayId
    }

    override fun copyToClipboard(text: String) {
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.deeplink.historyTitle"),
            MyMessageBundle.message("adb.deeplink.historyEmpty"),
            history,
            onPick
        ).show()
    }

    private fun recordDeeplinkHistory() {
        HistoryFields.record(actionField)
        HistoryFields.record(schemeField)
        HistoryFields.record(hostField)
        HistoryFields.record(pathField)
        HistoryFields.record(queryField)
        HistoryFields.record(deeplinkDisplayField)
    }

    private fun currentDeeplinkFields() = DeeplinkFields(
        action = actionField.text,
        scheme = schemeField.text,
        host = hostField.text,
        path = pathField.text,
        query = queryField.text,
        displayId = deeplinkDisplayField.text.trim()
    )

    override fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean) {
        monkeyIgnoreCrashesCheck.isSelected = ignoreCrashes
        monkeyIgnoreTimeoutsCheck.isSelected = ignoreTimeouts
    }

    override fun setMonkeyFields(fields: MonkeyFields) {
        monkeyPackageField.text = fields.packageName
        monkeyCountField.text = fields.eventCount
        monkeySeedField.text = fields.seed
        monkeyThrottleField.text = fields.throttle
        monkeyVerbosityCombo.selectedIndex = fields.verbosity.coerceIn(0, MonkeyCommandCodec.MAX_VERBOSITY)
        monkeyIgnoreCrashesCheck.isSelected = fields.ignoreCrashes
        monkeyIgnoreTimeoutsCheck.isSelected = fields.ignoreTimeouts
        monkeyOptionsField.text = fields.options
    }

    override fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.monkey.historyTitle"),
            MyMessageBundle.message("adb.monkey.historyEmpty"),
            history,
            onPick
        ).show()
    }

    private fun recordMonkeyHistory() {
        HistoryFields.record(monkeyPackageField)
        HistoryFields.record(monkeyCountField)
        HistoryFields.record(monkeySeedField)
        HistoryFields.record(monkeyThrottleField)
        HistoryFields.record(monkeyOptionsField)
    }

    private fun currentMonkeyFields() = MonkeyFields(
        packageName = monkeyPackageField.text.trim(),
        eventCount = monkeyCountField.text.trim(),
        seed = monkeySeedField.text.trim(),
        throttle = monkeyThrottleField.text.trim(),
        verbosity = monkeyVerbosityCombo.selectedIndex.coerceIn(0, MonkeyCommandCodec.MAX_VERBOSITY),
        ignoreCrashes = monkeyIgnoreCrashesCheck.isSelected,
        ignoreTimeouts = monkeyIgnoreTimeoutsCheck.isSelected,
        options = monkeyOptionsField.text.trim(),
    )

    private fun createIntentSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        val body = JBPanel<JBPanel<*>>(GridBagLayout())
        val rowGap = PanelStyle.ROW_GAP
        val controlHeight = intentTypeCombo.preferredSize.height
        val outlineInset = PrimaryButton.outlineInsetPx()
        val fieldVisualInset = intentActionField.insets.left.coerceAtLeast(0)
        val visibleControlHeight = (controlHeight - 2 * fieldVisualInset).coerceAtLeast(JBUI.scale(16))
        val buttonGap = JBUI.scale(6)

        fun labeledRow(label: String, y: Int) {
            body.add(PanelStyle.leftLabel(label), GridBagConstraints().apply {
                gridx = 0; gridy = y; gridwidth = 1
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(0, 0, rowGap, PanelStyle.CONTROL_GAP)
            })
        }
        fun field(f: JComponent, y: Int) {
            body.add(f, GridBagConstraints().apply {
                gridx = 1; gridy = y; gridwidth = 3
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(rowGap)
            })
        }

        var y = 0
        labeledRow(MyMessageBundle.message("adb.intent.typeLabel"), y)
        body.add(intentTypeCombo, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            fill = GridBagConstraints.HORIZONTAL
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

        val displayLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.intent.displayLabel"))
        body.add(displayLabel, GridBagConstraints().apply {
            gridx = 0; gridy = y; gridwidth = 1
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(0, 0, rowGap, PanelStyle.CONTROL_GAP)
        })
        body.add(intentDisplayField, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(rowGap)
        })
        fun updateIntentDisplayVisibility() {
            val isStart = IntentCommand.entries.getOrElse(intentTypeCombo.selectedIndex) { IntentCommand.BROADCAST } ==
                IntentCommand.START
            displayLabel.isVisible = isStart
            intentDisplayField.isVisible = isStart
            body.revalidate()
            body.repaint()
        }
        intentTypeCombo.addActionListener { updateIntentDisplayVisibility() }
        updateIntentDisplayVisibility()
        y++

        val extraLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.intent.extraLabel"))
        val extraLabelTop = ((controlHeight - extraLabel.preferredSize.height) / 2).coerceAtLeast(0)
        body.add(extraLabel, GridBagConstraints().apply {
            gridx = 0; gridy = y
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(extraLabelTop, 0, 0, PanelStyle.CONTROL_GAP)
        })
        body.add(extrasRowsPanel, GridBagConstraints().apply {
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
        val visibleRowGap = rowGap + 2 * fieldVisualInset
        body.add(extrasButtonsRow, GridBagConstraints().apply {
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
        val accentHeight = (sendBtn.preferredSize.height - 2 * outlineInset)
            .coerceAtLeast(JBUI.scale(16))
        val historyBtn = AccentButton(MyMessageBundle.message("adb.intent.history"))
        historyBtn.applyWrapContentSize(accentHeight)
        historyBtn.addActionListener { onIntentHistory?.invoke() }
        val copyBtn = AccentButton(MyMessageBundle.message("adb.intent.copy"))
        copyBtn.applyWrapContentSize(accentHeight)
        copyBtn.addActionListener {
            recordIntentHistory()
            onIntentCopy?.invoke(currentIntentFields())
        }
        val actionsRow = JBPanel<JBPanel<*>>(GridBagLayout())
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
        body.add(actionsRow, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 3
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 1.0
            insets = JBUI.insetsLeft(PanelStyle.CONTROL_GAP)
        })

        section.add(body, GridBagConstraints().apply {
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

    private fun createMonkeySection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        fun label(text: String, y: Int) {
            body.add(PanelStyle.leftLabel(text), GridBagConstraints().apply {
                gridx = 0; gridy = y; gridwidth = 1
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(
                    PanelStyle.CONTROL_GAP,
                    0,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.CONTROL_GAP
                )
            })
        }
        fun field(f: JComponent, y: Int) {
            body.add(f, GridBagConstraints().apply {
                gridx = 1; gridy = y; gridwidth = 1
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(
                    PanelStyle.CONTROL_GAP,
                    PanelStyle.CONTROL_GAP,
                    PanelStyle.SECTION_PADDING,
                    0
                )
            })
        }

        var rowIndex = 0
        label(MyMessageBundle.message("adb.monkey.packageLabel"), rowIndex); field(monkeyPackageField, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.countLabel"), rowIndex); field(monkeyCountField, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.seedLabel"), rowIndex); field(monkeySeedField, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.throttleLabel"), rowIndex); field(monkeyThrottleField, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.verbosityLabel"), rowIndex); field(monkeyVerbosityCombo, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.flagsLabel"), rowIndex)
        val flagsRow = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, JBUI.scale(12), 0)).apply {
            add(monkeyIgnoreCrashesCheck)
            add(monkeyIgnoreTimeoutsCheck)
        }
        field(flagsRow, rowIndex++)
        label(MyMessageBundle.message("adb.monkey.optionsLabel"), rowIndex); field(monkeyOptionsField, rowIndex++)

        val runBtn = PrimaryButton(MyMessageBundle.message("adb.monkey.run"))
        runBtn.addActionListener {
            recordMonkeyHistory()
            onMonkeyRun?.invoke(currentMonkeyFields())
        }
        val accentHeight = (runBtn.preferredSize.height - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))
        val copyBtn = AccentButton(MyMessageBundle.message("adb.monkey.copy"))
        copyBtn.applyWrapContentSize(accentHeight)
        copyBtn.addActionListener {
            recordMonkeyHistory()
            onMonkeyCopy?.invoke(currentMonkeyFields())
        }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.monkey.history"))
        historyBtn.applyWrapContentSize(accentHeight)
        historyBtn.addActionListener { onMonkeyHistory?.invoke() }
        val stopBtn = AccentButton(MyMessageBundle.message("adb.monkey.stop"))
        stopBtn.applyWrapContentSize(accentHeight)
        stopBtn.addActionListener { onMonkeyStop?.invoke() }

        val buttonGap = JBUI.scale(6)
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx()).coerceAtLeast(JBUI.scale(2))
        val actionsRow = JBPanel<JBPanel<*>>(GridBagLayout())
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
            insets = JBUI.insetsRight(buttonGap)
        })
        actionsRow.add(stopBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(accentToPrimaryGap)
        })
        actionsRow.add(runBtn, GridBagConstraints().apply {
            gridx = 3; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        body.add(actionsRow, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                0
            )
        })

        section.add(body, GridBagConstraints().apply {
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

    private fun createDeeplinkSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        fun label(text: String, y: Int) {
            body.add(PanelStyle.leftLabel(text), GridBagConstraints().apply {
                gridx = 0; gridy = y; gridwidth = 1
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(
                    PanelStyle.CONTROL_GAP,
                    0,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.CONTROL_GAP
                )
            })
        }
        fun field(f: JComponent, y: Int) {
            body.add(f, GridBagConstraints().apply {
                gridx = 1; gridy = y; gridwidth = 1
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(
                    PanelStyle.CONTROL_GAP,
                    PanelStyle.CONTROL_GAP,
                    PanelStyle.SECTION_PADDING,
                    0
                )
            })
        }

        var rowIndex = 0
        label(MyMessageBundle.message("adb.deeplink.actionLabel"), rowIndex); field(actionField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.schemeLabel"), rowIndex); field(schemeField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.hostLabel"), rowIndex); field(hostField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.pathLabel"), rowIndex); field(pathField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.queryLabel"), rowIndex); field(queryField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.displayLabel"), rowIndex); field(deeplinkDisplayField, rowIndex++)

        val goBtn = PrimaryButton(MyMessageBundle.message("adb.deeplink.go"))
        goBtn.addActionListener {
            recordDeeplinkHistory()
            onDeeplinkGo?.invoke(currentDeeplinkFields())
        }
        val accentHeight = (goBtn.preferredSize.height - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))
        val copyBtn = AccentButton(MyMessageBundle.message("adb.deeplink.copy"))
        copyBtn.applyWrapContentSize(accentHeight)
        copyBtn.addActionListener {
            recordDeeplinkHistory()
            onDeeplinkCopy?.invoke(currentDeeplinkFields())
        }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.deeplink.history"))
        historyBtn.applyWrapContentSize(accentHeight)
        historyBtn.addActionListener { onDeeplinkHistory?.invoke() }

        val buttonGap = JBUI.scale(6)
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx()).coerceAtLeast(JBUI.scale(2))
        val actionsRow = JBPanel<JBPanel<*>>(GridBagLayout())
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
        actionsRow.add(goBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        body.add(actionsRow, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                0
            )
        })

        section.add(body, GridBagConstraints().apply {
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
}
