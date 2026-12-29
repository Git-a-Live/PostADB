package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.MyMessageBundle
import com.gitalive.domain.SettingsAction
import com.gitalive.domain.SettingsCommandCodec
import com.gitalive.domain.SettingsEntry
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.util.ui.JBUI
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JPanel

internal class SettingsSection(project: Project) : CommandSection(project) {
    var onRun: ((SettingsFields) -> Unit)? = null
    var onCopy: ((SettingsFields) -> Unit)? = null
    var onHistory: (() -> Unit)? = null
    var onLoadEntries: ((SettingsNamespace, String) -> Unit)? = null

    private val actionCombo = ComboBox(
        DefaultComboBoxModel(SettingsAction.entries.map { MyMessageBundle.message(SettingsCommandCodec.actionLabelKey(it)) }.toTypedArray())
    )
    private val namespaceCombo = ComboBox(
        DefaultComboBoxModel(SettingsNamespace.entries.map { it.value }.toTypedArray())
    )
    private val keyField = HistoryFields.stored(HistoryFields.Keys.SETTING_KEY, FieldHints.SETTING_KEY)
    private val valueField = HistoryFields.stored(HistoryFields.Keys.SETTING_VALUE, FieldHints.SETTING_VALUE)
    private val userField = HistoryFields.stored(HistoryFields.Keys.SETTING_USER, MyMessageBundle.message("adb.setting.userHint"), 10).apply {
        toolTipText = MyMessageBundle.message("adb.setting.userHint")
    }
    private val loadEntriesButton = AccentButton(MyMessageBundle.message("adb.setting.deviceEntries")).apply {
        applyWrapContentSize(accentControlHeight())
        toolTipText = MyMessageBundle.message("adb.setting.deviceEntries.tooltip")
        addActionListener { onLoadEntries?.invoke(currentNamespace(), userField.text.trim()) }
    }

    init {
        namespaceCombo.selectedIndex = SettingsNamespace.entries.indexOf(SettingsNamespace.GLOBAL)
        addRow("adb.setting.actionLabel", actionCombo)
        addRow("adb.setting.namespaceLabel", namespaceCombo)
        val keyRow = JPanel(GridBagLayout()).apply {
            add(keyField, GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
            add(loadEntriesButton, GridBagConstraints().apply {
                gridx = 1; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insets(
                    0,
                    PanelStyle.BUTTON_GAP + PrimaryButton.outlineInsetPx(),
                    0,
                    PrimaryButton.outlineInsetPx()
                )
            })
        }
        addRow("adb.setting.keyLabel", keyRow) { currentAction() != SettingsAction.LIST }
        addRow("adb.setting.valueLabel", valueField) { currentAction() == SettingsAction.PUT }
        addRow("adb.setting.userLabel", userField)
        addActions(
            "adb.setting.run", "adb.setting.copy", "adb.setting.history",
            onRun = { recordHistory(); onRun?.invoke(currentFields()) },
            onCopy = { recordHistory(); onCopy?.invoke(currentFields()) },
            onHistory = { onHistory?.invoke() }
        )
        actionCombo.addActionListener { refreshVisibility() }
        refreshVisibility()
    }

    private fun currentAction(): SettingsAction =
        SettingsAction.entries.getOrElse(actionCombo.selectedIndex) { SettingsAction.GET }

    private fun currentNamespace(): SettingsNamespace =
        SettingsNamespace.entries.getOrElse(namespaceCombo.selectedIndex) { SettingsNamespace.GLOBAL }

    fun currentFields(): SettingsFields = SettingsFields(
        action = currentAction(),
        namespace = currentNamespace(),
        key = keyField.text.trim(),
        value = valueField.text.trim(),
        user = userField.text.trim(),
    )

    fun setFields(fields: SettingsFields) {
        actionCombo.selectedIndex = SettingsAction.entries.indexOf(fields.action).coerceAtLeast(0)
        namespaceCombo.selectedIndex = SettingsNamespace.entries.indexOf(fields.namespace).coerceAtLeast(0)
        keyField.text = fields.key
        valueField.text = fields.value
        userField.text = fields.user
        refreshVisibility()
    }

    fun showHistory(history: List<String>, onPick: (String) -> Unit) {
        showHistoryDialog("adb.setting.historyTitle", "adb.setting.historyEmpty", history, onPick)
    }

    fun setEntriesBusy(busy: Boolean) {
        loadEntriesButton.isEnabled = !busy
    }

    fun showEntries(namespace: String, entries: List<SettingsEntry>) {
        SettingsEntriesDialog(project, namespace, entries) { entry ->
            keyField.text = entry.key
            valueField.text = entry.value
        }.show()
    }

    fun recordHistory() {
        listOf(keyField, valueField, userField).forEach { HistoryFields.record(it) }
    }
}
