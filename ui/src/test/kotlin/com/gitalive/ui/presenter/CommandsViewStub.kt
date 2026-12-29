package com.gitalive.ui.presenter

import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PackageAction
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.SettingsEntry
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.gitalive.domain.WmFields
import com.gitalive.ui.view.CommandsView
import com.gitalive.ui.view.KeyInputMode

/** Open no-op implementation of [CommandsView] shared by presenter test doubles. */
internal open class CommandsViewStub : CommandsView {
    override var onIntentSend: ((IntentFields) -> Unit)? = null
    override var onIntentCopy: ((IntentFields) -> Unit)? = null
    override var onIntentHistory: (() -> Unit)? = null
    override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
    override var onDeeplinkHistory: (() -> Unit)? = null
    override var onMonkeyRun: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyStop: (() -> Unit)? = null
    override var onMonkeyCopy: ((MonkeyFields) -> Unit)? = null
    override var onMonkeyHistory: (() -> Unit)? = null
    override var onContentRun: ((ContentFields) -> Unit)? = null
    override var onContentCopy: ((ContentFields) -> Unit)? = null
    override var onContentHistory: (() -> Unit)? = null
    override var onPermissionRun: ((PermissionFields) -> Unit)? = null
    override var onPermissionCopy: ((PermissionFields) -> Unit)? = null
    override var onPermissionHistory: (() -> Unit)? = null
    override var onInputRun: ((InputFields) -> Unit)? = null
    override var onInputCopy: ((InputFields) -> Unit)? = null
    override var onInputHistory: (() -> Unit)? = null
    override var onWmRun: ((WmFields) -> Unit)? = null
    override var onWmCopy: ((WmFields) -> Unit)? = null
    override var onWmHistory: (() -> Unit)? = null
    override var onSettingsRun: ((SettingsFields) -> Unit)? = null
    override var onSettingsCopy: ((SettingsFields) -> Unit)? = null
    override var onSettingsHistory: (() -> Unit)? = null
    override var onSettingsLoadEntries: ((SettingsNamespace, String) -> Unit)? = null
    override var onInstall: ((String, String, String) -> Unit)? = null
    override var onLoadPackages: (() -> Unit)? = null
    override var onPackageAction: ((PackageAction, String, String) -> Unit)? = null
    override var onPushFile: ((String, String) -> Unit)? = null
    override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
    override var onCancelDirectoryListings: (() -> Unit)? = null
    override var onKeySend: ((KeyInputFields) -> Unit)? = null
    override var onKeyCopy: ((KeyInputFields) -> Unit)? = null
    override var onKeyHistory: (() -> Unit)? = null
    override var onTextSend: ((String, String) -> Unit)? = null
    override var onKeyCompletionQuery: ((KeyInputMode, String) -> List<String>)? = null

    override fun setIntentFields(fields: IntentFields) = Unit
    override fun showIntentHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setDeeplinkFields(fields: DeeplinkFields) = Unit
    override fun setMonkeyFields(fields: MonkeyFields) = Unit
    override fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean) = Unit
    override fun setContentFields(fields: ContentFields) = Unit
    override fun showContentHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setPermissionFields(fields: PermissionFields) = Unit
    override fun showPermissionHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setInputFields(fields: InputFields) = Unit
    override fun showInputHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setKeyFields(fields: KeyInputFields) = Unit
    override fun showKeyHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setWmFields(fields: WmFields) = Unit
    override fun showWmHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setSettingsFields(fields: SettingsFields) = Unit
    override fun showSettingsHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun setSettingsEntriesBusy(busy: Boolean) = Unit
    override fun showSettingsEntries(namespace: String, entries: List<SettingsEntry>) = Unit
    override fun copyToClipboard(text: String) = Unit
    override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    override fun showResultDialog(title: String, summary: String, output: String, isError: Boolean) = Unit
    override fun confirm(title: String, message: String): Boolean = true
    override fun setInstallStatus(message: String, tooltip: String?, isError: Boolean) = Unit
    override fun setStatus(message: String, isError: Boolean) = Unit
    override fun setPackages(packages: List<String>) = Unit
    override fun clearPackages() = Unit
    override fun clearPackageList() = Unit
    override fun setPackageHistory(history: List<String>) = Unit
    override fun setTransferStatus(message: String, tooltip: String?, isError: Boolean) = Unit
    override fun showHistory(records: List<String>) = Unit
    override fun clearTextInput() = Unit
    override fun setKeyEventHint(message: String?) = Unit
}
