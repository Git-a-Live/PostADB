package com.gitalive.ui.view

import com.gitalive.domain.DeeplinkFields

interface RemoteView {
    var onKeyClick: ((Int) -> Unit)?
    var onManualKeySend: ((String) -> Unit)?
    var onTextSend: ((String) -> Unit)?
    var onKeyCompletionQuery: ((String) -> List<String>)?
    var onDeeplinkGo: ((DeeplinkFields) -> Unit)?
    var onDeeplinkCopy: ((DeeplinkFields) -> Unit)?
    var onDeeplinkHistory: (() -> Unit)?

    fun showHistory(records: List<String>)
    fun clearTextInput()
    fun setDeeplinkStatus(message: String, tooltip: String?)
    fun setDeeplinkFields(fields: DeeplinkFields)
    fun copyToClipboard(text: String)
    fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit)
}
