package com.gitalive.ui.view

import com.gitalive.domain.DeeplinkFields

interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?
    var onDeeplinkGo: ((DeeplinkFields) -> Unit)?
    var onDeeplinkCopy: ((DeeplinkFields) -> Unit)?
    var onDeeplinkHistory: (() -> Unit)?
    var onShellRun: ((String) -> Unit)?

    fun setDeeplinkStatus(message: String, tooltip: String?)
    fun setDeeplinkFields(fields: DeeplinkFields)
    fun setShellOutput(text: String)
    fun copyToClipboard(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
}
