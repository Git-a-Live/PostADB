package com.gitalive.domain

/** Gesture subcommands handled by the Input gesture block. */
enum class InputGesture(val subcommand: String) {
    TAP("tap"),
    SWIPE("swipe"),
    DRAGANDDROP("draganddrop"),
    ROLL("roll"),
    MOTIONEVENT("motionevent"),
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
    val action: String = "",
    val displayId: String = "",
)

/**
 * Converts between the Input gesture block fields and `input ...` device shell commands.
 * Matches `InputShellCommand`: `input [source] [-d display] <tap|swipe|draganddrop|roll|motionevent> ...`.
 * Key events and text are separate command blocks and are not represented here.
 */
object InputCommandCodec {
    const val DEFAULT_MOTION_EVENT_ACTION = "DOWN"
    val MOTION_EVENT_ACTIONS: List<String> = listOf("DOWN", "UP", "MOVE", "CANCEL")

    fun build(fields: InputFields): String {
        val parts = mutableListOf("input")
        val source = fields.source.token
        if (source.isNotEmpty()) parts += source
        val displayId = fields.displayId.trim()
        if (displayId.isNotEmpty()) parts += listOf("-d", displayId)
        parts += fields.gesture.subcommand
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
                parts += fields.action.trim().ifEmpty { DEFAULT_MOTION_EVENT_ACTION }
                parts += fields.x.trim()
                parts += fields.y.trim()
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
        val positional = tokens.drop(index)
        val base = InputFields(
            gesture = gesture,
            source = source ?: InputSource.DEFAULT,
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
                action = positional.getOrNull(0).orEmpty(),
                x = positional.getOrNull(1).orEmpty(),
                y = positional.getOrNull(2).orEmpty(),
            )
        }
    }
}
