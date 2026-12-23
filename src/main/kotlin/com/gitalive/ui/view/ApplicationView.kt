package com.gitalive.ui.view

import com.gitalive.domain.IntentFields

interface ApplicationView {
    var onInstall: ((String) -> Unit)?
    var onLoadPackages: (() -> Unit)?
    var onStartApp: ((String) -> Unit)?
    var onForceStopApp: ((String) -> Unit)?
    var onWipeData: ((String) -> Unit)?
    var onUninstallApp: ((String) -> Unit)?
    var onIntentSend: ((IntentFields) -> Unit)?
    var onIntentCopy: ((IntentFields) -> Unit)?
    var onIntentHistory: (() -> Unit)?

    fun setInstallStatus(message: String, tooltip: String?)
    fun setStatus(message: String)
    fun setPackages(packages: List<String>)
    fun clearPackages()
    fun setPackageHistory(history: List<String>)
    fun setIntentStatus(message: String, tooltip: String?)
    fun setIntentFields(fields: IntentFields)
    fun copyToClipboard(text: String)
    fun showIntentHistory(history: List<String>, onPick: (String) -> Unit)
}
