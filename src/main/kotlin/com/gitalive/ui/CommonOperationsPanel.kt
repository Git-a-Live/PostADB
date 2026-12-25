package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.InstallOption
import com.gitalive.domain.KeyEventOption
import com.gitalive.domain.PackageAction
import com.gitalive.ui.view.CommonOperationsView
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.PopupChooserBuilder
import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTextField
import com.intellij.util.Consumer
import com.intellij.util.Function
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.io.File
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListModel
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.DefaultListCellRenderer
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.plaf.basic.BasicComboBoxEditor

/**
 * Common operations view: install APK, package actions with on-demand package list,
 * file transfer, key events and text sending.
 */
class CommonOperationsPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), CommonOperationsView {

    companion object {
        private val INSTALL_EXTENSIONS = arrayOf("apk", "apkm", "apks", "aab")


        private val PUSH_DIR_PRESETS = arrayOf(
            "/sdcard/",
            "/sdcard/Download/",
            "/sdcard/Documents/",
            "/sdcard/DCIM/",
            "/data/local/tmp/"
        )
    }

    override var onInstall: ((String, String, String) -> Unit)? = null
    override var onLoadPackages: (() -> Unit)? = null
    override var onPackageAction: ((PackageAction, String, String) -> Unit)? = null
    override var onPushFile: ((String, String) -> Unit)? = null
    override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
    override var onCancelDirectoryListings: (() -> Unit)? = null
    override var onManualKeySend: ((String, String, String) -> Unit)? = null
    override var onTextSend: ((String, String) -> Unit)? = null
    override var onKeyCompletionQuery: ((String) -> List<String>)? = null

    private val packageCombo = ComboBox<String>(DefaultComboBoxModel())
    private val actionCombo = ComboBox(PackageAction.entries.map { it.label() }.toTypedArray()).applyWrapContentWidth()
    private val actionUserField = HistoryFields.stored(
        HistoryFields.Keys.PACKAGE_ACTION_USER, "adb.app.userHint", 5
    ).apply { text = "0" }
    private val apkField = TextFieldWithHistoryWithBrowseButton()
    private val installUserField = HistoryFields.stored(
        HistoryFields.Keys.APP_INSTALL_USER, "adb.app.installUserHint", 4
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
    private val keyDelayField = HistoryFields.stored(
        HistoryFields.Keys.KEY_EVENT_DELAY, "adb.remote.keyDelayHint", 6
    )
    private val keyDurationField = HistoryFields.stored(
        HistoryFields.Keys.KEY_EVENT_DURATION, "adb.remote.keyDurationHint", 6
    )
    private val keyDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID, "adb.remote.displayHint", 8
    )
    private val textDisplayField = HistoryFields.stored(
        HistoryFields.Keys.DISPLAY_ID, "adb.remote.displayHint", 8
    )
    private val keyOptionChecks: Map<KeyEventOption, JBCheckBox> = KeyEventOption.entries.associateWith { option ->
        JBCheckBox(option.label())
    }
    private val keyEventHintLabel = JLabel(" ").apply {
        font = JBUI.Fonts.smallFont()
        isVisible = false
    }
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
    private val pushDirCombo = ComboBox<String>(DefaultComboBoxModel(PUSH_DIR_PRESETS)).applyWrapContentWidth()
    private val transferStatusLabel = JLabel(" ")
    private val inputCombo = ComboBox<String>(DefaultComboBoxModel())
    private lateinit var loadButton: PrimaryButton
    private lateinit var actionButton: PrimaryButton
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
    private val tabs = JBTabbedPane()

    private class HintComboBoxEditor : BasicComboBoxEditor() {
        override fun createEditorComponent(): JBTextField = JBTextField()
    }

    init {
        packageCombo.isEditable = true
        HistoryFields.configureStoredInPlace(
            apkField.childComponent,
            HistoryFields.Keys.APP_APK,
            "adb.app.apkHint",
            columns = 24
        )
        configurePushFileField()
        keyField.setPlaceholder(MyMessageBundle.message("adb.remote.keyHint"))

        addSectionTab("adb.ops.installTitle") { createInstallSection() }
        addSectionTab("adb.ops.actionsTitle") { createPackageSection() }
        addSectionTab("adb.ops.transferTitle") { createFileTransferSection() }
        addSectionTab("adb.ops.inputTitle") { createInputSection() }
        add(tabs, BorderLayout.CENTER)
    }

    /** Adds a secondary tab titled by [titleKey] and wraps the section factory inside a vertically scrollable panel. */
    private fun addSectionTab(titleKey: String, create: () -> JPanel) {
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
        tabs.addTab(MyMessageBundle.message(titleKey), createVerticalScroll(content))
    }

