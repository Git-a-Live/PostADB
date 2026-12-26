package com.gitalive.settings

import com.gitalive.ExternalLanguageRegistry
import com.gitalive.MyMessageBundle
import com.gitalive.PLUGIN_NAME
import com.gitalive.refreshToolWindow
import com.gitalive.systemTemplateLanguageCode
import com.gitalive.ui.applyWrapContentWidth
import com.gitalive.ui.installOverflowTooltip
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.charset.StandardCharsets
import java.nio.file.Files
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
    private var wmSpinner: JBIntSpinner? = null
    private var monkeyDefaultCrashesCheck: JBCheckBox? = null
    private var monkeyDefaultTimeoutsCheck: JBCheckBox? = null
    private var languageCombo: ComboBox<LanguageEntry>? = null
    private var importStatusLabel: JBLabel? = null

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
        val wm = JBIntSpinner(
            settings.maxWmHistory,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )
        wmSpinner = wm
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

        val actionButtons = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.RIGHT, CONTROL_GAP, 0)).apply {
            add(exportButton)
            add(importButton)
        }
        val languageRow = JBPanel<JBPanel<*>>(BorderLayout(CONTROL_GAP, 0)).apply {
            add(language, BorderLayout.CENTER)
            add(actionButtons, BorderLayout.EAST)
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
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxWmRecords"), wm)
            .addComponentToRightColumn(hintLabel(hint))
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.monkeyDefaults"), monkeyFlagsRow)
            .addVerticalGap(JBUI.scale(CONTROL_GAP))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.language"), languageRow)
            .addComponentToRightColumn(hintLabel(MyMessageBundle.message("adb.settings.languageHint")))
            .addComponentToRightColumn(statusLabel)
            .addComponentFillVertically(JBPanel<JBPanel<*>>(), 0)
            .panel
            .apply { border = JBUI.Borders.empty(CONTENT_INSET) }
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
                importStatusLabel?.text = MyMessageBundle.message(
                    "adb.settings.exportSuccess",
                    target.file.name
                )
            },
            onFailure = { error ->
                importStatusLabel?.text = MyMessageBundle.message("adb.settings.importFailed", error.message.orEmpty())
            }
        )
    }

    private fun importLanguageFile() {
        val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("properties")
            .withTitle(MyMessageBundle.message("adb.settings.importLanguage"))
        val file = FileChooser.chooseFile(descriptor, ProjectManager.getInstance().defaultProject, null) ?: return
        ExternalLanguageRegistry.importFile(file.toNioPath()).fold(
            onSuccess = { id ->
                MyMessageBundle.refresh()
                refreshLanguageOptions(id)
                importStatusLabel?.text = MyMessageBundle.message("adb.settings.importSuccess", id)
            },
            onFailure = { error ->
                importStatusLabel?.text = MyMessageBundle.message("adb.settings.importFailed", error.message.orEmpty())
            }
        )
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
            wmSpinner?.number != settings.maxWmHistory ||
            monkeyDefaultCrashesCheck?.isSelected != settings.monkeyDefaultIgnoreCrashes ||
            monkeyDefaultTimeoutsCheck?.isSelected != settings.monkeyDefaultIgnoreTimeouts ||
            (languageCombo?.selectedItem as? LanguageEntry)?.code != settings.languageCode
    }

    override fun apply() {
        try {
            applySettings()
        } catch (t: Throwable) {
            LOG.warn("$PLUGIN_NAME settings failed to apply", t)
            importStatusLabel?.text = MyMessageBundle.message("adb.settings.importFailed", t.message.orEmpty())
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
        wmSpinner?.let { settings.setMaxWmHistory(it.number) }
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
        wmSpinner?.number = settings.maxWmHistory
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
        wmSpinner = null
        monkeyDefaultCrashesCheck = null
        monkeyDefaultTimeoutsCheck = null
        languageCombo = null
        importStatusLabel = null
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
            MyMessageBundle.message("adb.settings.languageEnglish")
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_ZH,
            MyMessageBundle.message("adb.settings.languageChinese")
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_FR,
            MyMessageBundle.message("adb.settings.languageFrench")
        )
    )
    add(
        AdbToolsConfigurable.LanguageEntry(
            AdbToolsSettings.LANGUAGE_RU,
            MyMessageBundle.message("adb.settings.languageRussian")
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