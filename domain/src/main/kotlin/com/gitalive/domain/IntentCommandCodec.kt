package com.gitalive.domain

enum class IntentCommand(val subcommand: String) {
    BROADCAST("broadcast"),
    START("start"),
    START_SERVICE("startservice"),
    START_FOREGROUND_SERVICE("start-foreground-service"),
}

data class IntentExtra(
    val flag: String = IntentCommandCodec.DEFAULT_EXTRA_FLAG,
    val key: String = "",
    val value: String = "",
)

data class IntentFields(
    val command: IntentCommand = IntentCommand.BROADCAST,
    val action: String = "",
    val data: String = "",
    val mimeType: String = "",
    val category: String = "",
    val component: String = "",
    val packageName: String = "",
    val flags: String = "",
    val options: String = "",
    val extras: List<IntentExtra> = emptyList(),
    val displayId: String = "",
)

/**
 * Converts between the generic Intent form fields and `am <subcommand>` shell commands
 * (`broadcast`, `start`, `startservice`, `start-foreground-service`).
 */
object IntentCommandCodec {
    const val DEFAULT_EXTRA_FLAG = "--es"
    private const val KEY_ONLY_EXTRA_FLAG = "--esn"
    private const val COMMAND_PREFIX = "am"
    private val NEGATIVE_NUMBER = Regex("-\\d+(\\.\\d+)?")

    val EXTRA_FLAGS: List<String> = listOf(
        "--es", "--esn", "--ez", "--ei", "--el", "--ef", "--ed", "--eu",
        "--ecn", "--eia", "--ela", "--efa", "--esa"
    )
    private val EXTRA_FLAG_SET = EXTRA_FLAGS.toSet()

    fun commandLabelKey(command: IntentCommand): String = when (command) {
        IntentCommand.BROADCAST -> "adb.intent.type.broadcast"
        IntentCommand.START -> "adb.intent.type.start"
        IntentCommand.START_SERVICE -> "adb.intent.type.startService"
        IntentCommand.START_FOREGROUND_SERVICE -> "adb.intent.type.startForegroundService"
    }

    /**
     * Label key for extra flags that have a localized description; returns null for flags whose
     * description is a fixed technical term (e.g. `--eu` / URI) to be resolved by the UI layer.
     */
    fun extraFlagLabelKey(flag: String): String? = when (flag) {
        "--es" -> "adb.intent.extraFlag.es"
        "--esn" -> "adb.intent.extraFlag.esn"
        "--ez" -> "adb.intent.extraFlag.ez"
        "--ei" -> "adb.intent.extraFlag.ei"
        "--el" -> "adb.intent.extraFlag.el"
        "--ef" -> "adb.intent.extraFlag.ef"
        "--ed" -> "adb.intent.extraFlag.ed"
        "--ecn" -> "adb.intent.extraFlag.ecn"
        "--eia" -> "adb.intent.extraFlag.eia"
        "--ela" -> "adb.intent.extraFlag.ela"
        "--efa" -> "adb.intent.extraFlag.efa"
        "--esa" -> "adb.intent.extraFlag.esa"
        else -> null
    }

    fun flagFromLabel(label: String): String {
        val text = label.trim()
        if (text.startsWith("--")) return text
        return text.substringAfterLast('：').substringAfterLast(' ')
    }

    fun baseCommand(command: IntentCommand): String = "$COMMAND_PREFIX ${command.subcommand}"

    fun isEmpty(fields: IntentFields): Boolean = build(fields) == baseCommand(fields.command)

