package com.gitalive.ui.view

import com.gitalive.domain.DeviceDirectoryListing

interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?
    var onCommandRun: ((String) -> Unit)?
    var onCommandSave: ((String) -> Unit)?
    var onCommandDelete: ((String) -> Unit)?
    var onCommandHistory: (() -> Unit)?
    var onCommandCompletionQuery: ((String) -> List<String>)?
    var onPushFile: ((String, String) -> Unit)?
    var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)?
    var onCancelDirectoryListings: (() -> Unit)?

    fun setOutput(text: String)
    fun setCustomCommands(commands: List<String>)
    fun setCommandStatus(message: String)
    fun setCommandInput(text: String)
    fun setTransferStatus(message: String, tooltip: String?)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
}