    override fun setInstallStatus(message: String, tooltip: String?) {
        installStatusLabel.text = message
        installStatusLabel.toolTipText = htmlTooltip(tooltip)
    }

    override fun setStatus(message: String) {
        statusLabel.text = message
    }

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

    override fun setTransferStatus(message: String, tooltip: String?) {
        transferStatusLabel.text = message
        transferStatusLabel.toolTipText = htmlTooltip(tooltip)
    }

    override fun showHistory(records: List<String>) {
        val model = DefaultComboBoxModel<String>()
        records.forEach { model.addElement(it) }
        inputCombo.model = model
    }

    override fun clearTextInput() {
        inputCombo.editor.item = ""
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

    /** Shows the mutual-exclusion hint when --longpress and --duration are used together. */
    private fun refreshKeyEventHint() {
        setKeyEventHint(
            if (keyEventConflict()) MyMessageBundle.message("adb.remote.keyOption.conflict") else null
        )
    }

    override fun setKeyEventHint(message: String?) {
        keyEventHintLabel.text = message.orEmpty()
        keyEventHintLabel.isVisible = message != null
    }

    /** Checked toggle flags plus `--delay <ms>` and `--duration <ms>` from their dedicated inputs. */
    private fun currentKeyEventArgs(): String {
        val parts = KeyEventOption.entries
            .filter { keyOptionChecks[it]?.isSelected == true }
            .map { it.flag }
            .toMutableList()
        val delay = keyDelayField.text.trim()
        if (delay.isNotEmpty()) parts += "--delay $delay"
        val duration = keyDurationField.text.trim()
        if (duration.isNotEmpty()) parts += "--duration $duration"
        return parts.joinToString(" ")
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

        // Options: user and ABI share one row; each label sits directly before its control with the
        // global CONTROL_GAP and the controls split the remaining width, so nothing is stretched by a
        // fixed label column and the right edge matches the row above. Checkboxes below start at the
        // same left edge as the labels.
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
                weightx = 1.0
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
        section.add(createManualKeyRow(), GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })

        // Key event options mirror the install tab: value inputs first, then one checkbox per row
        // aligned to the left edge of the key label.
        val optionsPanel = JBPanel<JBPanel<*>>(GridBagLayout())
        fun optionRow(labelText: String, control: JComponent): JBPanel<JBPanel<*>> =
            JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.CONTROL_GAP, 0)).apply {
                add(PanelStyle.leftLabel(labelText), BorderLayout.WEST)
                add(control, BorderLayout.CENTER)
            }
        optionsPanel.add(
            optionRow(MyMessageBundle.message("adb.remote.keyDelayLabel"), keyDelayField),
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
        section.add(optionsPanel, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsTop(PanelStyle.CONTROL_GAP)
        })
        return section
    }

    private fun createInputSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.add(createKeyEventsSection(), GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insetsBottom(PanelStyle.BLOCK_GAP)
        })
        section.add(createTextSection(), GridBagConstraints().apply {
            gridx = 0; gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })
        return section
    }

    private fun createTextSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = BorderFactory.createCompoundBorder(
            PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.textTitle")),
            JBUI.Borders.empty(PanelStyle.SECTION_PADDING)
        )

        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.text.label")), BorderLayout.WEST)

        val textEditor = HintComboBoxEditor()
        (textEditor.editorComponent as? JBTextField)?.emptyText?.text =
            MyMessageBundle.message("adb.remote.textHint")
        inputCombo.setEditor(textEditor)
        inputCombo.isEditable = true
        row.add(inputCombo, BorderLayout.CENTER)

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.text.send"))
        sendBtn.addActionListener {
            HistoryFields.record(textDisplayField)
            onTextSend?.invoke(inputCombo.editor.item?.toString() ?: "", textDisplayField.text.trim())
        }
        row.add(sendBtn, BorderLayout.EAST)

        section.add(row, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.emptyInsets()
        })
        val displayRow = JBPanel<JBPanel<*>>(BorderLayout(PanelStyle.CONTROL_GAP, 0)).apply {
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.remote.displayLabel")), BorderLayout.WEST)
            add(textDisplayField, BorderLayout.CENTER)
        }
        section.add(displayRow, GridBagConstraints().apply {
            gridx = 0
            gridy = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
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
        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.remote.keySend"))
        sendBtn.addActionListener {
            HistoryFields.record(keyDelayField)
            HistoryFields.record(keyDurationField)
            refreshKeyEventHint()
            onManualKeySend?.invoke(keyField.text, currentKeyEventArgs(), keyDisplayField.text.trim())
        }
        row.add(sendBtn, BorderLayout.EAST)
        return row
    }
}
