package com.gitalive.domain

enum class WmCommandType(val subcommand: String) {
    SIZE("size"),
    DENSITY("density"),
    SCALING("scaling"),
    DISMISS_KEYGUARD("dismiss-keyguard"),
}

enum class WmAction(val token: String) {
    SET(""),
    RESET("reset"),
    QUERY(""),
}

data class WmFields(
    val type: WmCommandType = WmCommandType.SIZE,
    val action: WmAction = WmAction.SET,
    val width: String = "",
    val height: String = "",
    val dp: Boolean = false,
    val density: String = "",
    val scaling: String = "",
    val displayId: String = "",
)

/**
 * Converts between the Window Manager form fields and `wm <subcommand> [value]` device shell
 * commands. Each command type carries its own dedicated value fields: `size` takes width/height
 * plus a px/dp unit, `density` takes a dpi value, and `scaling` picks from presets.
 */
object WmCommandCodec {
    val SCALING_MODES: List<String> = listOf("auto", "off")
    private val SIZE_PATTERN = Regex("^(\\d+)x(\\d+)(dp)?$")

    fun scalingLabelKey(mode: String): String? = when (mode) {
        "auto" -> "adb.wm.scaling.auto"
        "off" -> "adb.wm.scaling.off"
        else -> null
    }

    fun scalingFromLabel(label: String): String {
        val text = label.trim()
        return when {
            text == "auto" || text == "off" -> text
            text.endsWith("：auto") || text.endsWith(" auto") -> "auto"
            text.endsWith("：off") || text.endsWith(" off") -> "off"
            else -> text.substringAfterLast('：').substringAfterLast(' ')
        }
    }

    fun build(fields: WmFields): String {
        val parts = mutableListOf("wm", fields.type.subcommand)
        when (fields.type) {
            WmCommandType.SIZE -> when (fields.action) {
                WmAction.QUERY -> {}
                WmAction.RESET -> parts += "reset"
                WmAction.SET -> {
                    val w = fields.width.trim()
                    val h = fields.height.trim()
                    if (w.isNotEmpty() && h.isNotEmpty()) {
                        parts += "${w}x$h${if (fields.dp) "dp" else ""}"
                    }
                }
            }
            WmCommandType.DENSITY -> when (fields.action) {
                WmAction.QUERY -> {}
                WmAction.RESET -> parts += "reset"
                WmAction.SET -> fields.density.trim().takeIf { it.isNotEmpty() }?.let { parts += it }
            }
            WmCommandType.SCALING -> fields.scaling.trim().takeIf { it.isNotEmpty() }?.let { parts += it }
            WmCommandType.DISMISS_KEYGUARD -> {}
        }
        val displayId = fields.displayId.trim()
        val supportsDisplay = fields.type == WmCommandType.SIZE ||
            fields.type == WmCommandType.DENSITY ||
            fields.type == WmCommandType.SCALING
        if (supportsDisplay && displayId.isNotEmpty()) {
            parts += "-d"
            parts += displayId
        }
        return parts.joinToString(" ")
    }

    fun buildTerminalCommand(adbPath: String, serial: String, fields: WmFields): String {
        val executable = if (adbPath.any { it.isWhitespace() || it == '"' }) {
            "\"${adbPath.replace("\"", "\\\"")}\""
        } else {
            adbPath
        }
        return "$executable -s $serial shell ${build(fields)}"
    }

    fun isEmpty(fields: WmFields): Boolean = when (fields.type) {
        WmCommandType.SIZE -> fields.action == WmAction.SET &&
            (fields.width.isBlank() || fields.height.isBlank())
        WmCommandType.DENSITY -> fields.action == WmAction.SET && fields.density.isBlank()
        WmCommandType.SCALING -> fields.scaling.isBlank()
        WmCommandType.DISMISS_KEYGUARD -> false
    }

    fun parse(command: String): WmFields {
        val tokens = CommandTokenizer.tokenize(command).toMutableList()
        if (tokens.firstOrNull() == "shell") tokens.removeAt(0)
        if (tokens.firstOrNull() == "wm") tokens.removeAt(0)
        if (tokens.isEmpty()) return WmFields()
        val type = WmCommandType.entries.firstOrNull { it.subcommand == tokens[0] } ?: WmCommandType.SIZE
        val rest = tokens.drop(1).toMutableList()
        var displayId = ""
        val displayIndex = rest.indexOf("-d")
        if (displayIndex >= 0 && displayIndex + 1 < rest.size) {
            displayId = rest[displayIndex + 1]
            rest.removeAt(displayIndex + 1)
            rest.removeAt(displayIndex)
        }
        val value = rest.joinToString(" ")
        val parsed = when (type) {
            WmCommandType.SIZE -> parseSize(value)
            WmCommandType.DENSITY -> parseDensity(value)
            WmCommandType.SCALING -> WmFields(type = type, action = WmAction.SET, scaling = value)
            WmCommandType.DISMISS_KEYGUARD -> WmFields(type = type, action = WmAction.SET)
        }
        return parsed.copy(displayId = displayId)
    }

    private fun parseSize(value: String): WmFields {
        if (value == "reset") return WmFields(type = WmCommandType.SIZE, action = WmAction.RESET)
        val match = SIZE_PATTERN.matchEntire(value) ?: return WmFields(type = WmCommandType.SIZE, action = WmAction.SET)
        return WmFields(
            type = WmCommandType.SIZE,
            action = WmAction.SET,
            width = match.groupValues[1],
            height = match.groupValues[2],
            dp = match.groupValues[3].isNotEmpty()
        )
    }

    private fun parseDensity(value: String): WmFields {
        if (value == "reset") return WmFields(type = WmCommandType.DENSITY, action = WmAction.RESET)
        return WmFields(type = WmCommandType.DENSITY, action = WmAction.SET, density = value)
    }
}
