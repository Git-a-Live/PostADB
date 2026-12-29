package com.gitalive.ui.view

import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.PackageAction
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.SettingsEntry
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.gitalive.domain.WmFields

/** Input mode of the key input block; each mode consumes its own key completion list. */
enum class KeyInputMode { SINGLE, COMBINATION }

interface CommandsView {
    var onIntentSend: ((IntentFields) -> Unit)?
    var onIntentCopy: ((IntentFields) -> Unit)?
    var onIntentHistory: (() -> Unit)?
    var onDeeplinkGo: ((DeeplinkFields) -> Unit)?
    var onDeeplinkCopy: ((DeeplinkFields) -> Unit)?
    var onDeeplinkHistory: (() -> Unit)?
    var onMonkeyRun: ((MonkeyFields) -> Unit)?
    var onMonkeyStop: (() -> Unit)?
    var onMonkeyCopy: ((MonkeyFields) -> Unit)?
    var onMonkeyHistory: (() -> Unit)?
    var onContentRun: ((ContentFields) -> Unit)?
    var onContentCopy: ((ContentFields) -> Unit)?
    var onContentHistory: (() -> Unit)?
    var onPermissionRun: ((PermissionFields) -> Unit)?
    var onPermissionCopy: ((PermissionFields) -> Unit)?
    var onPermissionHistory: (() -> Unit)?
    var onInputRun: ((InputFields) -> Unit)?
    var onInputCopy: ((InputFields) -> Unit)?
    var onInputHistory: (() -> Unit)?
    var onWmRun: ((WmFields) -> Unit)?
    var onWmCopy: ((WmFields) -> Unit)?
    var onWmHistory: (() -> Unit)?
    var onSettingsRun: ((SettingsFields) -> Unit)?
    var onSettingsCopy: ((SettingsFields) -> Unit)?
    var onSettingsHistory: (() -> Unit)?
    var onSettingsLoadEntries: ((SettingsNamespace, String) -> Unit)?
    var onInstall: ((String, String, String) -> Unit)?
    var onLoadPackages: (() -> Unit)?
    var onPackageAction: ((PackageAction, String, String) -> Unit)?
    var onPushFile: ((String, String) -> Unit)?
    var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)?
    var onCancelDirectoryListings: (() -> Unit)?
    var onKeySend: ((KeyInputFields) -> Unit)?
    var onKeyCopy: ((KeyInputFields) -> Unit)?
    var onKeyHistory: (() -> Unit)?
    var onTextSend: ((String, String) -> Unit)?
    var onKeyCompletionQuery: ((KeyInputMode, String) -> List<String>)?

    fun setIntentFields(fields: IntentFields)
    fun showIntentHistory(history: List<String>, onPick: (String) -> Unit)
    fun setDeeplinkFields(fields: DeeplinkFields)
    fun setMonkeyFields(fields: MonkeyFields)
    fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean)
    fun setContentFields(fields: ContentFields)
    fun showContentHistory(history: List<String>, onPick: (String) -> Unit)
    fun setPermissionFields(fields: PermissionFields)
    fun showPermissionHistory(history: List<String>, onPick: (String) -> Unit)
    fun setInputFields(fields: InputFields)
    fun showInputHistory(history: List<String>, onPick: (String) -> Unit)
    fun setKeyFields(fields: KeyInputFields)
    fun showKeyHistory(history: List<String>, onPick: (String) -> Unit)
    fun setWmFields(fields: WmFields)
    fun showWmHistory(history: List<String>, onPick: (String) -> Unit)
    fun setSettingsFields(fields: SettingsFields)
    fun showSettingsHistory(history: List<String>, onPick: (String) -> Unit)
    fun setSettingsEntriesBusy(busy: Boolean)
    fun showSettingsEntries(namespace: String, entries: List<SettingsEntry>)
    fun copyToClipboard(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
    fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit)
    /** Shows a command result dialog; [isError] renders the summary in the error color. */
    fun showResultDialog(title: String, summary: String, output: String, isError: Boolean = false)

    /** Asks the user to confirm a persistent settings change; returns true only on explicit confirm. */
    fun confirm(title: String, message: String): Boolean

    /** Shows install status text; [isError] renders it in the error color. */
    fun setInstallStatus(message: String, tooltip: String?, isError: Boolean = false)

    /** Shows the packages section status text; [isError] renders it in the error color. */
    fun setStatus(message: String, isError: Boolean = false)
    fun setPackages(packages: List<String>)
    fun clearPackages()
    fun clearPackageList()
    fun setPackageHistory(history: List<String>)
    /** Shows file transfer status text; [isError] renders it in the error color. */
    fun setTransferStatus(message: String, tooltip: String?, isError: Boolean = false)
    fun showHistory(records: List<String>)
    fun clearTextInput()
    fun setKeyEventHint(message: String?)
}
