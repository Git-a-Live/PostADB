package com.gitalive.ui.view

import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.PackageAction

interface CommonOperationsView {
    var onInstall: ((String, String, String) -> Unit)?
    var onLoadPackages: (() -> Unit)?
    var onPackageAction: ((PackageAction, String, String) -> Unit)?
    var onPushFile: ((String, String) -> Unit)?
    var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)?
    var onCancelDirectoryListings: (() -> Unit)?
    var onManualKeySend: ((String, String, String) -> Unit)?
    var onTextSend: ((String, String) -> Unit)?
    var onKeyCompletionQuery: ((String) -> List<String>)?

    fun setInstallStatus(message: String, tooltip: String?)
    fun setStatus(message: String)
    fun setPackages(packages: List<String>)
    fun clearPackages()
    fun clearPackageList()
    fun setPackageHistory(history: List<String>)
    fun setTransferStatus(message: String, tooltip: String?)
    fun showHistory(records: List<String>)
    fun clearTextInput()
    fun setKeyEventHint(message: String?)
}
