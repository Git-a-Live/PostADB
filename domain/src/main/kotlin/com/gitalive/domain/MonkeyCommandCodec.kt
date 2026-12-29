package com.gitalive.domain

data class MonkeyOption(
    val flag: String = MonkeyCommandCodec.DEFAULT_OPTION_FLAG,
    val value: String = "",
)

data class MonkeyFields(
    val packageName: String = "",
    val eventCount: String = "",
    val seed: String = "",
    val throttle: String = "",
    val verbosity: Int = 1,
    val ignoreCrashes: Boolean = false,
    val ignoreTimeouts: Boolean = false,
    val options: List<MonkeyOption> = emptyList(),
)

/**
 * Converts between the Monkey form fields and `monkey [options] <event-count>` shell commands.
 * Flags with dedicated form fields (`-p`, `-s`, `--throttle`, `-v`, `--ignore-crashes`,
 * `--ignore-timeouts`) are handled separately; the remaining flags parsed by AOSP
 * `Monkey.processOptions` are represented as [MonkeyOption] rows.
 */
object MonkeyCommandCodec {
    const val COMMAND = "monkey"
    const val STOP_COMMAND = "killall monkey"
    const val DEFAULT_EVENT_COUNT = "500"
    const val MAX_VERBOSITY = 3
    const val DEFAULT_OPTION_FLAG = "--pct-touch"

    /** Percentage flags that take a numeric percent value. */
    val PERCENT_OPTION_FLAGS: List<String> = listOf(
        "--pct-touch", "--pct-motion", "--pct-pinchzoom", "--pct-trackball",
        "--pct-nav", "--pct-majornav", "--pct-syskeys", "--pct-appswitch",
        "--pct-flip", "--pct-anyevent", "--pct-rotation", "--pct-permission",
    )

    /** Non-percentage flags that take a value: category, script, port, file path, milliseconds, etc. */
    val VALUE_OPTION_FLAGS: List<String> = listOf(
        "-c", "-f", "--setup", "--port", "--match-description", "--pkg-whitelist-file",
        "--pkg-blacklist-file", "--profile-wait", "--device-sleep-time", "--periodic-bugreport",
    )

    /** Boolean switch flags that take no value. */
    val SWITCH_OPTION_FLAGS: List<String> = listOf(
        "--ignore-security-exceptions", "--monitor-native-crashes", "--ignore-native-crashes",
        "--kill-process-after-error", "--hprof", "--randomize-throttle", "--wait-dbg",
        "--dbg-no-events", "--randomize-script", "--script-log", "--bugreport",
        "--permission-target-system",
    )

    val OPTION_FLAGS: List<String> = PERCENT_OPTION_FLAGS + VALUE_OPTION_FLAGS + SWITCH_OPTION_FLAGS
    private val OPTION_FLAG_SET = OPTION_FLAGS.toSet()
    private val SWITCH_OPTION_FLAG_SET = SWITCH_OPTION_FLAGS.toSet()
    private val NEGATIVE_NUMBER = Regex("-\\d+(\\.\\d+)?")

