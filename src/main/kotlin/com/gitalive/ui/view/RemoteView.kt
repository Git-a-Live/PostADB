package com.gitalive.ui.view

interface RemoteView {
    var onKeyClick: ((Int) -> Unit)?
    var onManualKeySend: ((String) -> Unit)?
    var onTextSend: ((String) -> Unit)?
    var onKeyCompletionQuery: ((String) -> List<String>)?

    fun showHistory(records: List<String>)
    fun clearTextInput()
}
