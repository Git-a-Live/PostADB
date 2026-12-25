package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.ui.view.ApplicationView
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListModel
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.ListSelectionModel

/**
 * Application management view: install APK, package selection (device list / search / history), actions.
 */
class ApplicationPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), ApplicationView {

    companion object {
        private val INSTALL_EXTENSIONS = arrayOf("apk", "apkm", "apks", "aab")
    }

    override var onInstall: ((String) -> Unit)? = null
    override var onLoadPackages: (() -> Unit)? = null
    override var onStartApp: ((String) -> Unit)? = null
    override var onForceStopApp: ((String) -> Unit)? = null
    override var onWipeData: ((String) -> Unit)? = null
    override var onUninstallApp: ((String) -> Unit)? = null

    private val packageCombo = ComboBox<String>(DefaultComboBoxModel())
    private val apkField = TextFieldWithHistoryWithBrowseButton()
    private val listModel = DefaultListModel<String>()
    private val pkgList = JBList(listModel)
    private val statusLabel = JLabel(" ")
    private val installStatusLabel = JLabel(" ")

    init {
        packageCombo.isEditable = true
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
        addRow(createPackageSection(), 1, true)
        add(createVerticalScroll(content), BorderLayout.CENTER)
    }

    override fun setInstallStatus(message: String, tooltip: String?) {
        installStatusLabel.text = message
        installStatusLabel.toolTipText = htmlTooltip(tooltip)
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

    private fun currentPackageText(): String {
        val text = packageCombo.editor.item?.toString()?.trim() ?: ""
        if (text.isNotEmpty()) return text
        return packageCombo.selectedItem?.toString()?.trim() ?: ""
    }

    private fun isInstallable(file: File): Boolean =
        file.isFile && file.extension.lowercase(Locale.ROOT) in INSTALL_EXTENSIONS

    private fun createInstallSection(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        panel.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.app.install")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )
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

        installStatusLabel.font = JBUI.Fonts.smallFont()
        panel.add(installStatusLabel, GridBagConstraints().apply {
            gridx = 1; gridy = 1
            anchor = GridBagConstraints.EAST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsTop(PanelStyle.ROW_GAP)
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
}
