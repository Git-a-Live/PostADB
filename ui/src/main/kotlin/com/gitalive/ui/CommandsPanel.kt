package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.GlobalLabels
import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.DeeplinkQueryParam
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentCommand
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.WmFields
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentExtra
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.MonkeyOption
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.SettingsEntry
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.gitalive.ui.view.CommandsView
import com.gitalive.ui.view.KeyInputMode
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.ui.components.labels.LinkListener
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
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.InstallOption
import com.gitalive.domain.KeyEventOption
import com.gitalive.domain.PackageAction
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.PopupChooserBuilder
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.Consumer
import com.intellij.util.Function
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import java.awt.Component
import java.awt.Font
import java.io.File
import java.util.Locale
import javax.swing.DefaultListCellRenderer
import javax.swing.DefaultListModel
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.ScrollPaneConstants
import javax.swing.BorderFactory

/** Start offset of the whitespace-delimited token ending at [caret] in [text]. */
internal fun trailingKeyTokenStart(text: String, caret: Int): Int {
    val position = caret.coerceIn(0, text.length)
    return text.substring(0, position).indexOfLast { it.isWhitespace() } + 1
}

/** Text of the key token before [caret], used to filter key-combination completion candidates. */
internal fun keyCombinationQuery(text: String, caret: Int): String {
    val position = caret.coerceIn(0, text.length)
    return text.substring(trailingKeyTokenStart(text, position), position).trim()
}

/**
 * Replaces the whitespace-delimited token ending at [caret] in [text] with [token]
 * and returns the resulting text plus the new caret offset.
 */
internal fun replaceTrailingKeyToken(text: String, caret: Int, token: String): Pair<String, Int> {
    val position = caret.coerceIn(0, text.length)
    val before = text.substring(0, position)
    val after = text.substring(position)
    val tokenStart = trailingKeyTokenStart(text, caret)
    return (before.substring(0, tokenStart) + token + after) to (tokenStart + token.length)
}

/**
 * Structured commands view: secondary tabs for Intent, Permission, Monkey, Deeplink,
 * Input (gestures, key events and text), Wm, Content, plus Install, Operations and
 * File Transfer moved from the former common operations tab.
 */
class CommandsPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), CommandsView {

    companion object {
        private const val EXTRA_FIELD_COLUMNS = 10
        private const val QUERY_FIELD_COLUMNS = 12
        private const val MONKEY_OPTION_FIELD_COLUMNS = 10
        private const val TEXT_AREA_ROWS = 5

        private val INSTALL_EXTENSIONS = arrayOf("apk", "apkm", "apks", "aab")

        private val PUSH_DIR_PRESETS = arrayOf(
            "/sdcard/",
            "/sdcard/Download/",
            "/sdcard/Documents/",
            "/sdcard/DCIM/",
            "/data/local/tmp/"
        )

        private fun intentCommandLabels(): Array<String> = IntentCommand.entries.map { command ->
            "${MyMessageBundle.message(IntentCommandCodec.commandLabelKey(command))}：${command.subcommand}"
        }.toTypedArray()
    }

    override var onInstall: ((String, String, String) -> Unit)? = null
    override var onLoadPackages: (() -> Unit)? = null
    override var onPackageAction: ((PackageAction, String, String) -> Unit)? = null
    override var onPushFile: ((String, String) -> Unit)? = null
    override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
    override var onCancelDirectoryListings: (() -> Unit)? = null
    override var onKeySend: ((KeyInputFields) -> Unit)? = null
    override var onKeyCopy: ((KeyInputFields) -> Unit)? = null
    override var onKeyHistory: (() -> Unit)? = null
    override var onTextSend: ((String, String) -> Unit)? = null
    override var onKeyCompletionQuery: ((KeyInputMode, String) -> List<String>)? = null