    fun optionLabelKey(flag: String): String? = when (flag) {
        "--pct-touch" -> "adb.monkey.option.pctTouch"
        "--pct-motion" -> "adb.monkey.option.pctMotion"
        "--pct-pinchzoom" -> "adb.monkey.option.pctPinchZoom"
        "--pct-trackball" -> "adb.monkey.option.pctTrackball"
        "--pct-nav" -> "adb.monkey.option.pctNav"
        "--pct-majornav" -> "adb.monkey.option.pctMajorNav"
        "--pct-syskeys" -> "adb.monkey.option.pctSyskeys"
        "--pct-appswitch" -> "adb.monkey.option.pctAppswitch"
        "--pct-flip" -> "adb.monkey.option.pctFlip"
        "--pct-anyevent" -> "adb.monkey.option.pctAnyevent"
        "--pct-rotation" -> "adb.monkey.option.pctRotation"
        "--pct-permission" -> "adb.monkey.option.pctPermission"
        "-c" -> "adb.monkey.option.mainCategory"
        "-f" -> "adb.monkey.option.scriptFile"
        "--setup" -> "adb.monkey.option.setup"
        "--port" -> "adb.monkey.option.port"
        "--match-description" -> "adb.monkey.option.matchDescription"
        "--pkg-whitelist-file" -> "adb.monkey.option.pkgWhitelistFile"
        "--pkg-blacklist-file" -> "adb.monkey.option.pkgBlacklistFile"
        "--profile-wait" -> "adb.monkey.option.profileWait"
        "--device-sleep-time" -> "adb.monkey.option.deviceSleepTime"
        "--periodic-bugreport" -> "adb.monkey.option.periodicBugreport"
        "--ignore-security-exceptions" -> "adb.monkey.option.ignoreSecurityExceptions"
        "--monitor-native-crashes" -> "adb.monkey.option.monitorNativeCrashes"
        "--ignore-native-crashes" -> "adb.monkey.option.ignoreNativeCrashes"
        "--kill-process-after-error" -> "adb.monkey.option.killProcessAfterError"
        "--hprof" -> "adb.monkey.option.hprof"
        "--randomize-throttle" -> "adb.monkey.option.randomizeThrottle"
        "--wait-dbg" -> "adb.monkey.option.waitDbg"
        "--dbg-no-events" -> "adb.monkey.option.dbgNoEvents"
        "--randomize-script" -> "adb.monkey.option.randomizeScript"
        "--script-log" -> "adb.monkey.option.scriptLog"
        "--bugreport" -> "adb.monkey.option.bugreport"
        "--permission-target-system" -> "adb.monkey.option.permissionTargetSystem"
        else -> null
    }

    /** Resolves the raw flag from either its raw text or a labelled combo item (`Description：flag`). */
    fun optionFromLabel(label: String): String {
        val text = label.trim()
        if (text.startsWith("-")) return text
        return text.substringAfterLast('：').substringAfterLast(' ').trim()
    }

    /** Known switches take no value; percentage/value flags and custom flags accept one. */
    fun optionTakesValue(flag: String): Boolean = flag.trim() !in SWITCH_OPTION_FLAG_SET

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

        for (option in fields.options) {
            val flag = option.flag.trim()
            if (flag.isEmpty()) continue
            val value = option.value.trim()
            if (!optionTakesValue(flag)) {
                parts += flag
                continue
            }
            if (value.isEmpty() && flag in OPTION_FLAG_SET) continue
            parts += flag
            if (value.isNotEmpty()) parts += quoteIfNeeded(value)
        }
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

        val eventCountIndex = otherTokens.indexOfLast { it.toIntOrNull() != null }
        val eventCount = if (eventCountIndex >= 0) otherTokens.removeAt(eventCountIndex) else ""
        return MonkeyFields(
            packageName = packageName,
            eventCount = eventCount,
            seed = seed,
            throttle = throttle,
            verbosity = verbosity,
            ignoreCrashes = ignoreCrashes,
            ignoreTimeouts = ignoreTimeouts,
            options = parseOptions(otherTokens),
        )
    }

    private fun parseOptions(tokens: List<String>): List<MonkeyOption> {
        val options = mutableListOf<MonkeyOption>()
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            if (!optionTakesValue(token)) {
                options += MonkeyOption(token)
                i++
                continue
            }
            val next = tokens.getOrNull(i + 1)
            if (next != null && !looksLikeFlag(next)) {
                options += MonkeyOption(token, next)
                i += 2
            } else {
                options += MonkeyOption(token)
                i++
            }
        }
        return options
    }

    private fun looksLikeFlag(token: String): Boolean =
        token.startsWith("-") && !NEGATIVE_NUMBER.matches(token)

    private fun quoteIfNeeded(value: String): String =
        if (value.any { it.isWhitespace() || it == '"' }) "\"${value.replace("\"", "\\\"")}\"" else value

    fun isFailedOutput(output: String): Boolean {
        if (output.isBlank()) return true
        return output.lineSequence().map { it.trim() }.any { line ->
            line.startsWith("Error:", ignoreCase = true) ||
                line.contains("Monkey aborted", ignoreCase = true) ||
                line.startsWith("Failure", ignoreCase = true)
        }
    }
}
