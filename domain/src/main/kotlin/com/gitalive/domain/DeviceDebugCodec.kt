package com.gitalive.domain

/**
 * Device debug operations that are not covered by Android Studio's built-in tools:
 * ART compile state, battery/network simulation on physical devices, and activity/focus snapshots.
 */
object DeviceDebugCodec {

    /** ART compile filter values accepted by `cmd package compile -m <filter>`. */
    enum class ArtCompileFilter(val value: String) {
        QUICKEN("quicken"),
        SPEED("speed"),
        SPEED_PROFILE("speed-profile"),
        VERIFY("verify"),
    }

    fun artCompileCommand(packageName: String, filter: ArtCompileFilter): String =
        "cmd package compile -m ${filter.value} -f $packageName"

    /** Resets the ART compile state: Android 14+ uses `pm art`, older releases use `cmd package compile --reset`. */
    fun artResetCommand(packageName: String, sdkVersion: Int?): String =
        if (sdkVersion != null && sdkVersion >= 34) "pm art clear-app-profiles $packageName"
        else "cmd package compile --reset $packageName"

    fun artCompileStateCommand(packageName: String): String = "dumpsys package $packageName"

    /**
     * Parses the compile state section of `dumpsys package <pkg>`. Returns the raw lines under
     * "compile state" or a compact single-line summary when present.
     */
    fun parseArtCompileState(output: String): String {
        val lines = output.lines()
        val start = lines.indexOfFirst { it.contains("compile state", ignoreCase = true) }
        if (start < 0) return ""
        val collected = mutableListOf<String>()
        for (i in start until minOf(lines.size, start + 12)) {
            val line = lines[i].trim()
            if (i > start && line.isNotEmpty() && !line.startsWith("[") && !line.contains("state", true)) break
            if (line.isNotEmpty()) collected += line
        }
        return collected.joinToString("\n")
    }

    /** Reads the runtime SDK version from the device (`getprop ro.build.version.sdk`). */
    fun parseSdkVersion(output: String): Int? = output.trim().toIntOrNull()

    const val READ_SDK_VERSION = "getprop ro.build.version.sdk"

    // ---- Battery / network simulation (physical devices; emulator extended controls cover emulators) ----

    fun batteryLevelCommand(level: Int): String = "dumpsys battery set level $level"
    fun batteryResetCommand(): String = "dumpsys battery reset"
    fun batteryStatusCommand(): String = "dumpsys battery"

    fun batteryChargingCommand(plugged: Boolean): String =
        if (plugged) "dumpsys battery set ac 1; dumpsys battery set usb 0"
        else "dumpsys battery set ac 0; dumpsys battery set usb 0"

    /** Parses the battery "level" and "status" from `dumpsys battery`. */
    fun parseBatteryLevel(output: String): Int? =
        Regex("""level:\s*(\d+)""").find(output)?.groupValues?.get(1)?.toIntOrNull()

    fun parseBatteryStatus(output: String): String? =
        Regex("""status:\s*(\d+)""").find(output)?.groupValues?.get(1)?.trim()

    // ---- Network diagnostics (raw dumps; output format varies by Android version and vendor) ----

    const val CONNECTIVITY_DIAGNOSTIC_COMMAND = "dumpsys connectivity"
    const val NETWORK_STATS_COMMAND = "dumpsys netstats detail"

    // ---- Activity / focus snapshot ----

    const val ACTIVITY_SNAPSHOT_COMMAND =
        "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|topActivity'; " +
            "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'; " +
            "dumpsys activity top | grep -m1 'ACTIVITY '"

    /**
     * Extracts the current top activity and focus window lines into ordered label/value pairs.
     * Labels are localization keys resolved by the caller.
     */
    fun parseActivitySnapshot(output: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        for (raw in output.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.contains("topResumedActivity") || line.contains("mResumedActivity") -> {
                    val value = line.substringAfter(':', "").trim().substringAfter('{').ifEmpty { line }
                    result += "top_activity" to value
                }
                line.contains("mCurrentFocus") -> {
                    val value = line.substringAfter("mCurrentFocus=", line).trim()
                    result += "current_focus" to value
                }
                line.contains("mFocusedApp") -> {
                    val value = line.substringAfter("mFocusedApp=", line).trim()
                    result += "focused_app" to value
                }
                line.startsWith("ACTIVITY ") || line.contains("ACTIVITY ") -> {
                    result += "top_package" to line
                }
            }
        }
        return result
    }
}