    private val packageCombo = ComboBox<String>(DefaultComboBoxModel())
    private val actionCombo = ComboBox(PackageAction.entries.map { it.label() }.toTypedArray())
    private val actionUserField = HistoryFields.stored(
        HistoryFields.Keys.PACKAGE_ACTION_USER, hint("adb.app.userHint"), 5
    ).apply { text = "0" }
    private val apkField = TextFieldWithHistoryWithBrowseButton()
    private val installUserField = HistoryFields.stored(
        HistoryFields.Keys.APP_INSTALL_USER, hint("adb.app.installUserHint"), 4
    )
    private val installAbiCombo = ComboBox<String>(
        DefaultComboBoxModel(arrayOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
    ).apply {
        isEditable = true
        renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean
            ): Component {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                text = value?.toString() ?: ""
                return this
            }
        }
        selectedIndex = -1
        applyWrapContentWidth()
    }
    private val keyModeCombo = ComboBox(
        DefaultComboBoxModel(arrayOf(
            MyMessageBundle.message("adb.remote.keyModeSingle"),
            MyMessageBundle.message("adb.remote.keyModeCombination")
        ))
    ).applyWrapContentWidth()
    private val keyDelayField = HistoryFields.stored(
        HistoryFields.Keys.KEY_EVENT_DELAY, FieldHints.KEY_EVENT_DELAY, 6
    )
    private val keyDurationField = HistoryFields.stored(
        HistoryFields.Keys.KEY_EVENT_DURATION, FieldHints.KEY_EVENT_DURATION, 6
    )
    private val keyDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID, hint("adb.remote.displayHint"), 8
    )
    private val textDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID, hint("adb.remote.displayHint"), 8
    )
    private val keyOptionChecks: Map<KeyEventOption, JBCheckBox> = KeyEventOption.entries.associateWith { option ->
        JBCheckBox(option.label())
    }
    private val keyEventHintLabel = JLabel(" ").apply {
        font = JBUI.Fonts.smallFont()
        isVisible = false
    }
    private var keyModeRefresh: (() -> Unit)? = null
    private val installOptionChecks: Map<InstallOption, JBCheckBox> = InstallOption.entries.associateWith { option ->
        JBCheckBox(option.label()).apply {
            isSelected = option == InstallOption.REINSTALL
        }
    }
    private val listModel = DefaultListModel<String>()
    private val pkgList = JBList(listModel)
    private var packageListPopup: JBPopup? = null
    private val statusLabel = JLabel(" ")
    private val installStatusLabel = JLabel(" ")
    private val pushFileField = TextFieldWithHistoryWithBrowseButton()
    private val pushDirCombo = ComboBox<String>(DefaultComboBoxModel(PUSH_DIR_PRESETS))
    private val transferStatusLabel = JLabel(" ")
    private val textArea = HintTextArea(TEXT_AREA_ROWS, 20).apply {
        font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.Fonts.label().size)
        lineWrap = true
        wrapStyleWord = false
        margin = JBUI.insets(4, 6)
    }
    private val textScroll = JBScrollPane(textArea).apply {
        border = BorderFactory.createEmptyBorder()
        horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        verticalScrollBar.unitIncrement = JBUI.scale(16)
    }
    private var textHistory: List<String> = emptyList()
    private lateinit var loadButton: PrimaryButton
    private lateinit var actionButton: PrimaryButton
    private val keyField = TextFieldWithCompletion(
        project,
        object : TextFieldCompletionProvider(true) {
            override fun addCompletionVariants(
                text: String, offset: Int, prefix: String, result: CompletionResultSet
            ) {
                val mode = if (isCombinationMode()) KeyInputMode.COMBINATION else KeyInputMode.SINGLE
                val query = if (mode == KeyInputMode.COMBINATION) {
                    keyCombinationQuery(text, offset)
                } else {
                    text.trim()
                }
                val allMatcher = result.withPrefixMatcher(PlainPrefixMatcher(""))
                onKeyCompletionQuery?.invoke(mode, query).orEmpty()
                    .forEach { variant ->
                        allMatcher.addElement(
                            LookupElementBuilder.create(variant).withInsertHandler { context, item ->
                                val replacement = item.lookupString
                                val document = context.document
                                if (isCombinationMode()) {
                                    val insertedStart = context.startOffset.coerceIn(0, document.textLength)
                                    val insertedEnd = context.tailOffset.coerceIn(insertedStart, document.textLength)
                                    val original = document.text.substring(0, insertedStart) +
                                        document.text.substring(insertedEnd)
                                    val (newText, caret) = replaceTrailingKeyToken(original, insertedStart, replacement)
                                    document.replaceString(0, document.textLength, newText)
                                    context.editor.caretModel.moveToOffset(caret)
                                } else {
                                    document.replaceString(0, document.textLength, replacement)
                                    context.editor.caretModel.moveToOffset(replacement.length)
                                }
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

    private fun hint(key: String): String = MyMessageBundle.message(key)

    private fun extraFlagLabel(flag: String): String {
        if (flag == "--eu") return "${GlobalLabels.EXTRA_FLAG_URI}：$flag"
        val key = IntentCommandCodec.extraFlagLabelKey(flag) ?: return flag
        return "${MyMessageBundle.message(key)}：$flag"
    }

    private fun monkeyOptionLabel(flag: String): String {
        val key = MonkeyCommandCodec.optionLabelKey(flag) ?: return flag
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
    override var onSettingsRun: ((SettingsFields) -> Unit)?
        get() = settingsSection.onRun
        set(value) { settingsSection.onRun = value }
    override var onSettingsCopy: ((SettingsFields) -> Unit)?
        get() = settingsSection.onCopy
        set(value) { settingsSection.onCopy = value }
    override var onSettingsHistory: (() -> Unit)?
        get() = settingsSection.onHistory
        set(value) { settingsSection.onHistory = value }
    override var onSettingsLoadEntries: ((SettingsNamespace, String) -> Unit)?
        get() = settingsSection.onLoadEntries
        set(value) { settingsSection.onLoadEntries = value }

    private val tabs = JBTabbedPane()
    private val contentSection = ContentSection(project)
    private val permissionSection = PermissionSection(project)
    private val inputSection = InputSection(project)
    private val wmSection = WmSection(project)
    private val settingsSection = SettingsSection(project)
    private val intentTypeCombo = ComboBox(DefaultComboBoxModel(intentCommandLabels()))
    private val intentActionField = HistoryFields.stored(HistoryFields.Keys.INTENT_ACTION, FieldHints.INTENT_ACTION)
    private val intentDataField = HistoryFields.stored(HistoryFields.Keys.INTENT_DATA, FieldHints.INTENT_DATA)
    private val intentMimeField = HistoryFields.stored(HistoryFields.Keys.INTENT_MIME, FieldHints.INTENT_MIME)
    private val intentCategoryField = HistoryFields.stored(HistoryFields.Keys.INTENT_CATEGORY, FieldHints.INTENT_CATEGORY)
    private val intentComponentField = HistoryFields.stored(HistoryFields.Keys.INTENT_COMPONENT, FieldHints.INTENT_COMPONENT)
    private val intentPackageField = HistoryFields.stored(HistoryFields.Keys.INTENT_PACKAGE, FieldHints.INTENT_PACKAGE)
    private val intentFlagsField = HistoryFields.stored(HistoryFields.Keys.INTENT_FLAGS, FieldHints.INTENT_FLAGS)
    private val intentOptionsField = HistoryFields.stored(HistoryFields.Keys.INTENT_OPTIONS, FieldHints.INTENT_OPTIONS)
    private val intentDisplayField = HistoryFields.stored(HistoryFields.Keys.DISPLAY_ID, hint("adb.intent.displayHint"), 6)
    private val extrasRows = mutableListOf<ExtraRow>()
    private val extrasRowsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private var extraActionButtons: RowActionButtons? = null

    private class ExtraRow(
        val typeCombo: ComboBox<String>,
        val keyField: TextFieldWithStoredHistory,
        val valueField: TextFieldWithStoredHistory,
    )

    private val actionField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_ACTION,
        FieldHints.DEEPLINK_ACTION
    ).apply { text = DeeplinkCommandCodec.ACTION_VIEW }
    private val schemeField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_SCHEME,
        FieldHints.DEEPLINK_SCHEME,
        columns = 8
    )
    private val hostField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_HOST,
        FieldHints.DEEPLINK_HOST,
        columns = 12
    )
    private val pathField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_PATH,
        FieldHints.DEEPLINK_PATH,
        columns = 12
    )
    private val deeplinkQueryRows = mutableListOf<QueryRow>()
    private val deeplinkQueryRowsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private var deeplinkQueryButtons: RowActionButtons? = null

    private class QueryRow(
        val keyField: TextFieldWithStoredHistory,
        val valueField: TextFieldWithStoredHistory,
    )

    private val deeplinkDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID,
        hint("adb.deeplink.displayHint"),
        columns = 6
    )
    private val deeplinkExtraField = HistoryFields.stored(
        HistoryFields.Keys.DEEPLINK_OPTIONS,
        FieldHints.DEEPLINK_OPTIONS
    )
    private val monkeyPackageField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_PACKAGE,
        FieldHints.MONKEY_PACKAGE
    )
    private val monkeyCountField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_COUNT,
        FieldHints.MONKEY_COUNT
    ).apply { text = MonkeyCommandCodec.DEFAULT_EVENT_COUNT }
    private val monkeySeedField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_SEED,
        FieldHints.MONKEY_SEED
    )
    private val monkeyThrottleField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_THROTTLE,
        FieldHints.MONKEY_THROTTLE
    )
    private val monkeyVerbosityCombo = ComboBox(arrayOf(
        MyMessageBundle.message("adb.monkey.verbosityLabel0"),
        MyMessageBundle.message("adb.monkey.verbosityLabel1"),
        MyMessageBundle.message("adb.monkey.verbosityLabel2"),
        MyMessageBundle.message("adb.monkey.verbosityLabel3")
    )).apply {
        selectedIndex = 1
    }
    private val monkeyIgnoreCrashesCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreCrashes"))
    private val monkeyIgnoreTimeoutsCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreTimeouts"))
    private val monkeyOptionRows = mutableListOf<MonkeyOptionRow>()
    private val monkeyOptionsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
    private var monkeyOptionButtons: RowActionButtons? = null

    private class MonkeyOptionRow(
        val typeCombo: ComboBox<String>,
        val valueField: TextFieldWithStoredHistory,
    )
    init {
        packageCombo.isEditable = true
        HistoryFields.configureStoredInPlace(
            apkField.childComponent,
            HistoryFields.Keys.APP_APK,
            hint("adb.app.apkHint"),
            columns = 24
        )
        configurePushFileField()
        keyField.setPlaceholder(hint("adb.remote.keyHint"))

        addExtraRow()
        addDeeplinkQueryRow()
        addMonkeyOptionRow()
        addTab(GlobalLabels.TAB_INTENT) { createIntentSection() }
        addSectionTab("adb.permission.title") { permissionSection.component }
        addTab(GlobalLabels.TAB_MONKEY) { createMonkeySection() }
        addTab(GlobalLabels.TAB_DEEPLINK) { createDeeplinkSection() }
        addSectionTab("adb.ops.inputTitle") { createMergedInputSection() }
        addSectionTab("adb.wm.title") { wmSection.component }
        addSectionTab("adb.setting.title") { settingsSection.component }
        addSectionTab("adb.content.title") { contentSection.component }
        addOpsTab("adb.ops.installTitle") { createInstallSection() }
        addOpsTab("adb.ops.actionsTitle") { createPackageSection() }
        addOpsTab("adb.ops.transferTitle") { createFileTransferSection() }
        add(tabs, BorderLayout.CENTER)
    }

    private fun addOpsTab(titleKey: String, create: () -> JPanel) {
        val content = ScrollableContentPanel()
        content.add(create(), GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                0,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_GAP,
                PanelStyle.SECTION_PADDING
            )
        })
        val scroll = createVerticalScroll(content)
        tabs.addTab(MyMessageBundle.message(titleKey), scroll)
        scroll.border = BorderFactory.createEmptyBorder()
    }

    private fun createMergedInputSection(): JPanel {
        val content = JBPanel<JBPanel<*>>(GridBagLayout())
        val gestureBlock = JBPanel<JBPanel<*>>(BorderLayout()).apply {
            border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.input.title"))
            add(inputSection.component, BorderLayout.CENTER)
        }
        val sections = listOf(gestureBlock, createKeyEventsSection(), createTextSection())
        sections.forEachIndexed { index, section ->
            content.add(section, GridBagConstraints().apply {
                gridx = 0; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(
                    0,
                    PanelStyle.SECTION_PADDING,
                    if (index == sections.lastIndex) 0 else PanelStyle.BLOCK_GAP,
                    PanelStyle.SECTION_PADDING
                )
            })
        }
        return content
    }

    /** Adds a tab whose title is already a resolved label (no message-bundle lookup). */
    private fun addTab(title: String, create: () -> JComponent) {
        val wrapper = ScrollableContentPanel().apply {
            add(create(), GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
        }
        val scroll = createVerticalScroll(wrapper)
        tabs.addTab(title, scroll)
        scroll.border = BorderFactory.createEmptyBorder()
    }

    private fun addSectionTab(titleKey: String, create: () -> JComponent) =
        addTab(MyMessageBundle.message(titleKey), create)

    override fun showResultDialog(title: String, summary: String, output: String, isError: Boolean) {
        CommandResultDialog(project, title, summary, output, isError).show()
    }

    override fun confirm(title: String, message: String): Boolean =
        confirmAction(project, title, message)

    override fun setContentFields(fields: ContentFields) = contentSection.setFields(fields)

    override fun showContentHistory(history: List<String>, onPick: (String) -> Unit) =
        contentSection.showHistory(history, onPick)

    override fun setPermissionFields(fields: PermissionFields) = permissionSection.setFields(fields)

    override fun showPermissionHistory(history: List<String>, onPick: (String) -> Unit) =
        permissionSection.showHistory(history, onPick)

    override fun setInputFields(fields: InputFields) = inputSection.setFields(fields)

    override fun showInputHistory(history: List<String>, onPick: (String) -> Unit) =
        inputSection.showHistory(history, onPick)

    override fun setKeyFields(fields: KeyInputFields) {
        keyModeCombo.selectedIndex = if (fields.combination) 1 else 0
        keyField.text = fields.keys
        keyDelayField.text = fields.delayMs
        keyDurationField.text = fields.durationMs
        keyDisplayField.text = fields.displayId
        keyOptionChecks.forEach { (option, check) -> check.isSelected = option in fields.options }
        keyModeRefresh?.invoke()
        refreshKeyEventHint()
    }

    override fun showKeyHistory(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.remote.keyHistoryTitle"),
            MyMessageBundle.message("adb.remote.keyHistoryEmpty"),
            history,
            onPick
        ).show()
    }

    override fun setWmFields(fields: WmFields) = wmSection.setFields(fields)

    override fun showWmHistory(history: List<String>, onPick: (String) -> Unit) =
        wmSection.showHistory(history, onPick)

    override fun setSettingsFields(fields: SettingsFields) = settingsSection.setFields(fields)

    override fun showSettingsHistory(history: List<String>, onPick: (String) -> Unit) =
        settingsSection.showHistory(history, onPick)

    override fun setSettingsEntriesBusy(busy: Boolean) = settingsSection.setEntriesBusy(busy)

    override fun showSettingsEntries(namespace: String, entries: List<SettingsEntry>) =
        settingsSection.showEntries(namespace, entries)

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
            hint("adb.intent.extraKeyHint"),
            EXTRA_FIELD_COLUMNS
        ).apply { text = extra.key }
        val valueField = HistoryFields.stored(
            HistoryFields.Keys.intentExtraValue(index),
            hint("adb.intent.extraValueHint"),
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
        extraActionButtons?.setRemovable(extrasRows.size > 1)
        extrasRowsPanel.revalidate()
        extrasRowsPanel.repaint()
    }

    override fun setDeeplinkFields(fields: DeeplinkFields) {
        actionField.text = fields.action
        schemeField.text = fields.scheme
        hostField.text = fields.host
        pathField.text = fields.path
        deeplinkQueryRows.clear()
        fields.queryParams.ifEmpty { listOf(DeeplinkQueryParam()) }
            .forEachIndexed { index, param -> deeplinkQueryRows += createDeeplinkQueryRow(param, index) }
        rebuildDeeplinkQueryPanel()
        deeplinkDisplayField.text = fields.displayId
        deeplinkExtraField.text = fields.extraOptions
    }

    private fun createDeeplinkQueryRow(param: DeeplinkQueryParam, index: Int): QueryRow {
        val keyField = HistoryFields.stored(
            HistoryFields.Keys.deeplinkQueryKey(index),
            hint("adb.deeplink.queryKeyHint"),
            QUERY_FIELD_COLUMNS
        ).apply { text = param.key }
        val valueField = HistoryFields.stored(
            HistoryFields.Keys.deeplinkQueryValue(index),
            hint("adb.deeplink.queryValueHint"),
            QUERY_FIELD_COLUMNS
        ).apply { text = param.value }
        return QueryRow(keyField, valueField)
    }

    private fun addDeeplinkQueryRow(param: DeeplinkQueryParam = DeeplinkQueryParam()) {
        deeplinkQueryRows += createDeeplinkQueryRow(param, deeplinkQueryRows.size)
        rebuildDeeplinkQueryPanel()
    }

    private fun removeLastDeeplinkQueryRow() {
        if (deeplinkQueryRows.size <= 1) return
        deeplinkQueryRows.removeAt(deeplinkQueryRows.lastIndex)
        rebuildDeeplinkQueryPanel()
    }

    private fun rebuildDeeplinkQueryPanel() {
        deeplinkQueryRowsPanel.removeAll()
        deeplinkQueryRows.forEachIndexed { index, row ->
            deeplinkQueryRowsPanel.add(row.keyField, GridBagConstraints().apply {
                gridx = 0; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            deeplinkQueryRowsPanel.add(row.valueField, GridBagConstraints().apply {
                gridx = 1; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(PanelStyle.ROW_GAP)
            })
        }
        deeplinkQueryButtons?.setRemovable(deeplinkQueryRows.size > 1)
        deeplinkQueryRowsPanel.revalidate()
        deeplinkQueryRowsPanel.repaint()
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
        deeplinkQueryRows.forEach { row ->
            HistoryFields.record(row.keyField)
            HistoryFields.record(row.valueField)
        }
        HistoryFields.record(deeplinkDisplayField)
        HistoryFields.record(deeplinkExtraField)
    }

    private fun currentDeeplinkFields() = DeeplinkFields(
        action = actionField.text,
        scheme = schemeField.text,
        host = hostField.text,
        path = pathField.text,
        queryParams = deeplinkQueryRows.map { row ->
            DeeplinkQueryParam(key = row.keyField.text.trim(), value = row.valueField.text.trim())
        },
        displayId = deeplinkDisplayField.text.trim(),
        extraOptions = deeplinkExtraField.text.trim()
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
        monkeyOptionRows.clear()
        fields.options.ifEmpty { listOf(MonkeyOption()) }
            .forEachIndexed { index, option -> monkeyOptionRows += createMonkeyOptionRow(option, index) }
        rebuildMonkeyOptionsPanel()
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
        monkeyOptionRows.forEach { row ->
            if (row.valueField.isEnabled) HistoryFields.record(row.valueField)
        }
    }

    private fun currentMonkeyFields() = MonkeyFields(
        packageName = monkeyPackageField.text.trim(),
        eventCount = monkeyCountField.text.trim(),
        seed = monkeySeedField.text.trim(),
        throttle = monkeyThrottleField.text.trim(),
        verbosity = monkeyVerbosityCombo.selectedIndex.coerceIn(0, MonkeyCommandCodec.MAX_VERBOSITY),
        ignoreCrashes = monkeyIgnoreCrashesCheck.isSelected,
        ignoreTimeouts = monkeyIgnoreTimeoutsCheck.isSelected,
        options = monkeyOptionRows.map { row ->
            MonkeyOption(
                flag = MonkeyCommandCodec.optionFromLabel(row.typeCombo.selectedItem?.toString().orEmpty()),
                value = row.valueField.text.trim(),
            )
        },
    )

    private fun createMonkeyOptionRow(option: MonkeyOption, index: Int): MonkeyOptionRow {
        val flag = option.flag.trim().ifEmpty { MonkeyCommandCodec.DEFAULT_OPTION_FLAG }
        val optionFlags = MonkeyCommandCodec.OPTION_FLAGS
        val labels = optionFlags.map { monkeyOptionLabel(it) }
        val flagsWithCustom = if (flag in optionFlags) labels else labels + flag
        val typeCombo: ComboBox<String> = ComboBox<String>(DefaultComboBoxModel(flagsWithCustom.toTypedArray())).apply {
            selectedItem = if (flag in optionFlags) monkeyOptionLabel(flag) else flag
        }
        typeCombo.applyWrapContentWidth()
        val valueField = HistoryFields.stored(
            HistoryFields.Keys.monkeyOptionValue(index),
            hint("adb.monkey.optionValueHint"),
            MONKEY_OPTION_FIELD_COLUMNS
        ).apply { text = option.value }
        val row = MonkeyOptionRow(typeCombo, valueField)
        updateMonkeyOptionValueEnabled(row)
        typeCombo.addActionListener { updateMonkeyOptionValueEnabled(row) }
        return row
    }

    private fun updateMonkeyOptionValueEnabled(row: MonkeyOptionRow) {
        val flag = MonkeyCommandCodec.optionFromLabel(row.typeCombo.selectedItem?.toString().orEmpty())
        row.valueField.isEnabled = MonkeyCommandCodec.optionTakesValue(flag)
    }

    private fun addMonkeyOptionRow(option: MonkeyOption = MonkeyOption()) {
        monkeyOptionRows += createMonkeyOptionRow(option, monkeyOptionRows.size)
        rebuildMonkeyOptionsPanel()
    }

    private fun removeLastMonkeyOptionRow() {
        if (monkeyOptionRows.size <= 1) return
        monkeyOptionRows.removeAt(monkeyOptionRows.lastIndex)
        rebuildMonkeyOptionsPanel()
    }

    private fun rebuildMonkeyOptionsPanel() {
        monkeyOptionsPanel.removeAll()
        monkeyOptionRows.forEachIndexed { index, row ->
            monkeyOptionsPanel.add(row.typeCombo, GridBagConstraints().apply {
                gridx = 0; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 0.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            monkeyOptionsPanel.add(row.valueField, GridBagConstraints().apply {
                gridx = 1; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(PanelStyle.ROW_GAP)
            })
        }
        monkeyOptionButtons?.setRemovable(monkeyOptionRows.size > 1)
        monkeyOptionsPanel.revalidate()
        monkeyOptionsPanel.repaint()
    }

    private fun createIntentSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        val body = JBPanel<JBPanel<*>>(GridBagLayout())
        val rowGap = PanelStyle.ROW_GAP
        val controlHeight = intentTypeCombo.preferredSize.height
        val outlineInset = PrimaryButton.outlineInsetPx()
        val fieldVisualInset = intentActionField.insets.left.coerceAtLeast(0)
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

        val extraButtons = RowActionButtons(
            addTooltip = MyMessageBundle.message("adb.intent.addExtraTooltip"),
            removeTooltip = MyMessageBundle.message("adb.intent.removeExtraTooltip"),
            side = RowActionButtons.sideFor(intentActionField),
            onAdd = { addExtraRow() },
            onRemove = { removeLastExtraRow() },
        ).apply { setRemovable(extrasRows.size > 1) }
        extraActionButtons = extraButtons
        val visibleRowGap = rowGap + 2 * fieldVisualInset
        body.add(extraButtons.panel, GridBagConstraints().apply {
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
        val optionsControlHeight = monkeyPackageField.preferredSize.height
        val optionsFieldInset = monkeyPackageField.insets.left.coerceAtLeast(0)
        val optionsLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.monkey.optionsLabel"))
        val optionsLabelTop = ((optionsControlHeight - optionsLabel.preferredSize.height) / 2).coerceAtLeast(0)
        body.add(optionsLabel, GridBagConstraints().apply {
            gridx = 0; gridy = rowIndex; gridwidth = 1
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(PanelStyle.CONTROL_GAP + optionsLabelTop, 0, 0, PanelStyle.CONTROL_GAP)
        })
        body.add(monkeyOptionsPanel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex; gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP, 0, 0)
        })
        rowIndex++

        val optionButtons = RowActionButtons(
            addTooltip = MyMessageBundle.message("adb.monkey.addOptionTooltip"),
            removeTooltip = MyMessageBundle.message("adb.monkey.removeOptionTooltip"),
            side = RowActionButtons.sideFor(monkeyPackageField),
            onAdd = { addMonkeyOptionRow() },
            onRemove = { removeLastMonkeyOptionRow() },
        ).apply { setRemovable(monkeyOptionRows.size > 1) }
        monkeyOptionButtons = optionButtons
        val outlineInset = PrimaryButton.outlineInsetPx()
        val visibleRowGap = PanelStyle.ROW_GAP + 2 * optionsFieldInset
        body.add(optionButtons.panel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(
                optionsFieldInset,
                PanelStyle.CONTROL_GAP + optionsFieldInset,
                (visibleRowGap - outlineInset).coerceAtLeast(0),
                0
            )
        })
        rowIndex++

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

        val outlineInset = PrimaryButton.outlineInsetPx()
        val buttonGap = JBUI.scale(6)
        val controlHeight = schemeField.preferredSize.height
        val fieldVisualInset = schemeField.insets.left.coerceAtLeast(0)

        var rowIndex = 0
        label(MyMessageBundle.message("adb.deeplink.actionLabel"), rowIndex); field(actionField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.schemeLabel"), rowIndex); field(schemeField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.hostLabel"), rowIndex); field(hostField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.pathLabel"), rowIndex); field(pathField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.displayLabel"), rowIndex); field(deeplinkDisplayField, rowIndex++)
        label(MyMessageBundle.message("adb.deeplink.extraLabel"), rowIndex); field(deeplinkExtraField, rowIndex++)

        val queryLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.deeplink.queryLabel"))
        val queryLabelTop = ((controlHeight - queryLabel.preferredSize.height) / 2).coerceAtLeast(0)
        body.add(queryLabel, GridBagConstraints().apply {
            gridx = 0; gridy = rowIndex; gridwidth = 1
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(PanelStyle.CONTROL_GAP + queryLabelTop, 0, 0, PanelStyle.CONTROL_GAP)
        })
        body.add(deeplinkQueryRowsPanel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex; gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP, 0, 0)
        })
        rowIndex++

        val queryButtons = RowActionButtons(
            addTooltip = MyMessageBundle.message("adb.deeplink.addQueryTooltip"),
            removeTooltip = MyMessageBundle.message("adb.deeplink.removeQueryTooltip"),
            side = RowActionButtons.sideFor(schemeField),
            onAdd = { addDeeplinkQueryRow() },
            onRemove = { removeLastDeeplinkQueryRow() },
        ).apply { setRemovable(deeplinkQueryRows.size > 1) }
        deeplinkQueryButtons = queryButtons
        val visibleRowGap = PanelStyle.ROW_GAP + 2 * fieldVisualInset
        body.add(queryButtons.panel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(
                fieldVisualInset,
                PanelStyle.CONTROL_GAP + fieldVisualInset,
                (visibleRowGap - outlineInset).coerceAtLeast(0),
                0
            )
        })
        rowIndex++

        val goBtn = PrimaryButton(MyMessageBundle.message("adb.deeplink.go"))
        goBtn.addActionListener {
            recordDeeplinkHistory()
            onDeeplinkGo?.invoke(currentDeeplinkFields())
        }
        val accentHeight = (goBtn.preferredSize.height - 2 * outlineInset)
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

        val accentToPrimaryGap = (buttonGap - outlineInset).coerceAtLeast(JBUI.scale(2))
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
    override fun setInstallStatus(message: String, tooltip: String?, isError: Boolean) {
        installStatusLabel.text = message
        installStatusLabel.toolTipText = htmlTooltip(tooltip)
        installStatusLabel.foreground = statusForeground(isError)
    }

    override fun setStatus(message: String, isError: Boolean) {
        statusLabel.text = message
        statusLabel.foreground = statusForeground(isError)
    }

    /** Error text uses the platform error color; normal text keeps the label's default foreground. */
    private fun statusForeground(isError: Boolean): java.awt.Color =
        if (isError) JBUI.CurrentTheme.Label.errorForeground() else JBUI.CurrentTheme.Label.foreground()

    override fun setPackages(packages: List<String>) {
        listModel.clear()
        packages.forEach { listModel.addElement(it) }
        showPackageListPopup()
    }

    override fun clearPackages() {
        listModel.clear()
    }

    override fun clearPackageList() {
        listModel.clear()
        packageListPopup?.cancel()
        packageListPopup = null
    }

    private fun showPackageListPopup() {
        packageListPopup?.cancel()
        if (listModel.isEmpty()) return
        val builder = PopupChooserBuilder(pkgList)
            .setFilteringEnabled(Function { item: Any -> item.toString() })
            .setFilterAlwaysVisible(true)
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(true)
            .setResizable(false)
        builder.setItemChosenCallback(Consumer { value: String ->
            packageCombo.editor.item = value
            packageListPopup = null
        })
        packageListPopup = builder.createPopup().also { it.showUnderneathOf(loadButton) }
    }

    override fun setPackageHistory(history: List<String>) {
        val model = DefaultComboBoxModel<String>()
        history.forEach { model.addElement(it) }
        packageCombo.model = model
    }

    override fun setTransferStatus(message: String, tooltip: String?, isError: Boolean) {
        transferStatusLabel.text = message
        transferStatusLabel.toolTipText = htmlTooltip(tooltip)
        transferStatusLabel.foreground = statusForeground(isError)
    }

    override fun showHistory(records: List<String>) {
        textHistory = records.toList()
    }

    override fun clearTextInput() {
        textArea.text = ""
    }

    /** Checked toggle flags plus `--user <id>` and `--abi <value>` from their dedicated inputs. */
    private fun currentInstallArgs(): String {
        val parts = InstallOption.entries
            .filter { installOptionChecks[it]?.isSelected == true }
            .map { it.flag }
            .toMutableList()
        val user = installUserField.text.trim()
        if (user.isNotEmpty()) parts += "--user $user"
        val abi = currentInstallAbi()
        if (abi.isNotEmpty()) parts += "--abi $abi"
        return parts.joinToString(" ")
    }

    private fun recordInstallAbi() {
        val abi = currentInstallAbi()
        if (abi.isNotEmpty()) installAbiCombo.addItem(abi)
    }

    private fun currentInstallAbi(): String {
        val edited = installAbiCombo.editor.item?.toString()?.trim().orEmpty()
        if (edited.isNotEmpty()) return edited
        return installAbiCombo.selectedItem?.toString()?.trim().orEmpty()
    }

    private fun keyEventConflict(): Boolean =
        keyOptionChecks.getValue(KeyEventOption.LONG_PRESS).isSelected &&
            keyDurationField.text.trim().isNotEmpty()

    /**
     * Shows the mutual-exclusion hint when --longpress and --duration are used together.
     * In key-combination mode the hint label is set by the presenter.
     */
    private fun refreshKeyEventHint() {
        if (isCombinationMode()) return
        setKeyEventHint(
            if (keyEventConflict()) MyMessageBundle.message("adb.remote.keyOption.conflict") else null
        )
    }

    override fun setKeyEventHint(message: String?) {
        keyEventHintLabel.text = message.orEmpty()
        keyEventHintLabel.foreground = statusForeground(message != null)
        keyEventHintLabel.isVisible = message != null
    }

    private fun isCombinationMode(): Boolean = keyModeCombo.selectedIndex == 1

    private fun currentKeyFields(): KeyInputFields {
        val combination = isCombinationMode()
        return KeyInputFields(
            combination = combination,
            keys = keyField.text.trim(),
            delayMs = if (combination) "" else keyDelayField.text.trim(),
            durationMs = keyDurationField.text.trim(),
            displayId = keyDisplayField.text.trim(),
            options = if (combination) {
                emptySet()
            } else {
                KeyEventOption.entries.filter { keyOptionChecks[it]?.isSelected == true }.toSet()
            },
        )
    }

    private fun currentPackageText(): String {
        val text = packageCombo.editor.item?.toString()?.trim() ?: ""
        if (text.isNotEmpty()) return text
        return packageCombo.selectedItem?.toString()?.trim() ?: ""
    }

    private fun isInstallable(file: File): Boolean =
        file.isFile && file.extension.lowercase(Locale.ROOT) in INSTALL_EXTENSIONS

    private fun createInstallSection(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        apkField.preferredSize = Dimension(260, packageCombo.preferredSize.height)
        apkField.addActionListener {
            val descriptor = FileChooserDescriptor(true, false, false, false, false, false)
                .withFileFilter { it.extension?.lowercase(Locale.ROOT) in INSTALL_EXTENSIONS }
                .withTitle(MyMessageBundle.message("adb.app.chooseApk"))
            FileChooser.chooseFile(descriptor, project, null)?.let { apkField.text = it.path }
        }
        apkField.installLocalFileDrop(::isInstallable)

        panel.add(apkField, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
        })
        val installBtn = PrimaryButton(MyMessageBundle.message("adb.app.installBtn"))
        installBtn.addActionListener {
            HistoryFields.record(apkField.childComponent, HistoryFields.Keys.APP_APK)
            HistoryFields.record(installUserField)
            recordInstallAbi()
            onInstall?.invoke(apkField.text, currentInstallArgs(), "")
        }
        panel.add(installBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })

        // Options: user and ABI share one row; each label sits directly before its control. Only the
        // user column carries weight so GridBagLayout keeps the ABI column flush with the panel right
        // edge on odd widths (two weighted columns lose 1px). Checkboxes below start at the same left
        // edge as the labels.
        val optionsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        fun optionRow(labelText: String, control: JComponent): JBPanel<JBPanel<*>> =
            JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.CONTROL_GAP, 0)).apply {
                add(PanelStyle.leftLabel(labelText), BorderLayout.WEST)
                add(control, BorderLayout.CENTER)
            }

        optionsPanel.add(
            optionRow(MyMessageBundle.message("adb.app.installUserLabel"), installUserField),
            GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
            }
        )
        optionsPanel.add(
            optionRow(MyMessageBundle.message("adb.app.installAbiLabel"), installAbiCombo),
            GridBagConstraints().apply {
                gridx = 1; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 0.0
                insets = JBUI.emptyInsets()
            }
        )

        InstallOption.entries.forEachIndexed { index, option ->
            val check = installOptionChecks.getValue(option)
            optionsPanel.add(check, GridBagConstraints().apply {
                gridx = 0; gridy = index + 1; gridwidth = 2
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
            })
        }
        panel.add(optionsPanel, GridBagConstraints().apply {
            gridx = 0; gridy = 1; gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })

        installStatusLabel.font = JBUI.Fonts.smallFont()
        panel.add(installStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = 2
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsTop(PanelStyle.ROW_GAP)
        })
        return panel
    }

    private fun createPackageSection(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())

        fun rowConstraints(y: Int) = GridBagConstraints().apply {
            gridx = 0; gridy = y
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(PanelStyle.BLOCK_GAP)
        }

        // Row 0: package input + load button
        val packageLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.app.package"))
        val topBar = JBPanel<JBPanel<*>>(BorderLayout(6, 0))
        topBar.add(packageLabel, BorderLayout.WEST)
        topBar.add(packageCombo, BorderLayout.CENTER)

        loadButton = PrimaryButton(MyMessageBundle.message("adb.app.loadPackages"))
        loadButton.addActionListener { onLoadPackages?.invoke() }
        topBar.add(loadButton, BorderLayout.EAST)
        panel.add(topBar, rowConstraints(0))

        // Row 1: action label column shares the package label width via a fixed-width wrapper so the
        // operation combo's left edge aligns with the package input.
        val actionLabel = PanelStyle.leftLabel(MyMessageBundle.message("adb.app.actionLabel"))
        val labelWidth = maxOf(packageLabel.preferredSize.width, actionLabel.preferredSize.width)
        val actionRow = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            add(JBPanel<JBPanel<*>>(BorderLayout()).apply {
                preferredSize = Dimension(labelWidth, actionLabel.preferredSize.height)
                add(actionLabel, BorderLayout.CENTER)
            }, GridBagConstraints().apply {
                gridx = 0; gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
            })
            add(actionCombo, GridBagConstraints().apply {
                gridx = 1; gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.app.userLabel")), GridBagConstraints().apply {
                gridx = 2; gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsLeft(PanelStyle.BUTTON_GAP)
            })
            add(actionUserField, GridBagConstraints().apply {
                gridx = 3; gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsLeft(PanelStyle.CONTROL_GAP)
            })
            actionButton = PrimaryButton(MyMessageBundle.message("adb.app.run"))
            actionButton.addActionListener {
                val action = PackageAction.entries.getOrNull(actionCombo.selectedIndex) ?: return@addActionListener
                val user = actionUserField.text.trim().ifEmpty { "0" }
                HistoryFields.record(actionUserField)
                onPackageAction?.invoke(action, currentPackageText(), user)
            }
            add(actionButton, GridBagConstraints().apply {
                gridx = 4; gridy = 0
                anchor = GridBagConstraints.EAST
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insetsLeft(PanelStyle.BUTTON_GAP)
            })
        }
        val bottom = JBPanel<JBPanel<*>>(BorderLayout(0, PanelStyle.ROW_GAP))
        bottom.add(actionRow, BorderLayout.NORTH)
        bottom.add(statusLabel, BorderLayout.SOUTH)
        panel.add(bottom, rowConstraints(1))

        return panel
    }

    private fun configurePushFileField() {
        HistoryFields.configureStoredInPlace(
            pushFileField.childComponent,
            HistoryFields.Keys.DEVICE_PUSH_FILE,
            hint("adb.device.pushFileHint"),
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

    private fun createFileTransferSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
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
                insets = JBUI.insets(0, accentAdjacentGap, 0, controlOutlineInset)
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

        val explorerLink = LinkLabel<Unit>(
            GlobalLabels.DEVICE_EXPLORER,
            null,
            LinkListener { _, _ ->
                if (!DeviceExplorerLauncher.open(project)) {
                    setTransferStatus(MyMessageBundle.message("adb.device.explorerUnavailable"), null)
                }
            }
        )
        explorerLink.toolTipText = MyMessageBundle.message("adb.device.openExplorer")
        explorerLink.border = JBUI.Borders.emptyLeft(JBUI.scale(4))
        val explorerRow = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.device.pullHint")))
            add(explorerLink)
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

        section.add(body, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })
        return section
    }

    private fun createKeyEventsSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.keyEvents")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )

        fun optionRow(labelText: String, control: JComponent): JBPanel<JBPanel<*>> =
            JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.CONTROL_GAP, 0)).apply {
                add(PanelStyle.leftLabel(labelText), BorderLayout.WEST)
                add(control, BorderLayout.CENTER)
            }

        section.add(
            optionRow(MyMessageBundle.message("adb.remote.keyModeLabel"), keyModeCombo),
            GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            }
        )
        section.add(createManualKeyRow(), GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })

        // Key event options mirror the install tab: value inputs first, then one checkbox per row
        // aligned to the left edge of the key label.
        val optionsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        val delayOption = optionRow(MyMessageBundle.message("adb.remote.keyDelayLabel"), keyDelayField)
        optionsPanel.add(
            delayOption,
            GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
            }
        )
        optionsPanel.add(
            optionRow(MyMessageBundle.message("adb.remote.keyDurationLabel"), keyDurationField),
            GridBagConstraints().apply {
                gridx = 1; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            }
        )
        optionsPanel.add(
            optionRow(MyMessageBundle.message("adb.remote.displayLabel"), keyDisplayField),
            GridBagConstraints().apply {
                gridx = 0; gridy = 1; gridwidth = 2
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
            }
        )
        KeyEventOption.entries.forEachIndexed { index, option ->
            val check = keyOptionChecks.getValue(option)
            optionsPanel.add(check, GridBagConstraints().apply {
                gridx = 0; gridy = index + 2; gridwidth = 2
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
            })
        }
        optionsPanel.add(keyEventHintLabel, GridBagConstraints().apply {
            gridx = 0; gridy = KeyEventOption.entries.size + 2; gridwidth = 2
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })
        keyOptionChecks.getValue(KeyEventOption.LONG_PRESS).addActionListener { refreshKeyEventHint() }
        keyDurationField.textEditor.document.addDocumentListener(object : javax.swing.event.DocumentListener {
            override fun insertUpdate(e: javax.swing.event.DocumentEvent) = refreshKeyEventHint()
            override fun removeUpdate(e: javax.swing.event.DocumentEvent) = refreshKeyEventHint()
            override fun changedUpdate(e: javax.swing.event.DocumentEvent) = refreshKeyEventHint()
        })

        val refreshKeyMode = fun() {
            val combination = isCombinationMode()
            delayOption.isVisible = !combination
            keyOptionChecks.values.forEach { it.isVisible = !combination }
            keyField.setPlaceholder(
                if (combination) {
                    MyMessageBundle.message("adb.remote.keyCombinationHint")
                } else {
                    MyMessageBundle.message("adb.remote.keyHint")
                }
            )
            if (combination) setKeyEventHint(null) else refreshKeyEventHint()
            optionsPanel.revalidate()
            optionsPanel.repaint()
        }
        keyModeRefresh = refreshKeyMode
        keyModeCombo.addActionListener { refreshKeyMode() }
        refreshKeyMode()

        section.add(optionsPanel, GridBagConstraints().apply {
            gridx = 0
            gridy = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.remote.keySend"))
        sendBtn.addActionListener {
            val combination = isCombinationMode()
            if (!combination) HistoryFields.record(keyDelayField)
            HistoryFields.record(keyDurationField)
            refreshKeyEventHint()
            onKeySend?.invoke(currentKeyFields())
        }
        val accentHeight = (sendBtn.preferredSize.height - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))
        val copyBtn = AccentButton(MyMessageBundle.message("adb.remote.keyCopy")).apply {
            applyWrapContentSize(accentHeight)
            addActionListener {
                if (!isCombinationMode()) HistoryFields.record(keyDelayField)
                HistoryFields.record(keyDurationField)
                onKeyCopy?.invoke(currentKeyFields())
            }
        }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.remote.keyHistory")).apply {
            applyWrapContentSize(accentHeight)
            addActionListener { onKeyHistory?.invoke() }
        }
        val buttonGap = PanelStyle.BUTTON_GAP
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx())
            .coerceAtLeast(PanelStyle.CONTROL_GAP)
        val keyButtons = JBPanel<JBPanel<*>>(GridBagLayout())
        keyButtons.add(copyBtn, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        keyButtons.add(historyBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsLeft(buttonGap)
        })
        keyButtons.add(sendBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsLeft(accentToPrimaryGap)
        })
        section.add(keyButtons, GridBagConstraints().apply {
            gridx = 0
            gridy = 3
            fill = GridBagConstraints.NONE
            weightx = 1.0
            anchor = GridBagConstraints.EAST
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })

        return section
    }

    private fun createTextSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.textTitle")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )
        textArea.hintText = MyMessageBundle.message("adb.remote.textHint")

        section.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.text.label")), GridBagConstraints().apply {
            gridx = 0; gridy = 0
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(JBUI.scale(4), 0, PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP)
        })
        section.add(textScroll, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(PanelStyle.CONTROL_GAP)
        })

        val displayRow = JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.CONTROL_GAP, 0)).apply {
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.remote.displayLabel")), BorderLayout.WEST)
            add(textDisplayField, BorderLayout.CENTER)
        }
        section.add(displayRow, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            gridwidth = 2
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.text.send"))
        sendBtn.addActionListener {
            HistoryFields.record(textDisplayField)
            onTextSend?.invoke(textArea.text, textDisplayField.text.trim())
        }
        val accentHeight = (sendBtn.preferredSize.height - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))
        val historyBtn = AccentButton(MyMessageBundle.message("adb.text.history")).apply {
            applyWrapContentSize(accentHeight)
            addActionListener {
                CommandHistoryDialog(
                    project,
                    MyMessageBundle.message("adb.text.historyTitle"),
                    MyMessageBundle.message("adb.text.historyEmpty"),
                    textHistory
                ) { picked ->
                    textArea.text = picked
                    textArea.caretPosition = textArea.text.length
                }.show()
            }
        }
        val clearBtn = AccentButton(MyMessageBundle.message("adb.text.clear")).apply {
            applyWrapContentSize(accentHeight)
            addActionListener { textArea.text = "" }
        }
        val buttonGap = PanelStyle.BUTTON_GAP
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx())
            .coerceAtLeast(PanelStyle.CONTROL_GAP)
        val textButtons = JBPanel<JBPanel<*>>(GridBagLayout())
        textButtons.add(clearBtn, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        textButtons.add(historyBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsLeft(buttonGap)
        })
        textButtons.add(sendBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsLeft(accentToPrimaryGap)
        })
        section.add(textButtons, GridBagConstraints().apply {
            gridx = 0
            gridy = 2
            gridwidth = 2
            fill = GridBagConstraints.NONE
            weightx = 1.0
            anchor = GridBagConstraints.EAST
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })
        return section
    }

    private fun createManualKeyRow(): JPanel {
        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.remote.keyLabel")), BorderLayout.WEST)
        val height = JBUI.CurrentTheme.ComboBox.minimumSize().height + JBUI.scale(6)
        keyField.preferredSize = Dimension(JBUI.scale(200), height)
        row.add(keyField, BorderLayout.CENTER)
        return row
    }}
