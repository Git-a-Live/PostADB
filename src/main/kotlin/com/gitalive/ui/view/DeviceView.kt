package com.gitalive.ui.view

interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?
    var onCommandRun: ((String) -> Unit)?
    var onCommandSave: ((String) -> Unit)?
    var onCommandDelete: ((String) -> Unit)?
    var onCommandHistory: (() -> Unit)?
    var onCommandCompletionQuery: ((String) -> List<String>)?

    fun setOutput(text: String)
    fun setCustomCommands(commands: List<String>)
    fun setCommandStatus(message: String)
    fun setCommandInput(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
}
