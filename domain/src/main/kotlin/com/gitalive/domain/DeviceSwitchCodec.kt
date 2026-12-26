package com.gitalive.domain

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
