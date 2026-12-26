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

    /** Global setting mirroring the Wi-Fi enabled state. */
    const val READ_WIFI = "settings get global wifi_on"

    /** Global setting mirroring the mobile data enabled state. */
    const val READ_MOBILE_DATA = "settings get global mobile_data"

    /** System property backing the "Show layout bounds" developer option. */
    const val LAYOUT_BOUNDS_PROPERTY = "debug.layout"

    /** Binder transaction code IBinder.SYSPROPS_TRANSACTION, used by SystemPropPoker to reload properties. */
    const val SYSPROPS_TRANSACTION_CODE = "1599295570"

    /** Reads the layout bounds property; empty or "0"/"false" means disabled. */
    const val READ_LAYOUT_BOUNDS = "getprop $LAYOUT_BOUNDS_PROPERTY"

    /** Writes the layout bounds property and pokes binder services so running windows reload it. */
    fun setLayoutBounds(enabled: Boolean): String =
        "setprop $LAYOUT_BOUNDS_PROPERTY ${if (enabled) "true" else "false"}; " +
            "service call activity $SYSPROPS_TRANSACTION_CODE"

    const val READ_AIRPLANE_MODE = "cmd connectivity airplane-mode"
    const val AIRPLANE_ON = "cmd connectivity airplane-mode enable"
    const val AIRPLANE_OFF = "cmd connectivity airplane-mode disable"

    const val READ_BLUETOOTH = "cmd bluetooth_manager status"
    const val BLUETOOTH_ON = "cmd bluetooth_manager enable"
    const val BLUETOOTH_OFF = "cmd bluetooth_manager disable"

    const val PRIVATE_DNS_MODE_KEY = "private_dns_mode"
    const val PRIVATE_DNS_SPECIFIER_KEY = "private_dns_specifier"
    const val PRIVATE_DNS_OFF = "off"
    const val PRIVATE_DNS_OPPORTUNISTIC = "opportunistic"
    const val PRIVATE_DNS_HOSTNAME = "hostname"

    /** Reads the private DNS mode; returns "off", "opportunistic" or "hostname". */
    val READ_PRIVATE_DNS_MODE = "settings get global $PRIVATE_DNS_MODE_KEY"

    /** Reads the private DNS hostname used when the mode is "hostname". */
    val READ_PRIVATE_DNS_SPECIFIER = "settings get global $PRIVATE_DNS_SPECIFIER_KEY"

    fun setPrivateDnsMode(mode: String): String =
        "settings put global $PRIVATE_DNS_MODE_KEY $mode"

    fun setPrivateDnsSpecifier(hostname: String): String =
        "settings put global $PRIVATE_DNS_SPECIFIER_KEY $hostname"
}
