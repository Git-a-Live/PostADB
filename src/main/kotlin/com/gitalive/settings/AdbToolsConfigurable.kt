package com.gitalive.settings

import com.gitalive.MyMessageBundle
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import javax.swing.JComponent

/**
 * Settings entry under Other Settings for ADBToolsWithGUI.
 */
class AdbToolsConfigurable : SearchableConfigurable {

    companion object {
        private const val CONTENT_INSET = 10
    }

    private var intentSpinner: JBIntSpinner? = null
    private var deeplinkSpinner: JBIntSpinner? = null

    override fun getId(): String = "com.gitalive.ADBToolsSettings"

    override fun getDisplayName(): String = "ADBToolsWithGUI"

    override fun createComponent(): JComponent {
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
        val hint = MyMessageBundle.message(
            "adb.settings.historyHint",
            AdbToolsSettings.DEFAULT_MAX_HISTORY,
            AdbToolsSettings.MIN_HISTORY,
            AdbToolsSettings.MAX_HISTORY
        )

        fun hintLabel(): JBLabel = JBLabel(hint).apply {
            foreground = JBUI.CurrentTheme.ContextHelp.FOREGROUND
        }

        return FormBuilder.createFormBuilder()
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxIntentRecords"), intent)
            .addComponentToRightColumn(hintLabel())
            .addVerticalGap(JBUI.scale(6))
            .addLabeledComponent(MyMessageBundle.message("adb.settings.maxDeeplinkRecords"), deeplink)
            .addComponentToRightColumn(hintLabel())
            .addComponentFillVertically(JBPanel<JBPanel<*>>(), 0)
            .panel
            .apply { border = JBUI.Borders.empty(CONTENT_INSET) }
    }

    override fun isModified(): Boolean {
        val settings = AdbToolsSettings.getInstance()
        return intentSpinner?.number != settings.maxIntentHistory ||
            deeplinkSpinner?.number != settings.maxDeeplinkHistory
    }

    override fun apply() {
        val settings = AdbToolsSettings.getInstance()
        intentSpinner?.let { settings.setMaxIntentHistory(it.number) }
        deeplinkSpinner?.let { settings.setMaxDeeplinkHistory(it.number) }
    }

    override fun reset() {
        val settings = AdbToolsSettings.getInstance()
        intentSpinner?.number = settings.maxIntentHistory
        deeplinkSpinner?.number = settings.maxDeeplinkHistory
    }

    override fun disposeUIResources() {
        intentSpinner = null
        deeplinkSpinner = null
    }
}
