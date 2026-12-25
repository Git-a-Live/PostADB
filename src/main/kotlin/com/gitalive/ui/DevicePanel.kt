package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.ui.view.DeviceView
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.JLabel
import javax.swing.JPanel

/**
 * Device operations view: built-in quick commands.
 */
class DevicePanel : JBPanel<JBPanel<*>>(BorderLayout()), DeviceView {

    override var onQuickCommand: ((String) -> Unit)? = null
    override var onReboot: (() -> Unit)? = null

    companion object {
        private const val ADB_ROOT_COMMAND = "adb root"
        private const val ADB_REMOUNT_COMMAND = "adb remount"
    }

    private val sectionsPanel = ScrollableContentPanel()
    private val quickCommandStatusLabel = JLabel(" ")

    init {
        add(createVerticalScroll(sectionsPanel), BorderLayout.CENTER)

        addButtonSection(MyMessageBundle.message("adb.tab.device"), row = 0, buttons = listOf(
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
    }

    override fun setQuickCommandStatus(message: String, tooltip: String?) {
        quickCommandStatusLabel.text = message
        quickCommandStatusLabel.toolTipText = htmlTooltip(tooltip)
    }

    private fun addButtonSection(title: String, row: Int, buttons: List<Pair<String, () -> Unit>>) {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(title)
        val buttonsPanel = JBPanel<JBPanel<*>>(GridBagLayout())

        // Three fixed-width button columns flanked by four equal flexible spacers:
        // left margin = inter-column gaps = right margin = (contentWidth - 3 * buttonWidth) / 4.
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

        quickCommandStatusLabel.font = JBUI.Fonts.smallFont()
        buttonsPanel.add(quickCommandStatusLabel, GridBagConstraints().apply {
            gridx = 0
            gridy = (buttons.size + columns - 1) / columns
            gridwidth = columns * 2 + 1
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, 0, 0)
        })

        section.add(buttonsPanel, GridBagConstraints().apply {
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
        sectionsPanel.add(section, GridBagConstraints().apply {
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
        })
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
            // Horizontal gaps come from the four equal spacers, so no horizontal cell insets.
            insets = JBUI.insets(PanelStyle.ROW_GAP, 0, PanelStyle.ROW_GAP, 0)
        })
    }
}
