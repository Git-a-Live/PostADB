package com.gitalive

/**
 * Plugin display name used by UI labels, diagnostic logs and exported language templates.
 * Kept as a compile-time constant so imported language resources cannot override it.
 */
public const val PLUGIN_NAME = "PostADB"

/** Project homepage and issue tracker URL. */
public const val PLUGIN_HOMEPAGE_URL = "https://github.com/Git-a-Live/PostADB"

/** Repository slug shown on the settings homepage link. */
public const val PLUGIN_REPOSITORY_SLUG = "Git-a-Live/PostADB"

/** Non-translatable sample/placeholder values shown in input fields. */
object FieldHints {
    const val CONNECT_IP = "192.168.1.100:5555"
    const val KEY_EVENT_DELAY = "100"
    const val KEY_EVENT_DURATION = "500"
    const val INTENT_OPTIONS = "--user 0"
    const val INTENT_ACTION = "com.example.ACTION"
    const val INTENT_DATA = "demo://open?id=1"
    const val INTENT_MIME = "text/plain"
    const val INTENT_CATEGORY = "android.intent.category.DEFAULT"
    const val INTENT_COMPONENT = "com.example.app/.MainActivity"
    const val INTENT_PACKAGE = "com.example.app"
    const val INTENT_FLAGS = "0x10000000"
    const val DEEPLINK_ACTION = "android.intent.action.VIEW"
    const val DEEPLINK_SCHEME = "demo"
    const val DEEPLINK_HOST = "example.com"
    const val DEEPLINK_PATH = "detail/1"
    const val DEEPLINK_OPTIONS = "-p com.example.app -f 0x10000000 -W"
    const val DEEPLINK_QUERY = "id=1"
    const val MONKEY_PACKAGE = "com.example.app"
    const val MONKEY_COUNT = "500"
    const val MONKEY_SEED = "42"
    const val MONKEY_THROTTLE = "100"
    const val MONKEY_OPTIONS = "--pct-touch 60"
    const val CONTENT_URI = "content://settings/secure"
    const val CONTENT_PROJECTION = "name:value"
    const val CONTENT_WHERE = "name='new_setting'"
    const val CONTENT_SORT = "name ASC"
    const val CONTENT_METHOD = "method_name"
    const val CONTENT_ARG = "key=value"
    const val PERMISSION_PACKAGE = "com.example.app"
    const val PERMISSION_PERMISSION = "android.permission.CAMERA"
    const val INPUT_X = "540"
    const val INPUT_Y = "960"
    const val INPUT_X2 = "540"
    const val INPUT_Y2 = "300"
    const val INPUT_DURATION = "300"
    const val INPUT_KEY = "KEYCODE_HOME"
    const val INPUT_TEXT = "hello%sinput"
    const val INPUT_OPTIONS = "-t 3000"
    const val SETTING_KEY = "animator_duration_scale"
    const val SETTING_VALUE = "0"
    const val PRIVATE_DNS_HOSTNAME = "example.dns.example.com"
}

/** Fixed commands, option flags, units and tool-window names that are identical in every locale. */
object GlobalLabels {
    const val TAB_DEEPLINK = "Deeplink"
    const val TAB_INTENT = "Intent"
    const val TAB_MONKEY = "Monkey"
    const val DEVICE_EXPLORER = "Device Explorer"
    const val WM_UNIT_PX = "px"
    const val WM_UNIT_DP = "dp"
    const val SWITCH_WIFI = "Wi-Fi"
    const val EXTRA_FLAG_URI = "URI"
    const val CPU_ABI = "CPU ABI"
    const val FOOTER_LINK_RUNNING_DEVICES = "Running Devices"
    const val FOOTER_LINK_LOGCAT = "Logcat"
    const val FOOTER_LINK_PROFILER = "Profiler"
    const val FOOTER_SEPARATOR = "/"
    const val LANGUAGE_ENGLISH = "English"
    const val LANGUAGE_CHINESE = "简体中文"
    const val LANGUAGE_FRENCH = "Français"
    const val LANGUAGE_RUSSIAN = "Русский"
}
