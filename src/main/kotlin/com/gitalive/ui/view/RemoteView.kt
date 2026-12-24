package com.gitalive.ui.view

import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.MonkeyFields

interface RemoteView {
    var onDeeplinkGo: ((DeeplinkFields) -> Unit)?
    var onDeeplinkCopy: ((DeeplinkFields) -> Unit)?
    var onDeeplinkHistory: (() -> Unit)?
    var onMonkeyRun: ((MonkeyFields) -> Unit)?
    var onMonkeyStop: (() -> Unit)?
    var onMonkeyCopy: ((MonkeyFields) -> Unit)?
    var onMonkeyHistory: (() -> Unit)?
    var onCommandRun: ((String) -> Unit)?
    var onCommandSave: ((String) -> Unit)?
    var onCommandDelete: ((String) -> Unit)?
    var onCommandHistory: (() -> Unit)?
    var onCommandCompletionQuery: ((String) -> List<String>)?

    fun setDeeplinkStatus(message: String, tooltip: String?)
    fun setDeeplinkFields(fields: DeeplinkFields)
    fun setMonkeyStatus(message: String, tooltip: String?)
    fun setMonkeyFields(fields: MonkeyFields)
    fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean)
    fun copyToClipboard(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
    fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit)
    fun showCommandHistory(history: List<String>, onPick: (String) -> Unit)
    fun setCustomCommands(commands: List<String>)
    fun setCommandStatus(message: String)
    fun setCommandInput(text: String)
    fun setOutput(text: String)
}
