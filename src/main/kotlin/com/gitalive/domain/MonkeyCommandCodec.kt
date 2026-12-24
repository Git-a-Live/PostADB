package com.gitalive.domain

data class MonkeyFields(
    val packageName: String = "",
    val eventCount: String = "",
    val seed: String = "",
    val throttle: String = "",
    val verbosity: Int = 1,
    val ignoreCrashes: Boolean = false,
    val ignoreTimeouts: Boolean = false,
    val options: String = "",
)

/**
 * Converts between the Monkey form fields and `monkey [options] <event-count>` shell commands.
 */
object MonkeyCommandCodec {
    const val COMMAND = "monkey"
    const val STOP_COMMAND = "killall monkey"
    const val DEFAULT_EVENT_COUNT = "500"
    const val MAX_VERBOSITY = 3

    fun build(fields: MonkeyFields): String {
        val parts = mutableListOf(COMMAND)

        fun opt(flag: String, value: String) {
            val trimmed = value.trim()
            if (trimmed.isNotEmpty()) {
                parts += flag
                parts += trimmed
            }
        }
        opt("-p", fields.packageName)
        opt("-s", fields.seed)
        opt("--throttle", fields.throttle)
        repeat(fields.verbosity.coerceIn(0, MAX_VERBOSITY)) { parts += "-v" }
        if (fields.ignoreCrashes) parts += "--ignore-crashes"
        if (fields.ignoreTimeouts) parts += "--ignore-timeouts"

        val options = fields.options.trim()
        if (options.isNotEmpty()) parts += options
        val count = fields.eventCount.trim()
        if (count.isNotEmpty()) parts += count
        return parts.joinToString(" ")
    }

    fun isEmpty(fields: MonkeyFields): Boolean = fields.eventCount.trim().isEmpty()

    fun parse(command: String): MonkeyFields {
        val tokens = CommandTokenizer.tokenize(command)
        var i = 0
        if (i < tokens.size && tokens[i] == COMMAND) i++

        var packageName = ""
        var seed = ""
        var throttle = ""
        var verbosity = 0
        var ignoreCrashes = false
        var ignoreTimeouts = false
        val otherTokens = mutableListOf<String>()

        while (i < tokens.size) {
            when (tokens[i]) {
                "-p" -> if (i + 1 < tokens.size) { packageName = tokens[i + 1]; i += 2 } else i++
                "-s" -> if (i + 1 < tokens.size) { seed = tokens[i + 1]; i += 2 } else i++
                "--throttle" -> if (i + 1 < tokens.size) { throttle = tokens[i + 1]; i += 2 } else i++
                "-v" -> { verbosity = (verbosity + 1).coerceAtMost(MAX_VERBOSITY); i++ }
                "--ignore-crashes" -> { ignoreCrashes = true; i++ }
                "--ignore-timeouts" -> { ignoreTimeouts = true; i++ }
                else -> { otherTokens += tokens[i]; i++ }
            }
        }

        val eventCount = otherTokens.lastOrNull { it.toIntOrNull() != null }.orEmpty()
        val options = otherTokens.filterNot { it == eventCount }.joinToString(" ")
        return MonkeyFields(
            packageName = packageName,
            eventCount = eventCount,
            seed = seed,
            throttle = throttle,
            verbosity = verbosity,
            ignoreCrashes = ignoreCrashes,
            ignoreTimeouts = ignoreTimeouts,
            options = options,
        )
    }

    fun isFailedOutput(output: String): Boolean {
        if (output.isBlank()) return true
        return output.lineSequence().map { it.trim() }.any { line ->
            line.startsWith("Error:", ignoreCase = true) ||
                line.contains("Monkey aborted", ignoreCase = true) ||
                line.startsWith("Failure", ignoreCase = true)
        }
    }
}
