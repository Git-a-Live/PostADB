package com.gitalive.domain

/**
 * System night mode reported by `cmd uimode night`. [DAY], [NIGHT] and [AUTO] are directly
 * selectable; [CUSTOM] covers the AOSP schedule/bedtime modes and [UNKNOWN] covers unreadable or
 * unrecognized output.
 */
enum class NightMode {
    DAY,
    NIGHT,
    AUTO,
    CUSTOM,
    UNKNOWN,
}

/** Parsed state of all device switches read by [DeviceSwitchCodec.parseSwitchSnapshot]. */
data class DeviceSwitchSnapshot(
    val wifi: Boolean,
    val mobileData: Boolean,
    val airplaneMode: Boolean,
    val bluetooth: Boolean,
    val privateDnsMode: String,
    val privateDnsSpecifier: String,
    val showTouches: Boolean,
    val pointerLocation: Boolean,
    val forceRtl: Boolean,
    val stayAwake: Boolean,
    val nightMode: NightMode,
    val dontKeepActivities: Boolean,
    val animationsDisabled: Boolean,
)

/**
 * Parses device switch state from shell output and validates inputs for switch-backed settings.
 * State is always re-read after a change so the control reflects the device, not the click.
 */
object DeviceSwitchCodec {

    /**
     * Returns true when `cmd connectivity airplane-mode` reports enabled.
     * Android 16 prints "Airplane mode is ON"; older releases printed "enabled".
     */
    fun parseAirplaneMode(output: String): Boolean {
        val lower = output.trim().lowercase()
        return lower == "enabled" || lower == "on" || lower.endsWith("is on") ||
            lower.lineSequence().any { it.trim() == "enabled" }
    }

    /** Settings global flags (`wifi_on`, `mobile_data`) read as "1" when enabled. */
    fun parseSettingsFlag(output: String): Boolean = output.trim().let { it == "1" || it.equals("true", ignoreCase = true) }

    /** Normalizes `settings get global private_dns_mode`; anything unrecognized reads as "off". */
    fun parsePrivateDnsMode(output: String): String = when (output.trim().lowercase()) {
        AdbShellCommands.PRIVATE_DNS_OPPORTUNISTIC -> AdbShellCommands.PRIVATE_DNS_OPPORTUNISTIC
        AdbShellCommands.PRIVATE_DNS_HOSTNAME -> AdbShellCommands.PRIVATE_DNS_HOSTNAME
        else -> AdbShellCommands.PRIVATE_DNS_OFF
    }

    /** Settings returns "null" for unset keys; normalize that to an empty hostname. */
    fun parsePrivateDnsSpecifier(output: String): String {
        val value = output.trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    /**
     * Settings.System flags for `show_touches` and `pointer_location` read as "1" when enabled.
     */
    fun parseSystemFlag(output: String): Boolean = parseSettingsFlag(output)

    /**
     * Settings.Global `debug.force_rtl` reads as "1" when enabled; if the value is unset the
     * property is the source of truth, so callers fall back to [parseForceRtlProperty].
     */
    fun parseForceRtlGlobal(output: String): Boolean? = when (output.trim().lowercase()) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }

    /** System property boolean read as "1"/"true" -> enabled. */
    fun parseSystemPropertyFlag(output: String): Boolean {
        val value = output.trim().lowercase()
        return value == "1" || value == "true"
    }

    /** System property `debug.force_rtl` read as a boolean. */
    fun parseForceRtlProperty(output: String): Boolean = parseSystemPropertyFlag(output)

    /**
     * Parses `cmd uimode night` output of the form `Night mode: <value>`.
     * `no` maps to [NightMode.DAY], `yes` to [NightMode.NIGHT], `auto` to [NightMode.AUTO],
     * `custom_schedule`/`custom_bedtime` to [NightMode.CUSTOM]; unreadable or unrecognized output
     * maps to [NightMode.UNKNOWN].
     */
    fun parseNightMode(output: String): NightMode {
        val value = output.lineSequence()
            .map { it.trim().lowercase() }
            .firstOrNull { it.startsWith(NIGHT_MODE_PREFIX) }
            ?.substringAfter(NIGHT_MODE_PREFIX)
            ?.trim()
        return when (value) {
            "no" -> NightMode.DAY
            "yes" -> NightMode.NIGHT
            "auto" -> NightMode.AUTO
            "custom_schedule", "custom_bedtime" -> NightMode.CUSTOM
            else -> NightMode.UNKNOWN
        }
    }

