package com.gitalive.domain

/**
 * Outcome of `adb disconnect <serial>` parsed from its CLI output.
 * Success lines are `disconnected <serial>` and `disconnected everything`; the ADB runner wraps
 * non-zero exits as `ERROR: ...`.
 */
sealed interface AdbDisconnectResult {
    data class Disconnected(val target: String) : AdbDisconnectResult
    data class Failed(val reason: String) : AdbDisconnectResult

    companion object {
        private const val DISCONNECTED_PREFIX = "disconnected"
        private const val ERROR_PREFIX = "ERROR:"
        private val EXIT_CODE_PREFIX = Regex("^adb exited with code \\d+:\\s*")

        fun parse(output: String): AdbDisconnectResult {
            val trimmed = output.trim()
            if (trimmed.isEmpty()) return Failed("")
            if (!trimmed.startsWith(ERROR_PREFIX)) {
                val lastLine = trimmed.lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.isNotEmpty() }
                    .orEmpty()
                if (lastLine == DISCONNECTED_PREFIX || lastLine.startsWith("$DISCONNECTED_PREFIX ")) {
                    return Disconnected(lastLine.removePrefix(DISCONNECTED_PREFIX).trim())
                }
                return Failed(lastLine)
            }
            val reason = trimmed.removePrefix(ERROR_PREFIX).trim()
            return Failed(EXIT_CODE_PREFIX.replaceFirst(reason, "").trim())
        }
    }
}
