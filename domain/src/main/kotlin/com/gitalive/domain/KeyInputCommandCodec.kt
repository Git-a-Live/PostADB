package com.gitalive.domain

/** Fields of the key input block: single `keyevent` or `keycombination`. */
data class KeyInputFields(
    val combination: Boolean = false,
    val keys: String = "",
    val delayMs: String = "",
    val durationMs: String = "",
    val displayId: String = "",
    val options: Set<KeyEventOption> = emptySet(),
)

/**
 * Converts between the key input block fields and `input [-d display] keyevent|keycombination ...` commands.
 */
object KeyInputCommandCodec {
    /** AOSP `input keycombination` rejects fewer than two key codes. */
    const val MIN_COMBINATION_KEYS = 2

    private val WHITESPACE = Regex("\\s+")

    fun isEmpty(fields: KeyInputFields): Boolean = fields.keys.trim().isEmpty()

    /** Number of whitespace-separated key tokens in [KeyInputFields.keys]. */
    fun keyCount(fields: KeyInputFields): Int =
        fields.keys.trim().split(WHITESPACE).count { it.isNotEmpty() }

    /** Full shell command; [resolveKey] maps each key token to the value passed to adb. */
    fun build(fields: KeyInputFields, resolveKey: (String) -> String = { it }): String {
        val parts = mutableListOf("input")
        val displayId = fields.displayId.trim()
        if (displayId.isNotEmpty()) parts += listOf("-d", displayId)
        parts += if (fields.combination) "keycombination" else "keyevent"
        val arguments = arguments(fields, resolveKey)
        if (arguments.isNotEmpty()) parts += arguments
        return parts.joinToString(" ")
    }

    /** Arguments after the subcommand, e.g. `--longpress --delay 100 4` or `-t 3000 113 29`. */
    fun arguments(fields: KeyInputFields, resolveKey: (String) -> String = { it }): String {
        val parts = mutableListOf<String>()
        if (fields.combination) {
            val duration = fields.durationMs.trim()
            if (duration.isNotEmpty()) parts += listOf("-t", duration)
            resolveKeys(fields.keys, resolveKey).forEach { parts += it }
        } else {
            KeyEventOption.entries.filter { it in fields.options }.forEach { parts += it.flag }
            val delay = fields.delayMs.trim()
            if (delay.isNotEmpty()) parts += listOf("--delay", delay)
            val duration = fields.durationMs.trim()
            if (duration.isNotEmpty()) parts += listOf("--duration", duration)
            val key = fields.keys.trim()
            if (key.isNotEmpty()) parts += resolveKey(key)
        }
        return parts.joinToString(" ")
    }

    fun parse(command: String): KeyInputFields {
        val tokens = CommandTokenizer.tokenize(command).toMutableList()
        if (tokens.firstOrNull() == "shell") tokens.removeAt(0)
        if (tokens.firstOrNull() == "input") tokens.removeAt(0)
        if (tokens.isEmpty()) return KeyInputFields()
        var index = 0
        var displayId = ""
        if (tokens.getOrNull(index) == "-d" && index + 1 < tokens.size) {
            displayId = tokens[index + 1]
            index += 2
        }
        val combination = when (tokens.getOrNull(index)) {
            "keycombination" -> true
            "keyevent" -> false
            else -> return KeyInputFields()
        }
        index++
        val args = tokens.drop(index)
        if (combination) {
            val keys = mutableListOf<String>()
            var duration = ""
            var i = 0
            while (i < args.size) {
                if (args[i] == "-t" && i + 1 < args.size) {
                    duration = args[i + 1]
                    i += 2
                } else {
                    keys += args[i]
                    i++
                }
            }
            return KeyInputFields(
                combination = true,
                keys = keys.joinToString(" "),
                durationMs = duration,
                displayId = displayId,
            )
        }
        val options = mutableSetOf<KeyEventOption>()
        val keys = mutableListOf<String>()
        var delay = ""
        var duration = ""
        var i = 0
        while (i < args.size) {
            val token = args[i]
            val option = KeyEventOption.entries.firstOrNull { it.flag == token }
            when {
                option != null -> {
                    options += option
                    i++
                }
                token == "--delay" && i + 1 < args.size -> {
                    delay = args[i + 1]
                    i += 2
                }
                token == "--duration" && i + 1 < args.size -> {
                    duration = args[i + 1]
                    i += 2
                }
                else -> {
                    keys += token
                    i++
                }
            }
        }
        return KeyInputFields(
            combination = false,
            keys = keys.joinToString(" "),
            delayMs = delay,
            durationMs = duration,
            displayId = displayId,
            options = options,
        )
    }

    private fun resolveKeys(raw: String, resolveKey: (String) -> String): List<String> =
        raw.trim().split(WHITESPACE).filter { it.isNotEmpty() }.map(resolveKey)
}
