package com.gitalive.domain

/**
 * ADB shell command templates shared by presenters and device quick actions.
 */
object AdbShellCommands {
    const val PACKAGE_PREFIX = "package:"
    const val LIST_THIRD_PARTY_PACKAGES = "pm list packages -3"

    fun launchApp(packageName: String): String =
        "monkey -p $packageName -c android.intent.category.LAUNCHER 1"

    fun forceStop(packageName: String): String = "am force-stop $packageName"

    /** Positive integer user id, defaults to 0 (primary user). */
    fun disablePackage(packageName: String, userId: String = "0"): String =
        "pm disable-user --user $userId $packageName"

    fun enablePackage(packageName: String, userId: String = "0"): String =
        "pm enable --user $userId $packageName"

    fun clearData(packageName: String): String = "pm clear $packageName"

    const val SCREEN_OFF = "input keyevent 223"
    const val WAKE = "input keyevent 224"
    const val ROTATE_CW = "settings put system accelerometer_rotation 0; settings put system user_rotation 1"
    const val ROTATE_CCW = "settings put system accelerometer_rotation 0; settings put system user_rotation 3"
    const val DAY_MODE = "cmd uimode night no"
    const val NIGHT_MODE = "cmd uimode night yes"
    const val WIFI_ON = "svc wifi enable"
    const val WIFI_OFF = "svc wifi disable"
    const val DATA_ON = "svc data enable"
    const val DATA_OFF = "svc data disable"
    const val TOGGLE_LAYOUT_BOUNDS = "settings put global debug_layout 1; settings put global debug_layout 0"
}
