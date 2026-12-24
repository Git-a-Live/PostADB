package com.gitalive.ui.view

import com.gitalive.domain.DeviceDirectoryListing

interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?
    var onPushFile: ((String, String) -> Unit)?
    var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)?
    var onCancelDirectoryListings: (() -> Unit)?
    var onKeyClick: ((Int) -> Unit)?
    var onManualKeySend: ((String) -> Unit)?
    var onTextSend: ((String) -> Unit)?
    var onKeyCompletionQuery: ((String) -> List<String>)?

    fun setQuickCommandStatus(message: String, tooltip: String?)
    fun setTransferStatus(message: String, tooltip: String?)
    fun showHistory(records: List<String>)
    fun clearTextInput()
}
