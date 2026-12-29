package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.GlobalLabels
import com.gitalive.MyMessageBundle
import com.gitalive.domain.NightMode
import com.gitalive.domain.SystemInfoItem
import com.gitalive.model.KeyCodes
import com.intellij.openapi.project.Project
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.OnOffButton
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.event.ActionEvent
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JPanel
import javax.swing.JToggleButton
import javax.swing.SwingConstants

/**
 * Toggle model that reports a click as an [ActionEvent] without flipping the selected state.
 * The standard [JToggleButton.ToggleButtonModel] toggles on release before notifying listeners,
 * so the control would change before confirmation; the confirmation dialog also steals focus, and
 * the resulting focus-lost release re-enters `setPressed(false)` while the first release is still
 * on the stack, toggling the state back and firing a second, opposite request.
 */
internal class ConfirmOnOffModel : JToggleButton.ToggleButtonModel() {
    override fun setPressed(b: Boolean) {
        if (isPressed == b || !isEnabled) return
        stateMask = if (b) stateMask or PRESSED else stateMask and PRESSED.inv()
        fireStateChanged()
        if (!isPressed && isArmed) {
            fireActionPerformed(ActionEvent(this, ActionEvent.ACTION_PERFORMED, actionCommand))
        }
    }
}

/**
 * Device control view: one-row switches, quick commands and a footer hint linking to Running Devices.
 */
