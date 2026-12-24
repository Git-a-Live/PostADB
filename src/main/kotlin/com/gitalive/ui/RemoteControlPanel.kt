package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.model.KeyCodes
import com.gitalive.ui.view.RemoteView
import com.intellij.ide.setToolTipText
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBPanel
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.FlowLayout
import java.awt.GridBagLayout
import java.awt.datatransfer.StringSelection
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea

/**
 * Remote control view: a structured deeplink builder (action / scheme / host / path / query),
 * a structured Monkey stress-test builder, and the custom command console.
 */
class RemoteControlPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), RemoteView {

    override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkHistory: (() -> Unit)? = null
    override var onMonkeyRun: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyStop: (() -> Unit)? = null
    override var onMonkeyCopy: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyHistory: (() -> Unit)? = null
    override var onCommandRun: ((String) -> Unit)? = null
    override var onCommandSave: ((String) -> Unit)? = null
    override var onCommandDelete: ((String) -> Unit)? = null
    override var onCommandHistory: (() -> Unit)? = null
    override var onCommandCompletionQuery: ((String) -> List<String>)? = null

    private val content = ScrollableContentPanel()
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
    private val deeplinkStatusLabel = JLabel(" ")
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
    private val monkeyVerbosityCombo = ComboBox(arrayOf("0", "1", "2", "3")).apply {
        selectedIndex = 1
    }
    private val monkeyIgnoreCrashesCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreCrashes"))
    private val monkeyIgnoreTimeoutsCheck = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreTimeouts"))
    private val monkeyOptionsField = HistoryFields.stored(
        HistoryFields.Keys.MONKEY_OPTIONS,
        "adb.monkey.optionsHint"
    )
    private val monkeyStatusLabel = JLabel(" ")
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

            override fun applyPrefixMatcher(
                result: CompletionResultSet, prefix: String
            ): CompletionResultSet = result.withPrefixMatcher(PlainPrefixMatcher(""))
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
        val gbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                0,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_GAP,
                PanelStyle.SECTION_PADDING
            )
        }
        content.add(createDeeplinkSection(), gbc.apply { gridy = 0 })
        content.add(createMonkeySection(), gbc.apply { gridy = 1 })
        content.add(createCommandSection(), gbc.apply { gridy = 2 })
        add(createVerticalScroll(content), BorderLayout.CENTER)
    }

    override fun setDeeplinkStatus(message: String, tooltip: String?) {
        deeplinkStatusLabel.text = message
        deeplinkStatusLabel.setToolTipText(tooltip?.let { HtmlChunk.text(it) })
    }

    override fun setDeeplinkFields(fields: DeeplinkFields) {
        actionField.text = fields.action
        schemeField.text = fields.scheme
        hostField.text = fields.host
        pathField.text = fields.path
        queryField.text = fields.query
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

    override fun showCommandHistory(history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message("adb.device.customHistoryTitle"),
            MyMessageBundle.message("adb.device.customHistoryEmpty"),
            history,
            onPick
        ).show()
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

    override fun setOutput(text: String) {
        shellOutputArea.text = text
        shellOutputArea.caretPosition = 0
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

    private fun recordDeeplinkHistory() {
        HistoryFields.record(actionField)
        HistoryFields.record(schemeField)
        HistoryFields.record(hostField)
        HistoryFields.record(pathField)
        HistoryFields.record(queryField)
    }

    private fun currentDeeplinkFields() = DeeplinkFields(
        action = actionField.text,
        scheme = schemeField.text,
        host = hostField.text,
        path = pathField.text,
        query = queryField.text
    )

    override fun setMonkeyStatus(message: String, tooltip: String?) {
        monkeyStatusLabel.text = message
        monkeyStatusLabel.setToolTipText(tooltip?.let { HtmlChunk.text(it) })
    }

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

    private fun createCommandSection(): JPanel {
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
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.tab.deeplink"))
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
        rowIndex++
        deeplinkStatusLabel.font = JBUI.Fonts.smallFont()
        body.add(deeplinkStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP, 0, 0)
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
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.monkey.title"))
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
        rowIndex++
        monkeyStatusLabel.font = JBUI.Fonts.smallFont()
        body.add(monkeyStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP, 0, 0)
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