    private const val NIGHT_MODE_PREFIX = "night mode:"

    /**
     * Parses the marked sections emitted by `AdbShellCommands.READ_SWITCH_SNAPSHOT`. Returns null
     * when any expected marker is missing or appears more than once, so callers can keep the
     * previous snapshot instead of applying defaults from a truncated read.
     */
    fun parseSwitchSnapshot(output: String): DeviceSwitchSnapshot? {
        val sections = splitSnapshotSections(output) ?: return null
        fun section(marker: String): String = sections.getValue(marker)
        val rtlGlobal = parseForceRtlGlobal(section(AdbShellCommands.SnapshotMarker.FORCE_RTL_GLOBAL))
        return DeviceSwitchSnapshot(
            wifi = parseSettingsFlag(section(AdbShellCommands.SnapshotMarker.WIFI)),
            mobileData = parseSettingsFlag(section(AdbShellCommands.SnapshotMarker.MOBILE_DATA)),
            airplaneMode = parseAirplaneMode(section(AdbShellCommands.SnapshotMarker.AIRPLANE_MODE)),
            bluetooth = parseSettingsFlag(section(AdbShellCommands.SnapshotMarker.BLUETOOTH)),
            privateDnsMode = parsePrivateDnsMode(section(AdbShellCommands.SnapshotMarker.PRIVATE_DNS_MODE)),
            privateDnsSpecifier = parsePrivateDnsSpecifier(section(AdbShellCommands.SnapshotMarker.PRIVATE_DNS_SPECIFIER)),
            showTouches = parseSystemFlag(section(AdbShellCommands.SnapshotMarker.SHOW_TOUCHES)),
            pointerLocation = parseSystemFlag(section(AdbShellCommands.SnapshotMarker.POINTER_LOCATION)),
            forceRtl = rtlGlobal ?: parseForceRtlProperty(section(AdbShellCommands.SnapshotMarker.FORCE_RTL_PROPERTY)),
            stayAwake = parseStayAwake(section(AdbShellCommands.SnapshotMarker.STAY_AWAKE)),
            nightMode = parseNightMode(section(AdbShellCommands.SnapshotMarker.NIGHT_MODE)),
            dontKeepActivities = parseSettingsFlag(section(AdbShellCommands.SnapshotMarker.ALWAYS_FINISH_ACTIVITIES)),
            animationsDisabled = parseAnimationsDisabled(section(AdbShellCommands.SnapshotMarker.ANIMATION_SCALES)),
        )
    }

    private fun splitSnapshotSections(output: String): Map<String, String>? {
        val markers = AdbShellCommands.SnapshotMarker.ALL.toSet()
        val sections = mutableMapOf<String, String>()
        var current: String? = null
        val lines = mutableListOf<String>()
        fun flush() {
            val marker = current ?: return
            sections[marker] = lines.joinToString("\n")
            lines.clear()
        }
        for (line in output.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed in markers) {
                flush()
                if (trimmed in sections) return null
                current = trimmed
            } else if (current != null) {
                lines += line.trimEnd('\r')
            }
        }
        flush()
        return if (markers.all { it in sections }) sections else null
    }

    /**
     * Interprets the three animation scale values (window, transition, animator) as one switch:
     * disabled only when all three parse as zero. Missing, unset ("null") or non-numeric values
     * count as enabled (the AOSP defaults are 1x).
     */
    fun parseAnimationsDisabled(output: String): Boolean {
        val values = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        return values.size >= 3 && values.take(3).all { it.toFloatOrNull() == 0f }
    }

    /**
     * Settings.Global `stay_on_while_plugged_in` is a bit mask; any non-zero value means the
     * Settings switch is on. Unset ("null")/empty reads as off.
     */
    fun parseStayAwake(output: String): Boolean = (output.trim().toIntOrNull() ?: 0) != 0

    /** Hostnames accepted by the private DNS specifier: dot-separated labels, optional trailing dot. */
    fun isValidHostname(raw: String): Boolean {
        val host = raw.trim().removeSuffix(".")
        if (host.isEmpty() || host.length > 253) return false
        val labels = host.split('.')
        return labels.all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    }
}
