package com.gitalive.domain

/**
 * Parses a custom command into either an ADB shell command body or a raw `adb` invocation.
 * Input starting with an `adb` token is treated as a full adb command line; anything else
 * is executed inside `adb shell`.
 */
object AdbCommandLine {

    sealed interface Command {
        data class Shell(val command: String) : Command
        data class RawAdb(val args: List<String>) : Command
    }

    private const val ADB_TOKEN = "adb"

    fun parse(input: String): Command {
        val tokens = tokenize(input)
        if (tokens.size >= 2 && tokens.first().equals(ADB_TOKEN, ignoreCase = true)) {
            return Command.RawAdb(tokens.drop(1))
        }
        return Command.Shell(input.trim())
    }

    /** Splits a command line on whitespace while honoring single/double quotes and backslash escapes. */
    fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var escaping = false
        var hasToken = false
        for (ch in input) {
            when {
                escaping -> {
                    current.append(ch)
                    escaping = false
                }
                ch == '\\' && quote != '\'' -> escaping = true
                quote != null -> if (ch == quote) quote = null else current.append(ch)
                ch == '"' || ch == '\'' -> {
                    quote = ch
                    hasToken = true
                }
                ch.isWhitespace() -> {
                    if (hasToken) {
                        tokens += current.toString()
                        current.setLength(0)
                        hasToken = false
                    }
                }
                else -> {
                    current.append(ch)
                    hasToken = true
                }
            }
        }
        if (hasToken) tokens += current.toString()
        return tokens
    }
}
