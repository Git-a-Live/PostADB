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
    /** Reads the configured night mode; returns `Night mode: yes|no|auto|custom*`. */
    const val READ_NIGHT_MODE = "cmd uimode night"
    const val DAY_MODE = "cmd uimode night no"
    const val NIGHT_MODE = "cmd uimode night yes"
    const val AUTO_MODE = "cmd uimode night auto"
    const val WIFI_ON = "svc wifi enable"
    const val WIFI_OFF = "svc wifi disable"
    const val DATA_ON = "svc data enable"
    const val DATA_OFF = "svc data disable"

    /** Global setting mirroring the Wi-Fi enabled state. */
    const val READ_WIFI = "settings get global wifi_on"

    /** Global setting mirroring the mobile data enabled state. */
    const val READ_MOBILE_DATA = "settings get global mobile_data"

    /** Binder transaction code IBinder.SYSPROPS_TRANSACTION, used by SystemPropPoker to reload properties. */
    const val SYSPROPS_TRANSACTION_CODE = "1599295570"

    const val READ_AIRPLANE_MODE = "cmd connectivity airplane-mode"
    const val AIRPLANE_ON = "cmd connectivity airplane-mode enable"
    const val AIRPLANE_OFF = "cmd connectivity airplane-mode disable"

    /** Settings.Global flag mirrored from the Bluetooth adapter state; `cmd bluetooth_manager status` is not available on all releases. */
    const val READ_BLUETOOTH = "settings get global bluetooth_on"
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

    /** Settings.System "Show taps" developer option (Settings.System.SHOW_TOUCHES). */
    const val SHOW_TOUCHES_SYSTEM_KEY = "show_touches"
    const val READ_SHOW_TOUCHES = "settings get system $SHOW_TOUCHES_SYSTEM_KEY"
    fun setShowTouches(enabled: Boolean): String =
        "settings put system $SHOW_TOUCHES_SYSTEM_KEY ${if (enabled) "1" else "0"}"

    /** Settings.System "Pointer location" developer option (Settings.System.POINTER_LOCATION). */
    const val POINTER_LOCATION_SYSTEM_KEY = "pointer_location"
    const val READ_POINTER_LOCATION = "settings get system $POINTER_LOCATION_SYSTEM_KEY"
    fun setPointerLocation(enabled: Boolean): String =
        "settings put system $POINTER_LOCATION_SYSTEM_KEY ${if (enabled) "1" else "0"}"

    /**
     * Settings.Global "Force RTL layout direction" (Settings.Global.DEVELOPMENT_FORCE_RTL).
     * Settings.RtlLayoutPreferenceController writes both the global setting and the system property,
     * then refreshes locales; the property is what TextUtils.getLayoutDirectionFromLocale reads.
     */
    const val FORCE_RTL_GLOBAL_KEY = "debug.force_rtl"
    const val FORCE_RTL_PROPERTY = "debug.force_rtl"
    const val READ_FORCE_RTL = "settings get global $FORCE_RTL_GLOBAL_KEY"
    fun setForceRtl(enabled: Boolean): String =
        "settings put global $FORCE_RTL_GLOBAL_KEY ${if (enabled) "1" else "0"}; " +
            "setprop $FORCE_RTL_PROPERTY ${if (enabled) "true" else "false"}; " +
            "service call activity $SYSPROPS_TRANSACTION_CODE"

    /**
     * Settings.Global "Stay awake" (Settings.Global.STAY_ON_WHILE_PLUGGED_IN).
     * Value is an OR mask of BatteryManager.BATTERY_PLUGGED_*: AC=1, USB=2, WIRELESS=4, DOCK=8;
     * the Settings switch writes all bits (15) when enabled and 0 when disabled.
     */
    const val STAY_AWAKE_GLOBAL_KEY = "stay_on_while_plugged_in"
    const val STAY_AWAKE_ALL = 15
    const val READ_STAY_AWAKE = "settings get global $STAY_AWAKE_GLOBAL_KEY"
    fun setStayAwake(enabled: Boolean): String =
        "settings put global $STAY_AWAKE_GLOBAL_KEY ${if (enabled) STAY_AWAKE_ALL else 0}"

    /** Settings.Global "Don't keep activities" developer option (Settings.Global.ALWAYS_FINISH_ACTIVITIES). */
    const val ALWAYS_FINISH_ACTIVITIES_GLOBAL_KEY = "always_finish_activities"
    const val READ_ALWAYS_FINISH_ACTIVITIES = "settings get global $ALWAYS_FINISH_ACTIVITIES_GLOBAL_KEY"
    fun setAlwaysFinishActivities(enabled: Boolean): String =
        "settings put global $ALWAYS_FINISH_ACTIVITIES_GLOBAL_KEY ${if (enabled) "1" else "0"}"

    /**
     * Animation scale settings read together in one shell call (window, transition, animator);
     * the output holds one value per line in that order.
     */
    const val WINDOW_ANIMATION_SCALE_KEY = "window_animation_scale"
    const val TRANSITION_ANIMATION_SCALE_KEY = "transition_animation_scale"
    const val ANIMATOR_DURATION_SCALE_KEY = "animator_duration_scale"
    val READ_ANIMATION_SCALES =
        "settings get global $WINDOW_ANIMATION_SCALE_KEY; " +
            "settings get global $TRANSITION_ANIMATION_SCALE_KEY; " +
            "settings get global $ANIMATOR_DURATION_SCALE_KEY"

    /** Sets all three animation scales to 0 when disabling animations, or 1x when restoring defaults. */
    fun setAnimationsDisabled(disabled: Boolean): String {
        val value = if (disabled) "0" else "1"
        return "settings put global $WINDOW_ANIMATION_SCALE_KEY $value; " +
            "settings put global $TRANSITION_ANIMATION_SCALE_KEY $value; " +
            "settings put global $ANIMATOR_DURATION_SCALE_KEY $value"
    }
}
