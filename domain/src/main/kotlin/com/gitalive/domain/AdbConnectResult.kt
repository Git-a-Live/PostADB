package com.gitalive.domain

/**
 * Outcome of `adb connect <ip>` parsed from its CLI output.
 * `adb connect` exits with code 0 even when the connection fails, so callers must rely on the
 * output: success lines are `connected to <serial>` / `already connected to <serial>`.
 */
sealed interface AdbConnectResult {
    data class Connected(val serial: String) : AdbConnectResult
    data class Failed(val reason: String) : AdbConnectResult

    companion object {
        private const val CONNECTED_PREFIX = "connected to "
        private const val ALREADY_CONNECTED_PREFIX = "already connected to "
        private const val ERROR_PREFIX = "ERROR:"

        fun parse(output: String): AdbConnectResult {
            val trimmed = output.trim()
            if (trimmed.isEmpty()) return Failed("")
            val lastLine = trimmed.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.isNotEmpty() }
                .orEmpty()
            val serial = when {
                lastLine.startsWith(CONNECTED_PREFIX) -> lastLine.removePrefix(CONNECTED_PREFIX)
                lastLine.startsWith(ALREADY_CONNECTED_PREFIX) -> lastLine.removePrefix(ALREADY_CONNECTED_PREFIX)
                else -> null
            }
            if (serial != null && serial.isNotBlank()) return Connected(serial.trim())
            if (trimmed.startsWith(ERROR_PREFIX)) {
                return Failed(trimmed.removePrefix(ERROR_PREFIX).trim())
            }
            return Failed(lastLine)
        }
    }
}
