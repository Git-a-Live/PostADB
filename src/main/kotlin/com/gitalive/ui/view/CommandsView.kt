package com.gitalive.ui.view

import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.PackageAction
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.WmFields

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
    var onInstall: ((String, String, String) -> Unit)?
    var onLoadPackages: (() -> Unit)?
    var onPackageAction: ((PackageAction, String, String) -> Unit)?
    var onPushFile: ((String, String) -> Unit)?
    var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)?
    var onCancelDirectoryListings: (() -> Unit)?
    var onManualKeySend: ((String, String, String) -> Unit)?
    var onTextSend: ((String, String) -> Unit)?
    var onKeyCompletionQuery: ((String) -> List<String>)?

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
    fun setWmFields(fields: WmFields)
    fun showWmHistory(history: List<String>, onPick: (String) -> Unit)
    fun copyToClipboard(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
    fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit)
    /** Shows a command result dialog; [isError] renders the summary in the error color. */
    fun showResultDialog(title: String, summary: String, output: String, isError: Boolean = false)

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