class DevicePanel(private val project: Project?) : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null
    override var onShutdown: (() -> Unit)? = null
    override var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)? = null
    override var onPrivateDnsHostnameChanged: ((String) -> Unit)? = null
    override var onNightModeChanged: ((NightMode) -> Unit)? = null
    override var onOpenRunningDevices: (() -> Unit)? = null
    override var onOpenLogcat: (() -> Unit)? = null
    override var onOpenProfiler: (() -> Unit)? = null
    override var onShowDeviceInfo: (() -> Unit)? = null
    override var onGenerateBugReport: (() -> Unit)? = null
    override var onArtCompileState: (() -> Unit)? = null
    override var onSimulateDeviceState: (() -> Unit)? = null
    override var onShowActivitySnapshot: (() -> Unit)? = null
    override var onShowConnectivityDiagnostics: (() -> Unit)? = null
    override var onShowNetworkStats: (() -> Unit)? = null
    override var onKeyPressed: ((Int) -> Unit)? = null

    companion object {
        private const val ADB_ROOT_COMMAND = "adb root"
        private const val ADB_REMOUNT_COMMAND = "adb remount"
    }

    private val sectionsPanel = ScrollableContentPanel()
    private val switches = mutableMapOf<DeviceSwitch, OnOffButton>()
    private val nightModeBoxes = mutableMapOf<NightMode, JBCheckBox>()
    private val nightModeStateLabel = JBLabel().apply {
        font = JBUI.Fonts.smallFont()
        foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        isVisible = false
    }
    private val privateDnsRow = JPanel()
    private val privateDnsField = JBTextField()
    private val statusLabel = JBLabel().apply {
        font = JBUI.Fonts.smallFont()
        foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        isVisible = false
    }
    private var rebootButton: PrimaryButton? = null
    private var shutdownButton: DangerButton? = null

    init {
        add(createVerticalScroll(sectionsPanel), BorderLayout.CENTER)
        add(createStatusBar(), BorderLayout.SOUTH)
        addSwitchSection(MyMessageBundle.message("adb.dev.section.switches"), row = 0)
        addQuickSection(
            MyMessageBundle.message("adb.dev.section.quick"),
            row = 1,
            footer = createFooterHint(
                "adb.dev.footerHintPrefix",
                listOf(
                    GlobalLabels.FOOTER_LINK_RUNNING_DEVICES to { onOpenRunningDevices?.invoke() },
                    GlobalLabels.FOOTER_LINK_LOGCAT to { onOpenLogcat?.invoke() },
                )
            )
        )
        addDebugSection(MyMessageBundle.message("adb.dev.section.debug"), row = 2, entries = listOf(
            DebugEntry(
                MyMessageBundle.message("adb.dev.tempRoot"),
                MyMessageBundle.message("adb.dev.tempRoot.desc")
            ) { onQuickCommand?.invoke(ADB_ROOT_COMMAND) },
            DebugEntry(
                MyMessageBundle.message("adb.dev.remountRw"),
                MyMessageBundle.message("adb.dev.remountRw.desc")
            ) { onQuickCommand?.invoke(ADB_REMOUNT_COMMAND) },
            DebugEntry(
                MyMessageBundle.message("adb.dev.deviceInfo"),
                MyMessageBundle.message("adb.dev.deviceInfo.desc")
            ) { onShowDeviceInfo?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.bugreport"),
                MyMessageBundle.message("adb.dev.bugreport.desc")
            ) { onGenerateBugReport?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.artCompile"),
                MyMessageBundle.message("adb.dev.artCompile.desc")
            ) { onArtCompileState?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.batterySim"),
                MyMessageBundle.message("adb.dev.batterySim.desc")
            ) { onSimulateDeviceState?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.activitySnapshot"),
                MyMessageBundle.message("adb.dev.activitySnapshot.desc")
            ) { onShowActivitySnapshot?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.connectivityDiag"),
                MyMessageBundle.message("adb.dev.connectivityDiag.desc")
            ) { onShowConnectivityDiagnostics?.invoke() },
            DebugEntry(
                MyMessageBundle.message("adb.dev.networkStats"),
                MyMessageBundle.message("adb.dev.networkStats.desc")
            ) { onShowNetworkStats?.invoke() }
        ), footer = createFooterHint(
            "adb.dev.debugFooterHintPrefix",
            listOf(GlobalLabels.FOOTER_LINK_PROFILER to { onOpenProfiler?.invoke() })
        ))
    }

    /** One debug action: a button with its one-line description shown to the right. */
    private class DebugEntry(val label: String, val description: String, val action: () -> Unit)

    /**
     * Right-aligned footer hint shown at the bottom-right of a section: a short description
     * followed by clickable tool window links separated by "/". Tool-window names are fixed
     * IDE labels passed directly, not message keys.
     */
    private fun createFooterHint(prefixKey: String, links: List<Pair<String, () -> Unit>>): JPanel {
        val hintLabel = JBLabel(MyMessageBundle.message(prefixKey).trim()).apply {
            font = JBUI.Fonts.smallFont()
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }
        return JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(PanelStyle.CONTROL_GAP), 0)).apply {
            isOpaque = false
            add(hintLabel)
            links.forEachIndexed { index, (label, action) ->
                if (index > 0) {
                    add(JBLabel(GlobalLabels.FOOTER_SEPARATOR).apply {
                        font = JBUI.Fonts.smallFont()
                        foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
                    })
                }
                add(LinkLabel.create(label) { action() }.apply {
                    font = JBUI.Fonts.smallFont()
                })
            }
        }
    }

    private fun createStatusBar(): JPanel =
        JBPanel<JBPanel<*>>(BorderLayout()).apply {
            border = JBUI.Borders.empty(0, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING, PanelStyle.SECTION_PADDING)
            add(statusLabel, BorderLayout.CENTER)
        }

    private fun showStatus(message: String, tooltip: String?, isError: Boolean) {
        val text = message.trim()
        statusLabel.text = text
        statusLabel.toolTipText = tooltip?.takeIf { it.isNotBlank() } ?: text.takeIf { it.isNotBlank() }
        statusLabel.foreground = if (isError) {
            JBUI.CurrentTheme.Label.errorForeground()
        } else {
            JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }
        statusLabel.isVisible = text.isNotEmpty()
        statusLabel.parent?.revalidate()
        statusLabel.parent?.repaint()
    }

    override fun setQuickCommandStatus(message: String, tooltip: String?, isError: Boolean) {
        showStatus(message, tooltip, isError)
    }

    override fun setSwitchState(switch: DeviceSwitch, enabled: Boolean) {
        val button = switches[switch] ?: return
        button.isSelected = enabled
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

    override fun setNightMode(mode: NightMode) {
        for ((option, box) in nightModeBoxes) {
            box.isSelected = option == mode
        }
        val stateKey = when (mode) {
            NightMode.CUSTOM -> "adb.dev.night.custom"
            NightMode.UNKNOWN -> "adb.dev.night.unknown"
            else -> null
        }
        nightModeStateLabel.text = stateKey?.let {
            MyMessageBundle.message("adb.dev.night.state", MyMessageBundle.message(it))
        }.orEmpty()
        nightModeStateLabel.isVisible = stateKey != null
        nightModeStateLabel.parent?.revalidate()
        nightModeStateLabel.parent?.repaint()
    }

    override fun setNightModeBusy(busy: Boolean) {
        for (box in nightModeBoxes.values) {
            box.isEnabled = !busy
        }
    }

    override fun setPowerActionsEnabled(enabled: Boolean) {
        rebootButton?.isEnabled = enabled
        shutdownButton?.isEnabled = enabled
    }

    override fun showDeviceInfoDialog(items: List<SystemInfoItem>) {
        SystemInfoDialog(items).show()
    }

    override fun showTextResultDialog(title: String, summary: String, output: String, isError: Boolean) {
        CommandResultDialog(null, title, summary, output, isError).show()
    }

    override fun confirm(title: String, message: String): Boolean =
        confirmAction(project, title, message)

    override fun setDebugStatus(message: String, tooltip: String?, isError: Boolean) {
        showStatus(message, tooltip, isError)
    }

    private fun addSwitchSection(title: String, row: Int) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val content = JBPanel<JBPanel<*>>(GridBagLayout())
        content.background = section.background

        val rows = listOf(
            DeviceSwitch.WIFI to GlobalLabels.SWITCH_WIFI,
            DeviceSwitch.MOBILE_DATA to MyMessageBundle.message("adb.dev.switch.mobileData"),
            DeviceSwitch.AIRPLANE_MODE to MyMessageBundle.message("adb.dev.switch.airplane"),
            DeviceSwitch.BLUETOOTH to MyMessageBundle.message("adb.dev.switch.bluetooth"),
            DeviceSwitch.PRIVATE_DNS to MyMessageBundle.message("adb.dev.switch.privateDns"),
            DeviceSwitch.SHOW_TOUCHES to MyMessageBundle.message("adb.dev.switch.showTouches"),
            DeviceSwitch.POINTER_LOCATION to MyMessageBundle.message("adb.dev.switch.pointerLocation"),
            DeviceSwitch.FORCE_RTL to MyMessageBundle.message("adb.dev.switch.forceRtl"),
            DeviceSwitch.STAY_AWAKE to MyMessageBundle.message("adb.dev.switch.stayAwake"),
            DeviceSwitch.DONT_KEEP_ACTIVITIES to MyMessageBundle.message("adb.dev.switch.dontKeepActivities"),
            DeviceSwitch.DISABLE_ANIMATIONS to MyMessageBundle.message("adb.dev.switch.disableAnimations"),
        )
        var gridRow = 0
        for ((switch, labelText) in rows) {
            val label = JBLabel(labelText)
            content.add(label, rowConstraints(gridRow, weightx = 1.0, gridx = 0, insetsBottom = PanelStyle.ROW_GAP))
            val button = OnOffButton().apply {
                model = ConfirmOnOffModel()
                onText = MyMessageBundle.message("adb.dev.switch.on")
                offText = MyMessageBundle.message("adb.dev.switch.off")
                addActionListener { onSwitchChanged?.invoke(switch, !isSelected) }
            }
            switches[switch] = button
            content.add(button, rowConstraints(gridRow, weightx = 0.0, gridx = 1, insetsRight = 0))
            gridRow++
            if (switch == DeviceSwitch.PRIVATE_DNS) {
                buildPrivateDnsRow(labelText)
                privateDnsRow.isVisible = false
                content.add(privateDnsRow, rowConstraints(gridRow, weightx = 1.0, gridx = 0, gridWidth = 2))
                gridRow++
            }
        }
        content.add(buildNightModeRow(), rowConstraints(gridRow, weightx = 1.0, gridx = 0, gridWidth = 2, insetsRight = 0))
        section.add(content, GridBagConstraints().apply {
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
        // Reboot and shutdown sit side by side, laid out left-to-right with a strut between them.
        // BoxLayout (unlike FlowLayout) adds no leading gap, so the first button starts at the
        // section's left content edge, level with the switch labels above.
        val actionRow = JBPanel<JBPanel<*>>(null).apply {
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            isOpaque = false
            border = JBUI.Borders.emptyTop(PanelStyle.SECTION_PADDING)
        }
        val reboot = PrimaryButton(
            MyMessageBundle.message("adb.dev.reboot"),
            com.intellij.openapi.util.IconLoader.getIcon("/icons/reboot.svg", javaClass)
        ).apply {
            isEnabled = false
            addActionListener { onReboot?.invoke() }
        }
        val shutdown = DangerButton(
            MyMessageBundle.message("adb.dev.shutdown"),
            com.intellij.openapi.util.IconLoader.getIcon("/icons/shutdown.svg", javaClass)
        ).apply {
            isEnabled = false
            addActionListener { onShutdown?.invoke() }
        }
        rebootButton = reboot
        shutdownButton = shutdown
        actionRow.add(reboot)
        actionRow.add(Box.createHorizontalStrut(PanelStyle.BUTTON_GAP))
        actionRow.add(shutdown)
        section.add(actionRow, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            weighty = 0.0
        })
        sectionsPanel.add(section, sectionConstraints(row))
    }

    /**
     * Day/night mode row placed after the switches: the three selectable options are mutually
     * exclusive checkboxes whose state only changes through [setNightMode] after the device is
     * re-read. [NightMode.CUSTOM] and [NightMode.UNKNOWN] uncheck all options and show a state
     * label instead, so selecting Auto still works when the device uses a custom schedule.
     */
    private fun buildNightModeRow(): JPanel {
        val row = JPanel(BorderLayout(0, 0)).apply { isOpaque = false }
        row.add(JBLabel(MyMessageBundle.message("adb.dev.night.label")), BorderLayout.WEST)
        val options = JPanel(FlowLayout(FlowLayout.RIGHT, PanelStyle.BUTTON_GAP, 0)).apply { isOpaque = false }
        val entries = listOf(
            NightMode.DAY to "adb.dev.night.day",
            NightMode.NIGHT to "adb.dev.night.night",
            NightMode.AUTO to "adb.dev.night.auto",
        )
        for ((mode, key) in entries) {
            val box = JBCheckBox(MyMessageBundle.message(key)).apply {
                model = ConfirmOnOffModel()
                isOpaque = false
                addActionListener {
                    if (!isSelected) onNightModeChanged?.invoke(mode)
                }
            }
            nightModeBoxes[mode] = box
            options.add(box)
        }
        row.add(nightModeStateLabel, BorderLayout.CENTER)
        row.add(options, BorderLayout.EAST)
        return row
    }

    private fun buildPrivateDnsRow(labelText: String) {
        privateDnsRow.layout = BorderLayout(0, 0)
        privateDnsRow.background = null
        val field = privateDnsField.apply {
            emptyText.text = FieldHints.PRIVATE_DNS_HOSTNAME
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

    /**
     * D-pad cluster (up / left / ok / right / down) shown at the top of the device operations section.
     * Each button sends its Android KeyEvent code through [onKeyPressed].
     */
    private fun createDpadPanel(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        addDpadKey(panel, "\u25B2", KeyCodes.DPAD_UP, 1, 0)
        addDpadKey(panel, "\u25C0", KeyCodes.DPAD_LEFT, 0, 1)
        addDpadKey(panel, MyMessageBundle.message("adb.key.ok"), KeyCodes.DPAD_CENTER, 1, 1)
        addDpadKey(panel, "\u25B6", KeyCodes.DPAD_RIGHT, 2, 1)
        addDpadKey(panel, "\u25BC", KeyCodes.DPAD_DOWN, 1, 2)
        return panel
    }

    private fun addDpadKey(panel: JPanel, label: String, keyCode: Int, x: Int, y: Int) {
        val btn = AccentButton(label)
        btn.preferredSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.maximumSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.addActionListener { onKeyPressed?.invoke(keyCode) }
        panel.add(btn, GridBagConstraints().apply {
            gridx = x
            gridy = y
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP)
        })
    }

    private fun addQuickSection(
        title: String,
        row: Int,
        footer: JPanel?,
    ) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        section.add(createDpadPanel(), GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            weighty = 0.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.ROW_GAP,
                PanelStyle.SECTION_PADDING
            )
        })
        if (footer != null) {
            section.add(footer, GridBagConstraints().apply {
                gridx = 0
                gridy = 1
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                anchor = GridBagConstraints.EAST
                insets = JBUI.insets(
                    PanelStyle.ROW_GAP,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.SECTION_PADDING
                )
            })
        }
        sectionsPanel.add(section, sectionConstraints(row))
    }

    /**
     * Debug section: one action per row, each row holding a fixed-width button on the left
     * and a wrapped, HTML-rendered description on the right, with an optional footer hint
     * at the bottom-right; the status label stays at the bottom.
     */
    private fun addDebugSection(title: String, row: Int, entries: List<DebugEntry>, footer: JPanel? = null) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val buttonWidth = quickButtonWidth(entries.map { it.label to {} })
        val rowsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        for ((index, entry) in entries.withIndex()) {
            val button = AccentButton(entry.label)
            button.preferredSize = Dimension(buttonWidth, JBUI.scale(32))
            button.minimumSize = Dimension(buttonWidth, JBUI.scale(32))
            button.addActionListener { entry.action() }
            rowsPanel.add(button, GridBagConstraints().apply {
                gridx = 0
                gridy = index
                fill = GridBagConstraints.NONE
                anchor = GridBagConstraints.NORTHWEST
                weightx = 0.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP + PanelStyle.ROW_GAP, 0)
            })
            val description = JBLabel("<html>${escapeMarkup(entry.description)}</html>").apply {
                font = JBUI.Fonts.smallFont()
                foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
            }
            rowsPanel.add(description, GridBagConstraints().apply {
                gridx = 1
                gridy = index
                fill = GridBagConstraints.HORIZONTAL
                anchor = GridBagConstraints.WEST
                weightx = 1.0
                insets = JBUI.insets(0, JBUI.scale(8), PanelStyle.ROW_GAP + PanelStyle.ROW_GAP, 0)
            })
        }
        section.add(rowsPanel, GridBagConstraints().apply {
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
        if (footer != null) {
            section.add(footer, GridBagConstraints().apply {
                gridx = 0
                gridy = 1
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                anchor = GridBagConstraints.EAST
                insets = JBUI.insets(
                    PanelStyle.ROW_GAP,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.SECTION_PADDING,
                    PanelStyle.SECTION_PADDING
                )
            })
        }
        sectionsPanel.add(section, sectionConstraints(row))
    }

    /** Escapes markup characters so plain descriptions stay literal inside an HTML label. */
    private fun escapeMarkup(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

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
        // Gap between adjacent sections = upper row bottom (SECTION_GAP) + lower row top (0)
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
        section: JPanel,
        label: String,
        width: Int,
        col: Int,
        row: Int,
        action: () -> Unit
    ) {
        val btn = AccentButton(label)
        btn.horizontalAlignment = SwingConstants.CENTER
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
