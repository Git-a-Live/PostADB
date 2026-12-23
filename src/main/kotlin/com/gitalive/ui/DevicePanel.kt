package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.ui.view.DeviceView
import com.intellij.ide.setToolTipText
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.awt.datatransfer.StringSelection
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea

/**
 * Device operations view: display/network/mode quick commands plus a structured deeplink
 * builder (action / scheme / host / path / query) with copy and history support.
 */
class DevicePanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null
    override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkHistory: (() -> Unit)? = null
    override var onShellRun: ((String) -> Unit)? = null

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
    private val shellCommandField = HistoryFields.stored(
        HistoryFields.Keys.DEVICE_SHELL,
        "adb.device.shellHint"
    )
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
        addDeeplinkSection(row++)
        addShellSection(row)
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

    override fun setShellOutput(text: String) {
        shellOutputArea.text = text
        shellOutputArea.caretPosition = 0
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
    }

    private fun currentDeeplinkFields() = DeeplinkFields(
        action = actionField.text,
        scheme = schemeField.text,
        host = hostField.text,
        path = pathField.text,
        query = queryField.text
    )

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

    private fun addDeeplinkSection(row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.tab.deeplink"))
        val content = JBPanel<JBPanel<*>>(GridBagLayout())

        fun label(text: String, y: Int) {
            content.add(PanelStyle.leftLabel(text), GridBagConstraints().apply {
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
            content.add(f, GridBagConstraints().apply {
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
        copyBtn.preferredSize = Dimension(JBUI.scale(90), accentHeight)
        copyBtn.addActionListener {
            recordDeeplinkHistory()
            onDeeplinkCopy?.invoke(currentDeeplinkFields())
        }
        val historyBtn = AccentButton(MyMessageBundle.message("adb.deeplink.history"))
        historyBtn.preferredSize = Dimension(JBUI.scale(100), accentHeight)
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
        content.add(actionsRow, GridBagConstraints().apply {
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
        content.add(deeplinkStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = rowIndex
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP, 0, 0)
        })

        addSectionBody(section, content)
        addSection(section, row)
    }

    private fun addShellSection(row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.device.shellTitle"))
        val body = JBPanel<JBPanel<*>>(GridBagLayout())

        body.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.device.shellCommandLabel")), GridBagConstraints().apply {
            gridx = 0; gridy = 0; gridwidth = 1
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                0,
                PanelStyle.SECTION_PADDING,
                PanelStyle.CONTROL_GAP
            )
        })
        body.add(shellCommandField, GridBagConstraints().apply {
            gridx = 1; gridy = 0; gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                PanelStyle.SECTION_PADDING,
                JBUI.scale(6)
            )
        })
        val runBtn = PrimaryButton(MyMessageBundle.message("adb.device.shellRun"))
        runBtn.addActionListener {
            HistoryFields.record(shellCommandField)
            onShellRun?.invoke(shellCommandField.text)
        }
        body.add(runBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0; gridwidth = 1
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, 0, PanelStyle.SECTION_PADDING, 0)
        })

        shellOutputArea.isEditable = false
        shellOutputArea.lineWrap = true
        shellOutputArea.wrapStyleWord = false
        shellOutputArea.font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.Fonts.label().size)
        val outputScroll = JBScrollPane(shellOutputArea)
        outputScroll.preferredSize = Dimension(JBUI.scale(300), JBUI.scale(220))
        body.add(outputScroll, GridBagConstraints().apply {
            gridx = 0; gridy = 1; gridwidth = 3
            fill = GridBagConstraints.BOTH
            weightx = 1.0
            weighty = 1.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP, 0, 0)
        })

        addSectionBody(section, body, weighty = 1.0)
        addSection(section, row, weighty = 1.0)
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
