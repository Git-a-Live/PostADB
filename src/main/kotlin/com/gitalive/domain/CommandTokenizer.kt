package com.gitalive.domain

/**
 * Tokenizes an adb shell command string, honoring double-quoted segments and backslash escapes.
 */
object CommandTokenizer {
    fun tokenize(command: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var hasToken = false
        var i = 0
        while (i < command.length) {
            val ch = command[i]
            when {
                ch == '"' -> {
                    inQuotes = !inQuotes
                    hasToken = true
                }
                ch == '\\' && inQuotes && i + 1 < command.length -> {
                    i++
                    current.append(command[i])
                    hasToken = true
                }
                ch.isWhitespace() && !inQuotes -> {
                    if (hasToken || current.isNotEmpty()) {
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
            i++
        }
        if (hasToken || current.isNotEmpty()) tokens += current.toString()
        return tokens
    }
}
