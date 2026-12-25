package com.gitalive.ui.view

interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?

    fun setQuickCommandStatus(message: String, tooltip: String?)
}
