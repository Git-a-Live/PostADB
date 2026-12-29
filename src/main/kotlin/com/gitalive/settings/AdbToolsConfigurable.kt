package com.gitalive.settings

import com.gitalive.ExternalLanguageRegistry
import com.gitalive.MyMessageBundle
import com.gitalive.GlobalLabels
import com.gitalive.PLUGIN_NAME
import com.gitalive.PLUGIN_HOMEPAGE_URL
import com.gitalive.PLUGIN_REPOSITORY_SLUG
import com.gitalive.refreshToolWindow
import com.gitalive.systemTemplateLanguageCode
import com.gitalive.ui.applyWrapContentWidth
import com.gitalive.ui.installOverflowTooltip
import com.intellij.ide.BrowserUtil
import com.intellij.ide.actions.RevealFileAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.ui.components.labels.LinkListener
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.Box
import javax.swing.DefaultComboBoxModel
import javax.swing.JButton
import javax.swing.JComponent

/**
 * Settings entry under Other Settings for PostADB.
 */
class AdbToolsConfigurable : SearchableConfigurable {

    data class LanguageEntry(val code: String, val label: String) {
        override fun toString(): String = label
    }

    companion object {
        private const val CONTENT_INSET = 10
        private const val CONTROL_GAP = 6
        private val LOG = logger<AdbToolsConfigurable>()
    }

    private var intentSpinner: JBIntSpinner? = null
    private var deeplinkSpinner: JBIntSpinner? = null
    private var monkeySpinner: JBIntSpinner? = null
    private var contentSpinner: JBIntSpinner? = null
    private var permissionSpinner: JBIntSpinner? = null
    private var inputSpinner: JBIntSpinner? = null
    private var keySpinner: JBIntSpinner? = null
    private var wmSpinner: JBIntSpinner? = null
    private var settingsSpinner: JBIntSpinner? = null
    private var monkeyDefaultCrashesCheck: JBCheckBox? = null
    private var monkeyDefaultTimeoutsCheck: JBCheckBox? = null
    private var languageCombo: ComboBox<LanguageEntry>? = null
    private var importStatusLabel: JBLabel? = null
    private var backupStatusLabel: JBLabel? = null
    private var backupLinkLabel: LinkLabel<Path>? = null

    override fun getId(): String = "com.gitalive.ADBToolsSettings"

    override fun getDisplayName(): String = PLUGIN_NAME

    override fun createComponent(): JComponent {
        return try {
            createSettingsPanel()
        } catch (t: Throwable) {
            LOG.warn("$PLUGIN_NAME settings page failed to initialize", t)
            JBPanel<JBPanel<*>>(BorderLayout()).apply {
                border = JBUI.Borders.empty(CONTENT_INSET)
                add(JBLabel(MyMessageBundle.message("adb.error.initFailed", PLUGIN_NAME)), BorderLayout.CENTER)
            }
        }
    }

