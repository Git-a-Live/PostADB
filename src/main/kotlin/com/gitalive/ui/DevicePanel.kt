package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.SystemInfoItem
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.OnOffButton
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.JLabel
import javax.swing.JPanel

/**
 * Device control view: one-row switches, quick commands and a footer hint linking to Running Devices.
 */
class DevicePanel : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null
    override var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)? = null
    override var onPrivateDnsHostnameChanged: ((String) -> Unit)? = null
    override var onOpenRunningDevices: (() -> Unit)? = null
    override var onShowDeviceInfo: (() -> Unit)? = null

    companion object {
        private const val ADB_ROOT_COMMAND = "adb root"
        private const val ADB_REMOUNT_COMMAND = "adb remount"
    }

    private val sectionsPanel = ScrollableContentPanel()
    private val switches = mutableMapOf<DeviceSwitch, OnOffButton>()
    /** True while the code writes a switch state, so the resulting ItemEvent is ignored. */
    private var updatingSwitch = false
    private val privateDnsRow = JPanel()
    private val statusTitle = JLabel(MyMessageBundle.message("adb.dev.status.idle"))
    private val privateDnsField = JBTextField()

    init {
        add(createVerticalScroll(sectionsPanel), BorderLayout.CENTER)
        add(createFooterHint(), BorderLayout.SOUTH)
        addSwitchSection(MyMessageBundle.message("adb.dev.section.switches"), row = 0)
        addQuickSection(MyMessageBundle.message("adb.dev.section.quick"), row = 1, buttons = listOf(
            MyMessageBundle.message("adb.dev.reboot") to { onReboot?.invoke() },
            MyMessageBundle.message("adb.dev.tempRoot") to { onQuickCommand?.invoke(ADB_ROOT_COMMAND) },
            MyMessageBundle.message("adb.dev.remountRw") to { onQuickCommand?.invoke(ADB_REMOUNT_COMMAND) },
            MyMessageBundle.message("adb.dev.deviceInfo") to { onShowDeviceInfo?.invoke() }
        ))
    }

    /**
     * Bottom hint row: "More controls: Running Devices" where Running Devices is a clickable link
     * that opens the Running Devices tool window.
     */
    private fun createFooterHint(): JPanel {
        val hintLabel = JBLabel(MyMessageBundle.message("adb.dev.footerHintPrefix").trim()).apply {
            font = JBUI.Fonts.smallFont()
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }
        val link = LinkLabel.create(MyMessageBundle.message("adb.dev.footerHintLink")) {
            onOpenRunningDevices?.invoke()
        }.apply {
            font = JBUI.Fonts.smallFont()
        }
        val row = JPanel(FlowLayout(FlowLayout.CENTER, JBUI.scale(PanelStyle.CONTROL_GAP), 0)).apply {
            isOpaque = false
            add(hintLabel)
            add(link)
        }
        val wrapper = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING)
            add(row, BorderLayout.CENTER)
        }
        return wrapper
    }

    override fun setQuickCommandStatus(message: String, tooltip: String?) {
        statusTitle.text = message
        statusTitle.toolTipText = htmlTooltip(tooltip)
    }

    override fun setSwitchState(switch: DeviceSwitch, enabled: Boolean) {
        val button = switches[switch] ?: return
        updatingSwitch = true
        try {
            button.isSelected = enabled
        } finally {
            updatingSwitch = false
        }
        button.isEnabled = true
    }

    override fun setSwitchBusy(switch: DeviceSwitch, busy: Boolean) {
        switches[switch]?.isEnabled = !busy
    }

    override fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String) {
        privateDnsRow.isVisible = visible
        if (visible && hostname.isNotEmpty()) {
            privateDnsField.text = hostname
        }
        privateDnsRow.revalidate()
        privateDnsRow.repaint()
    }

    override fun showDeviceInfoDialog(items: List<SystemInfoItem>) {
        SystemInfoDialog(items).show()
    }

    private fun addSwitchSection(title: String, row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val content = JBPanel<JBPanel<*>>(GridBagLayout())
        content.background = section.background

        val rows = listOf(
            DeviceSwitch.WIFI to MyMessageBundle.message("adb.dev.switch.wifi"),
            DeviceSwitch.MOBILE_DATA to MyMessageBundle.message("adb.dev.switch.mobileData"),
            DeviceSwitch.LAYOUT_BOUNDS to MyMessageBundle.message("adb.dev.switch.layoutBounds"),
            DeviceSwitch.AIRPLANE_MODE to MyMessageBundle.message("adb.dev.switch.airplane"),
            DeviceSwitch.BLUETOOTH to MyMessageBundle.message("adb.dev.switch.bluetooth"),
            DeviceSwitch.PRIVATE_DNS to MyMessageBundle.message("adb.dev.switch.privateDns"),
        )
        for ((index, entry) in rows.withIndex()) {
            val (switch, labelText) = entry
            val label = JBLabel(labelText)
            content.add(label, rowConstraints(index, weightx = 1.0, gridx = 0))
            val button = OnOffButton().apply {
                onText = MyMessageBundle.message("adb.dev.switch.on")
                offText = MyMessageBundle.message("adb.dev.switch.off")
                addItemListener { event ->
                    if (updatingSwitch) return@addItemListener
                    onSwitchChanged?.invoke(switch, event.stateChange == java.awt.event.ItemEvent.SELECTED)
                }
            }
            switches[switch] = button
            content.add(button, rowConstraints(index, weightx = 0.0, gridx = 1, insetsRight = 0))
            if (switch == DeviceSwitch.PRIVATE_DNS) {
                buildPrivateDnsRow(labelText)
                privateDnsRow.isVisible = false
                content.add(privateDnsRow, rowConstraints(index + 1, weightx = 1.0, gridx = 0, gridWidth = 2))
            }
        }
        section.add(content, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            weighty = 0.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        })
        sectionsPanel.add(section, sectionConstraints(row))
    }

    private fun buildPrivateDnsRow(labelText: String) {
        privateDnsRow.layout = BorderLayout(0, 0)
        privateDnsRow.background = null
        val field = privateDnsField.apply {
            emptyText.text = MyMessageBundle.message("adb.dev.switch.privateDnsHint")
            addActionListener { submit() }
        }
        privateDnsRow.add(JBLabel(MyMessageBundle.message("adb.dev.switch.privateDnsHostname")), BorderLayout.WEST)
        privateDnsRow.add(field, BorderLayout.CENTER)
        val apply = AccentButton(MyMessageBundle.message("adb.dev.switch.apply")).apply {
            addActionListener { submit() }
        }
        privateDnsRow.add(apply, BorderLayout.EAST)
    }

    private fun submit() {
        onPrivateDnsHostnameChanged?.invoke(privateDnsField.text)
    }

    private fun addQuickSection(title: String, row: Int, buttons: List<Pair<String, () -> Unit>>) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val buttonsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        val columns = 3
        val buttonWidth = quickButtonWidth(buttons)
        for (spacerCol in 0..(columns * 2) step 2) {
            val spacer = JPanel()
            spacer.preferredSize = Dimension(0, 0)
            spacer.minimumSize = Dimension(0, 0)
            buttonsPanel.add(spacer, GridBagConstraints().apply {
                gridx = spacerCol; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 1.0
            })
        }
        for ((i, pair) in buttons.withIndex()) {
            addFixedButton(buttonsPanel, pair.first, buttonWidth, 1 + (i % columns) * 2, i / columns) { pair.second() }
        }
        val status = java.awt.FlowLayout(0, 0, 0)
        val statusPanel = JPanel(status).apply {
            isOpaque = false
            add(statusTitle)
            statusTitle.font = JBUI.Fonts.smallFont()
        }
        section.add(buttonsPanel, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            weighty = 0.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                0,
                PanelStyle.SECTION_PADDING
            )
        })
        section.add(statusPanel, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            anchor = GridBagConstraints.WEST
            insets = JBUI.insets(0, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING)
        })
        sectionsPanel.add(section, sectionConstraints(row))
    }

    private fun rowConstraints(
        row: Int,
        weightx: Double,
        gridx: Int,
        gridWidth: Int = 1,
        insetsRight: Int = PanelStyle.CONTROL_GAP,
        insetsBottom: Int = PanelStyle.ROW_GAP
    ): GridBagConstraints = GridBagConstraints().apply {
        this.gridx = gridx
        this.gridy = row
        this.gridwidth = gridWidth
        fill = GridBagConstraints.HORIZONTAL
        this.weightx = weightx
        anchor = GridBagConstraints.WEST
        insets = JBUI.insets(0, 0, insetsBottom, insetsRight)
    }

    private fun sectionConstraints(row: Int): GridBagConstraints = GridBagConstraints().apply {
        gridx = 0
        gridy = row
        fill = GridBagConstraints.HORIZONTAL
        weightx = 1.0
        // 相邻区块间距 = 上行 bottom(SECTION_GAP) + 下行 top(0)
        insets = JBUI.insets(
            0,
            PanelStyle.SECTION_PADDING,
            PanelStyle.SECTION_GAP,
            PanelStyle.SECTION_PADDING
        )
    }

    /** Uniform button width that fits the widest label in the current button font. */
    private fun quickButtonWidth(buttons: List<Pair<String, () -> Unit>>): Int {
        val sample = AccentButton("")
        val metrics = sample.getFontMetrics(sample.font)
        val widest = buttons.maxOf { metrics.stringWidth(it.first) } + JBUI.scale(24)
        return maxOf(JBUI.scale(160), widest)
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
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, PanelStyle.ROW_GAP, 0)
        })
    }
}
