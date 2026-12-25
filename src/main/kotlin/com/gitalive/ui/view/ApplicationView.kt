package com.gitalive.ui.view

interface ApplicationView {
    var onInstall: ((String) -> Unit)?
    var onLoadPackages: (() -> Unit)?
    var onStartApp: ((String) -> Unit)?
    var onForceStopApp: ((String) -> Unit)?
    var onWipeData: ((String) -> Unit)?
    var onUninstallApp: ((String) -> Unit)?

    fun setInstallStatus(message: String, tooltip: String?)
    fun setStatus(message: String)
    fun setPackages(packages: List<String>)
    fun clearPackages()
    fun setPackageHistory(history: List<String>)
}