    fun build(fields: IntentFields): String {
        val parts = mutableListOf(COMMAND_PREFIX, fields.command.subcommand)
        val options = fields.options.trim()
        if (options.isNotEmpty()) parts += options
        val displayId = fields.displayId.trim()
        if (fields.command == IntentCommand.START && displayId.isNotEmpty()) {
            parts += "--display"
            parts += displayId
        }

        fun opt(flag: String, value: String) {
            val trimmed = value.trim()
            if (trimmed.isNotEmpty()) {
                parts += flag
                parts += trimmed
            }
        }
        opt("-a", fields.action)
        val data = fields.data.trim()
        if (data.isNotEmpty()) {
            parts += "-d"
            parts += quote(data)
        }
        opt("-t", fields.mimeType)
        opt("-c", fields.category)
        opt("-n", fields.component)
        opt("-p", fields.packageName)
        opt("-f", fields.flags)

        for (extra in fields.extras) {
            val flag = extra.flag.trim()
            val key = extra.key.trim()
            val value = extra.value.trim()
            if (flag.isEmpty() || key.isEmpty()) continue
            parts += flag
            parts += quoteIfNeeded(key)
            if (value.isNotEmpty()) parts += quoteIfNeeded(value)
        }
        return parts.joinToString(" ")
    }

    fun parse(command: String): IntentFields {
        val tokens = CommandTokenizer.tokenize(command)
        var i = 0
        if (i < tokens.size && tokens[i] == COMMAND_PREFIX) i++
        var commandType = IntentCommand.BROADCAST
        if (i < tokens.size) {
            val parsed = IntentCommand.entries.firstOrNull { it.subcommand == tokens[i] }
            if (parsed != null) {
                commandType = parsed
                i++
            }
        }

        var action = ""
        var data = ""
        var mimeType = ""
        var category = ""
        var component = ""
        var packageName = ""
        var flags = ""
        var displayId = ""
        val options = mutableListOf<String>()
        val extras = mutableListOf<IntentExtra>()

        while (i < tokens.size) {
            val token = tokens[i]
            when {
                token == "-a" && i + 1 < tokens.size -> { action = tokens[i + 1]; i += 2 }
                token == "-d" && i + 1 < tokens.size -> { data = tokens[i + 1]; i += 2 }
                token == "-t" && i + 1 < tokens.size -> { mimeType = tokens[i + 1]; i += 2 }
                token == "-c" && i + 1 < tokens.size -> { category = tokens[i + 1]; i += 2 }
                token == "-n" && i + 1 < tokens.size -> { component = tokens[i + 1]; i += 2 }
                token == "-p" && i + 1 < tokens.size -> { packageName = tokens[i + 1]; i += 2 }
                token == "-f" && i + 1 < tokens.size -> { flags = tokens[i + 1]; i += 2 }
                token == "--display" && i + 1 < tokens.size -> { displayId = tokens[i + 1]; i += 2 }
                token in EXTRA_FLAG_SET -> {
                    if (i + 1 >= tokens.size) {
                        i++
                    } else {
                        val key = tokens[i + 1]
                        i += 2
                        var value = ""
                        if (token != KEY_ONLY_EXTRA_FLAG && i < tokens.size && !looksLikeFlag(tokens[i])) {
                            value = tokens[i]
                            i++
                        }
                        extras += IntentExtra(token, key, value)
                    }
                }
                looksLikeFlag(token) -> {
                    val optionTokens = mutableListOf(token)
                    var j = i + 1
                    while (j < tokens.size && !looksLikeFlag(tokens[j])) {
                        optionTokens += tokens[j]
                        j++
                    }
                    options += optionTokens.joinToString(" ")
                    i = j
                }
                else -> {
                    options += token
                    i++
                }
            }
        }

        return IntentFields(
            command = commandType,
            action = action,
            data = data,
            mimeType = mimeType,
            category = category,
            component = component,
            packageName = packageName,
            flags = flags,
            options = options.joinToString(" "),
            extras = extras,
            displayId = displayId,
        )
    }

    private fun looksLikeFlag(token: String): Boolean =
        token.startsWith("-") && !NEGATIVE_NUMBER.matches(token)

    private fun quote(value: String): String = "\"${value.replace("\"", "\\\"")}\""

    private fun quoteIfNeeded(value: String): String =
        if (value.any { it.isWhitespace() || it == '"' }) quote(value) else value
}