    private fun createSettingsPanel(): JComponent {
        val settings = AdbToolsSettings.getInstance()
        val intent = JBIntSpinner(
            settings.maxIntentHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        intentSpinner = intent
        val deeplink = JBIntSpinner(
            settings.maxDeeplinkHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        deeplinkSpinner = deeplink
        val monkey = JBIntSpinner(
            settings.maxMonkeyHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        monkeySpinner = monkey
        val content = JBIntSpinner(
            settings.maxContentHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        contentSpinner = content
        val permission = JBIntSpinner(
            settings.maxPermissionHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        permissionSpinner = permission
        val input = JBIntSpinner(
            settings.maxInputHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        inputSpinner = input
        val key = JBIntSpinner(
            settings.maxKeyHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        keySpinner = key
        val wm = JBIntSpinner(
            settings.maxWmHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        wmSpinner = wm
        val settingsHistory = JBIntSpinner(
            settings.maxSettingsHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        settingsSpinner = settingsHistory
        val defaultCrashes = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreCrashes")).apply {
            isSelected = settings.monkeyDefaultIgnoreCrashes
        }
        val defaultTimeouts = JBCheckBox(MyMessageBundle.message("adb.monkey.ignoreTimeouts")).apply {
            isSelected = settings.monkeyDefaultIgnoreTimeouts
        }
        monkeyDefaultCrashesCheck = defaultCrashes
        monkeyDefaultTimeoutsCheck = defaultTimeouts
        val monkeyFlagsRow = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, CONTROL_GAP, 0)).apply {
            add(defaultCrashes)
            add(defaultTimeouts)
        }
        val language = ComboBox(languageOptions().toTypedArray())
        language.selectedItem = languageOptions().firstOrNull { it.code == settings.languageCode }
        language.applyWrapContentWidth()
        languageCombo = language

        val exportButton = JButton(MyMessageBundle.message("adb.settings.exportTemplate")).apply {
            installOverflowTooltip()
        }
        val importButton = JButton(MyMessageBundle.message("adb.settings.importLanguage")).apply {
            installOverflowTooltip()
        }
        val statusLabel = JBLabel().apply {
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }
        importStatusLabel = statusLabel
        exportButton.addActionListener { exportTemplate() }
        importButton.addActionListener { importLanguageFile() }

        val languageRow = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(language)
            add(Box.createHorizontalStrut(JBUI.scale(CONTROL_GAP)))
            add(exportButton)
            add(Box.createHorizontalStrut(JBUI.scale(CONTROL_GAP)))
            add(importButton)
        }

        val backupButton = JButton(MyMessageBundle.message("adb.settings.backupConfig")).apply {
            installOverflowTooltip()
            addActionListener { backupConfiguration() }
        }
        val restoreButton = JButton(MyMessageBundle.message("adb.settings.restoreConfig")).apply {
            installOverflowTooltip()
            addActionListener { restoreConfiguration() }
        }
        val backupButtons = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(backupButton)
            add(Box.createHorizontalStrut(JBUI.scale(CONTROL_GAP)))
            add(restoreButton)
        }
        val backupStatus = JBLabel().apply {
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }
        backupStatusLabel = backupStatus
        val backupLink = LinkLabel<Path>().apply {
            toolTipText = MyMessageBundle.message("adb.settings.backupLinkTooltip")
            isVisible = false
        }
        backupLinkLabel = backupLink
        val backupStatusRow = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(backupStatus)
            add(backupLink)
        }

        val hint = MyMessageBundle.message(
            "adb.settings.historyHint",
            AdbToolsSettings.DEFAULT_MAX_HISTORY,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )

        fun hintLabel(text: String): JBLabel = JBLabel(text).apply {
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }

        val projectLink = LinkLabel<Unit>(
            "GitHub: $PLUGIN_REPOSITORY_SLUG",
            null,
            LinkListener { _, _ -> BrowserUtil.browse(PLUGIN_HOMEPAGE_URL) }
        ).apply {
            toolTipText = PLUGIN_HOMEPAGE_URL
        }

        return FormBuilder.createFormBuilder()
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxIntentRecords"), intent)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxDeeplinkRecords"), deeplink)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxMonkeyRecords"), monkey)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxContentRecords"), content)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxPermissionRecords"), permission)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxInputRecords"), input)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxKeyRecords"), key)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxWmRecords"), wm)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxSettingsRecords"), settingsHistory)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.monkeyDefaults"), monkeyFlagsRow)
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.language"), languageRow)
            .addComponentToRightColumn(hintLabel(MyMessageBundle.message("adb.settings.languageHint")))
            .addComponentToRightColumn(statusLabel)
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.configBackup"), backupButtons)
            .addComponentToRightColumn(hintLabel(MyMessageBundle.message("adb.settings.configBackupHint")))
            .addComponentToRightColumn(backupStatusRow)
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.projectHomepage"), projectLink)
            .addComponentFillVertically(JBPanel<JBPanel<*>>(), 0)
            .panel
            .apply { border = JBUI.Borders.empty(CONTENT_INSET) }
    }

    private fun backupConfiguration() {
        val descriptor = FileChooserDescriptorFactory.createSingleFolderDescriptor()
            .withTitle(MyMessageBundle.message("adb.settings.backupChooseDir"))
        val directory = FileChooser.chooseFile(
            descriptor,
            ProjectManager.getInstance().defaultProject,
            null
        ) ?: return
        val application = ApplicationManager.getApplication()
        val modalityState = ModalityState.current()
        val backupDir = directory.toNioPath()
        application.executeOnPooledThread {
            val result = runCatching { ConfigBackup.createBackup(backupDir) }
            application.invokeLater({
                result.fold(
                    onSuccess = { target -> showBackupSuccess(target) },
                    onFailure = { error ->
                        LOG.warn("$PLUGIN_NAME configuration backup failed", error)
                        showBackupStatus(
                            MyMessageBundle.message("adb.settings.backupFailed", error.message.orEmpty()),
                            isError = true
                        )
                    }
                )
            }, modalityState)
        }
    }

    private fun showBackupSuccess(target: Path) {
        val absolute = target.toAbsolutePath()
        setBackupStatus(MyMessageBundle.message("adb.settings.backupSuccess"))
        backupLinkLabel?.apply {
            text = absolute.toString()
            setListener({ _, directory -> RevealFileAction.openDirectory(directory.toFile()) }, absolute.parent)
            isVisible = true
        }
        backupLinkLabel?.parent?.revalidate()
    }

    private fun showBackupStatus(text: String, isError: Boolean = false) {
        backupLinkLabel?.apply {
            isVisible = false
            this.text = ""
        }
        setBackupStatus(text, isError)
        backupLinkLabel?.parent?.revalidate()
    }

    private fun setBackupStatus(text: String, isError: Boolean = false) {
        backupStatusLabel?.apply {
            this.text = text
            foreground = inlineStatusForeground(isError)
        }
    }

    private fun setImportStatus(text: String, isError: Boolean = false) {
        importStatusLabel?.apply {
            this.text = text
            foreground = inlineStatusForeground(isError)
        }
    }

    /** Inline error and exception text uses the platform error color; normal text uses the context-help color. */
    private fun inlineStatusForeground(isError: Boolean): java.awt.Color =
        if (isError) JBUI.CurrentTheme.Label.errorForeground() else JBUI.CurrentTheme.ContextHelp.FOREGROUND

    private fun restoreConfiguration() {
        val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("zip")
            .withTitle(MyMessageBundle.message("adb.settings.restoreChooseFile"))
        val file = FileChooser.chooseFile(
            descriptor,
            ProjectManager.getInstance().defaultProject,
            null
        ) ?: return
        val settings = AdbToolsSettings.getInstance()
        val confirmed = Messages.showYesNoDialog(
            ProjectManager.getInstance().defaultProject,
            MyMessageBundle.message("adb.settings.restoreConfirmMessage", PLUGIN_NAME),
            MyMessageBundle.message("adb.settings.restoreConfirmTitle"),
            Messages.getQuestionIcon()
        ) == Messages.YES
        if (!confirmed) return
        val application = ApplicationManager.getApplication()
        val modalityState = ModalityState.current()
        val backupPath = file.toNioPath()
        application.executeOnPooledThread {
            val result = runCatching { ConfigBackup.read(backupPath) }
            application.invokeLater({
                result.fold(
                    onSuccess = { data ->
                        runCatching { ConfigBackup.applyBackup(data) }.fold(
                            onSuccess = {
                                MyMessageBundle.refresh()
                                refreshLanguageOptions(settings.languageCode)
                                reset()
                                refreshToolWindow()
                                showBackupStatus(MyMessageBundle.message("adb.settings.restoreSuccess"))
                            },
                            onFailure = { error ->
                                LOG.warn("$PLUGIN_NAME configuration restore failed", error)
                                showBackupStatus(
                                    MyMessageBundle.message("adb.settings.restoreFailed", error.message.orEmpty()),
                                    isError = true
                                )
                            }
                        )
                    },
                    onFailure = { error ->
                        LOG.warn("$PLUGIN_NAME configuration restore failed", error)
                        showBackupStatus(
                            MyMessageBundle.message("adb.settings.restoreFailed", error.message.orEmpty()),
                            isError = true
                        )
                    }
                )
            }, modalityState)
        }
    }

    private fun exportTemplate() {
        val code = systemTemplateLanguageCode()
        val content = ExternalLanguageRegistry.builtInTemplate(code) ?: return
        val defaultName = "template_$code.properties"
        val descriptor = FileSaverDescriptor(
            MyMessageBundle.message("adb.settings.exportTemplate"),
            "",
            "properties"
        )
        val target = FileChooserFactory.getInstance()
            .createSaveFileDialog(descriptor, null)
            .save(defaultName) ?: return
        runCatching {
            Files.writeString(target.file.toPath(), content, StandardCharsets.UTF_8)
        }.fold(
            onSuccess = {
                setImportStatus(
                    MyMessageBundle.message("adb.settings.exportSuccess", target.file.name)
                )
            },
            onFailure = { error ->
                setImportStatus(MyMessageBundle.message("adb.settings.importFailed", error.message.orEmpty()), isError = true)
            }
        )
    }

    private fun importLanguageFile() {
        val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("properties")
            .withTitle(MyMessageBundle.message("adb.settings.importLanguage"))
        val file = FileChooser.chooseFile(descriptor, ProjectManager.getInstance().defaultProject, null) ?: return
        val application = ApplicationManager.getApplication()
        val modalityState = ModalityState.current()
        val source = file.toNioPath()
        application.executeOnPooledThread {
            val result = ExternalLanguageRegistry.importFile(source)
            application.invokeLater({
                result.fold(
                    onSuccess = { id ->
                        MyMessageBundle.refresh()
                        refreshLanguageOptions(id)
                        setImportStatus(MyMessageBundle.message("adb.settings.importSuccess", id))
                    },
                    onFailure = { error ->
                        setImportStatus(MyMessageBundle.message("adb.settings.importFailed", error.message.orEmpty()), isError = true)
                    }
                )
            }, modalityState)
        }
    }

    private fun refreshLanguageOptions(selectedCode: String) {
        val combo = languageCombo ?: return
        val options = languageOptions()
        combo.model = DefaultComboBoxModel(options.toTypedArray())
        combo.selectedItem = options.firstOrNull { it.code == selectedCode }
        combo.applyWrapContentWidth()
    }

    override fun isModified(): Boolean {
        val settings = AdbToolsSettings.getInstance()
        return intentSpinner?.number != settings.maxIntentHistory ||
            deeplinkSpinner?.number != settings.maxDeeplinkHistory ||
            monkeySpinner?.number != settings.maxMonkeyHistory ||
            contentSpinner?.number != settings.maxContentHistory ||
            permissionSpinner?.number != settings.maxPermissionHistory ||
            inputSpinner?.number != settings.maxInputHistory ||
            keySpinner?.number != settings.maxKeyHistory ||
            wmSpinner?.number != settings.maxWmHistory ||
            settingsSpinner?.number != settings.maxSettingsHistory ||
            monkeyDefaultCrashesCheck?.isSelected != settings.monkeyDefaultIgnoreCrashes ||
            monkeyDefaultTimeoutsCheck?.isSelected != settings.monkeyDefaultIgnoreTimeouts ||
            (languageCombo?.selectedItem as? LanguageEntry)?.code != settings.languageCode
    }

    override fun apply() {
        try {
            applySettings()
        } catch (t: Throwable) {
            LOG.warn("$PLUGIN_NAME settings failed to apply", t)
            setImportStatus(MyMessageBundle.message("adb.settings.importFailed", t.message.orEmpty()), isError = true)
        }
    }

    private fun applySettings() {
        val settings = AdbToolsSettings.getInstance()
        intentSpinner?.let { settings.setMaxIntentHistory(it.number) }
        deeplinkSpinner?.let { settings.setMaxDeeplinkHistory(it.number) }
        monkeySpinner?.let { settings.setMaxMonkeyHistory(it.number) }
        contentSpinner?.let { settings.setMaxContentHistory(it.number) }
        permissionSpinner?.let { settings.setMaxPermissionHistory(it.number) }
        inputSpinner?.let { settings.setMaxInputHistory(it.number) }
        keySpinner?.let { settings.setMaxKeyHistory(it.number) }
        wmSpinner?.let { settings.setMaxWmHistory(it.number) }
        settingsSpinner?.let { settings.setMaxSettingsHistory(it.number) }
        var rebuild = settings.monkeyDefaultIgnoreCrashes != monkeyDefaultCrashesCheck?.isSelected ||
            settings.monkeyDefaultIgnoreTimeouts != monkeyDefaultTimeoutsCheck?.isSelected
        monkeyDefaultCrashesCheck?.let { settings.setMonkeyDefaultIgnoreCrashes(it.isSelected) }
        monkeyDefaultTimeoutsCheck?.let { settings.setMonkeyDefaultIgnoreTimeouts(it.isSelected) }
        val selected = (languageCombo?.selectedItem as? LanguageEntry)?.code
        if (selected != null && selected != settings.languageCode) {
            settings.setLanguage(selected)
            MyMessageBundle.refresh()
            rebuild = true
        }
        if (rebuild) refreshToolWindow()
    }

    override fun reset() {
        val settings = AdbToolsSettings.getInstance()
        intentSpinner?.number = settings.maxIntentHistory
        deeplinkSpinner?.number = settings.maxDeeplinkHistory
        monkeySpinner?.number = settings.maxMonkeyHistory
        contentSpinner?.number = settings.maxContentHistory
        permissionSpinner?.number = settings.maxPermissionHistory
        inputSpinner?.number = settings.maxInputHistory
        keySpinner?.number = settings.maxKeyHistory
        wmSpinner?.number = settings.maxWmHistory
        settingsSpinner?.number = settings.maxSettingsHistory
        monkeyDefaultCrashesCheck?.isSelected = settings.monkeyDefaultIgnoreCrashes
        monkeyDefaultTimeoutsCheck?.isSelected = settings.monkeyDefaultIgnoreTimeouts
        val options = languageOptions()
        languageCombo?.selectedItem = options.firstOrNull { it.code == settings.languageCode }
    }

    override fun disposeUIResources() {
        intentSpinner = null
        deeplinkSpinner = null
        monkeySpinner = null
        contentSpinner = null
        permissionSpinner = null
        inputSpinner = null
        keySpinner = null
        wmSpinner = null
        settingsSpinner = null
        monkeyDefaultCrashesCheck = null
        monkeyDefaultTimeoutsCheck = null
        languageCombo = null
        importStatusLabel = null
        backupStatusLabel = null
        backupLinkLabel = null
    }
}

private fun languageOptions(): List<AdbToolsConfigurable.LanguageEntry> = buildList {
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_AUTO,
            MyMessageBundle.message("adb.settings.languageAuto")
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_EN,
            GlobalLabels.LANGUAGE_ENGLISH
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_ZH,
            GlobalLabels.LANGUAGE_CHINESE
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_FR,
            GlobalLabels.LANGUAGE_FRENCH
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_RU,
            GlobalLabels.LANGUAGE_RUSSIAN
        )
    )
    ExternalLanguageRegistry.listLanguages().forEach { id ->
        add(
            AdbToolsConfigurable.LanguageEntry(
                id,
                "$id (${MyMessageBundle.message("adb.settings.languageImported")})"
            )
        )
    }
}