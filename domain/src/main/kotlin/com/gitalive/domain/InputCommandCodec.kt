package com.gitalive.domain

enum class InputGesture(val subcommand: String) {
    TAP("tap"),
    SWIPE("swipe"),
    DRAGANDDROP("draganddrop"),
    ROLL("roll"),
    MOTIONEVENT("motionevent"),
    KEYEVENT("keyevent"),
    KEYCOMBINATION("keycombination"),
    TEXT("text"),
}

enum class InputSource(val token: String) {
    DEFAULT(""),
    TOUCHSCREEN("touchscreen"),
    KEYBOARD("keyboard"),
    DPAD("dpad"),
    MOUSE("mouse"),
    TOUCHPAD("touchpad"),
    STYLUS("stylus"),
    GAMEPAD("gamepad"),
    JOYSTICK("joystick"),
    TRACKBALL("trackball"),
}

data class InputFields(
    val gesture: InputGesture = InputGesture.TAP,
    val source: InputSource = InputSource.DEFAULT,
    val x: String = "",
    val y: String = "",
    val x2: String = "",
    val y2: String = "",
    val durationMs: String = "",
    val keyEvents: String = "",
    val text: String = "",
    val options: String = "",
    val displayId: String = "",
)

/**
 * Converts between the Input gesture form fields and `input ...` device shell commands.
 * Matches `InputShellCommand`: `input [source] <tap|swipe|draganddrop|keyevent|keycombination|text> ...`.
 */
object InputCommandCodec {
    val KEY_EVENTS: List<String> = listOf(
        "KEYCODE_HOME",
        "KEYCODE_BACK",
        "KEYCODE_APP_SWITCH",
        "KEYCODE_MENU",
        "KEYCODE_ENTER",
        "KEYCODE_DEL",
        "KEYCODE_TAB",
        "KEYCODE_DPAD_UP",
        "KEYCODE_DPAD_DOWN",
        "KEYCODE_DPAD_LEFT",
        "KEYCODE_DPAD_RIGHT",
        "KEYCODE_DPAD_CENTER",
        "KEYCODE_VOLUME_UP",
        "KEYCODE_VOLUME_DOWN",
        "KEYCODE_VOLUME_MUTE",
        "KEYCODE_POWER",
        "KEYCODE_WAKEUP",
        "KEYCODE_SLEEP",
        "KEYCODE_CAMERA",
        "KEYCODE_SEARCH",
        "KEYCODE_MEDIA_PLAY_PAUSE",
    )

    fun build(fields: InputFields): String {
        val parts = mutableListOf("input")
        val source = fields.source.token
        if (source.isNotEmpty()) parts += source
        val displayId = fields.displayId.trim()
        if (displayId.isNotEmpty()) parts += listOf("-d", displayId)
        parts += fields.gesture.subcommand
        val options = fields.options.trim()
        if (options.isNotEmpty()) parts += options
        when (fields.gesture) {
            InputGesture.TAP -> {
                parts += fields.x.trim()
                parts += fields.y.trim()
            }
            InputGesture.SWIPE, InputGesture.DRAGANDDROP -> {
                parts += fields.x.trim()
                parts += fields.y.trim()
                parts += fields.x2.trim()
                parts += fields.y2.trim()
                val duration = fields.durationMs.trim()
                if (duration.isNotEmpty()) parts += duration
            }
            InputGesture.ROLL -> {
                parts += fields.x.trim()
                parts += fields.y.trim()
            }
            InputGesture.MOTIONEVENT -> {
                parts += fields.keyEvents.trim().ifEmpty { "DOWN" }
                parts += fields.x.trim()
                parts += fields.y.trim()
            }
            InputGesture.KEYEVENT, InputGesture.KEYCOMBINATION -> {
                parts += fields.keyEvents.trim()
            }
            InputGesture.TEXT -> {
                parts += quoteText(fields.text.trim())
            }
        }
        return parts.filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun buildTerminalCommand(adbPath: String, serial: String, fields: InputFields): String {
        val executable = if (adbPath.any { it.isWhitespace() || it == '"' }) {
            "\"${adbPath.replace("\"", "\\\"")}\""
        } else {
            adbPath
        }
        return "$executable -s $serial shell ${build(fields)}"
    }

    fun isEmpty(fields: InputFields): Boolean = build(fields) == "input ${fields.gesture.subcommand}"

    fun parse(command: String): InputFields {
        val tokens = CommandTokenizer.tokenize(command).toMutableList()
        if (tokens.firstOrNull() == "shell") tokens.removeAt(0)
        if (tokens.firstOrNull() == "input") tokens.removeAt(0)
        if (tokens.isEmpty()) return InputFields()
        var index = 0
        val source = InputSource.entries.firstOrNull { it.token == tokens[0] && it.token.isNotEmpty() }
        if (source != null) index++
        var displayId = ""
        if (tokens.getOrNull(index) == "-d" && index + 1 < tokens.size) {
            displayId = tokens[index + 1]
            index += 2
        }
        val gesture = InputGesture.entries.firstOrNull { it.subcommand == tokens.getOrNull(index) }
            ?: return InputFields()
        index++
        val args = tokens.drop(index)
        val options = mutableListOf<String>()
        val positional = mutableListOf<String>()
        for (arg in args) {
            if (arg.startsWith("-")) options += arg else positional += arg
        }
        val base = InputFields(
            gesture = gesture,
            source = source ?: InputSource.DEFAULT,
            options = options.joinToString(" "),
            displayId = displayId,
        )
        return when (gesture) {
            InputGesture.TAP -> base.copy(
                x = positional.getOrNull(0).orEmpty(),
                y = positional.getOrNull(1).orEmpty(),
            )
            InputGesture.SWIPE, InputGesture.DRAGANDDROP -> base.copy(
                x = positional.getOrNull(0).orEmpty(),
                y = positional.getOrNull(1).orEmpty(),
                x2 = positional.getOrNull(2).orEmpty(),
                y2 = positional.getOrNull(3).orEmpty(),
                durationMs = positional.getOrNull(4).orEmpty(),
            )
            InputGesture.ROLL -> base.copy(
                x = positional.getOrNull(0).orEmpty(),
                y = positional.getOrNull(1).orEmpty(),
            )
            InputGesture.MOTIONEVENT -> base.copy(
                keyEvents = positional.getOrNull(0).orEmpty(),
                x = positional.getOrNull(1).orEmpty(),
                y = positional.getOrNull(2).orEmpty(),
            )
            InputGesture.KEYEVENT, InputGesture.KEYCOMBINATION -> base.copy(
                keyEvents = positional.joinToString(" "),
            )
            InputGesture.TEXT -> base.copy(
                text = positional.joinToString(" "),
            )
        }
    }

    private fun quoteText(value: String): String {
        if (value.isEmpty()) return ""
        val escaped = value.replace(" ", "%s")
        return if (escaped.any { it == '*' || it == '"' || it == '\'' }) {
            "\"${escaped.replace("\"", "\\\"")}\""
        } else {
            escaped
        }
    }
}
