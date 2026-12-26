package com.gitalive.domain

import com.gitalive.MyMessageBundle

/**
 * Package operations executed from the common operations tab.
 */
enum class PackageAction {
    START,
    FORCE_STOP,
    WIPE_DATA,
    UNINSTALL,
    DISABLE,
    ENABLE;

    val labelKey: String
        get() = when (this) {
            START -> "adb.app.start"
            FORCE_STOP -> "adb.app.forceStop"
            WIPE_DATA -> "adb.app.wipeData"
            UNINSTALL -> "adb.app.uninstall"
            DISABLE -> "adb.app.disable"
            ENABLE -> "adb.app.enable"
        }

    fun label(): String = MyMessageBundle.message(labelKey)
}
