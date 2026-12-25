package com.gitalive.domain

/**
 * Normalizes custom quick commands for IDE terminal execution and formats list display text.
 * Input whose first token is `adb` is treated as a full adb command line; anything else is
 * treated as an Android shell command and prefixed with `adb shell`.
 */
object CustomCommandLine {

    private const val ADB_TOKEN = "adb"
    private const val ADB_SHELL_PREFIX = "adb shell "
    private const val FALLBACK_REMARK_LENGTH = 40
    private const val MAX_COMMAND_DISPLAY_LENGTH = 60
    private const val ELLIPSIS = "\u2026"

    /** Converts user input into the command line sent to the IDE terminal. */
    fun toTerminalCommand(input: String): String {
        val command = input.trim()
        if (command.isEmpty()) return ""
        val firstToken = command.takeWhile { !it.isWhitespace() }
        return if (firstToken.equals(ADB_TOKEN, ignoreCase = true)) command else ADB_SHELL_PREFIX + command
    }

    /** Full remark shown in a list item; falls back to the command text when the remark is blank. */
    fun remarkText(remark: String, command: String): String =
        remark.trim().ifEmpty { command.trim() }

    /** Single-line command preview truncated with an ellipsis when too long. */
    fun displayCommand(command: String): String =
        shorten(command.trim().replace('\r', ' ').replace('\n', ' '), MAX_COMMAND_DISPLAY_LENGTH)

    /** Terminal tab title for an executed command. */
    fun terminalTitle(remark: String, command: String): String =
        remark.trim().ifEmpty { shorten(command.trim(), FALLBACK_REMARK_LENGTH) }

    internal fun shorten(text: String, maxLength: Int): String {
        if (text.length <= maxLength) return text
        if (maxLength <= 1) return ELLIPSIS
        return text.take(maxLength - 1).trimEnd() + ELLIPSIS
    }
}
