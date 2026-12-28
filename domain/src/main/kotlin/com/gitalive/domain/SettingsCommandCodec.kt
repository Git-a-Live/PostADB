package com.gitalive.domain

enum class SettingsNamespace(val value: String) {
    SYSTEM("system"),
    SECURE("secure"),
    GLOBAL("global"),
}

enum class SettingsAction(val value: String) {
    GET("get"),
    PUT("put"),
    DELETE("delete"),
    LIST("list"),
}

data class SettingsFields(
    val action: SettingsAction = SettingsAction.GET,
    val namespace: SettingsNamespace = SettingsNamespace.GLOBAL,
    val key: String = "",
    val value: String = "",
    val user: String = "",
)

/** One `key=value` line printed by `settings list <namespace>`. */
data class SettingsEntry(
    val key: String,
    val value: String,
)

/**
 * Converts between the Settings form fields and `settings [--user <id>] <action> <namespace> ...`
 * shell commands. `--user` is emitted before the action so the form works on both legacy and
 * current settings shell parsers. Omitting `--user` targets the system user (user 0), matching the
 * device shell; `current` and `cur` select the current foreground user.
 */
object SettingsCommandCodec {

    private val SAFE_TOKEN = Regex("[A-Za-z0-9_.,:=+/@%-]+")
    private val USER_ID = Regex("[0-9]+")

    fun actionLabelKey(action: SettingsAction): String = when (action) {
        SettingsAction.GET -> "adb.setting.action.get"
        SettingsAction.PUT -> "adb.setting.action.put"
        SettingsAction.DELETE -> "adb.setting.action.delete"
        SettingsAction.LIST -> "adb.setting.action.list"
    }

    /** Accepts a blank user, `current`, `cur` or a numeric user id; anything else is rejected. */
    fun isValidUser(raw: String): Boolean {
        val user = raw.trim()
        return user.isEmpty() || user == "current" || user == "cur" || USER_ID.matches(user)
    }

    fun isEmpty(fields: SettingsFields): Boolean = when (fields.action) {
        SettingsAction.LIST -> false
        SettingsAction.GET, SettingsAction.DELETE -> fields.key.trim().isEmpty()
        SettingsAction.PUT -> fields.key.trim().isEmpty()
    }

    fun build(fields: SettingsFields): String {
        val parts = mutableListOf("settings")
        val user = fields.user.trim()
        if (user.isNotEmpty()) {
            parts += "--user"
            parts += quoteIfNeeded(user)
        }
        parts += fields.action.value
        parts += fields.namespace.value
        when (fields.action) {
            SettingsAction.GET, SettingsAction.DELETE -> {
                val key = fields.key.trim()
                if (key.isNotEmpty()) parts += quoteIfNeeded(key)
            }
            SettingsAction.PUT -> {
                val key = fields.key.trim()
                if (key.isNotEmpty()) parts += quoteIfNeeded(key)
                parts += quoteIfNeeded(fields.value.trim())
            }
            SettingsAction.LIST -> Unit
        }
        return parts.joinToString(" ")
    }

    fun parse(command: String): SettingsFields {
        val tokens = CommandTokenizer.tokenize(command).toMutableList()
        if (tokens.firstOrNull() == "shell") tokens.removeAt(0)
        if (tokens.firstOrNull() == "settings") tokens.removeAt(0)
        var user = ""
        var action: SettingsAction? = null
        var namespace: SettingsNamespace? = null
        var key = ""
        var value = ""
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            when {
                token == "--user" && index + 1 < tokens.size -> {
                    user = tokens[index + 1]
                    index += 2
                }
                action == null && SettingsAction.entries.any { it.value.equals(token, ignoreCase = true) } -> {
                    action = SettingsAction.entries.first { it.value.equals(token, ignoreCase = true) }
                    index++
                }
                namespace == null && SettingsNamespace.entries.any { it.value.equals(token, ignoreCase = true) } -> {
                    namespace = SettingsNamespace.entries.first { it.value.equals(token, ignoreCase = true) }
                    index++
                }
                action != null && key.isEmpty() -> {
                    key = token
                    index++
                }
                action == SettingsAction.PUT && value.isEmpty() -> {
                    value = token
                    index++
                }
                else -> index++
            }
        }
        return SettingsFields(
            action = action ?: SettingsAction.GET,
            namespace = namespace ?: SettingsNamespace.GLOBAL,
            key = key,
            value = value,
            user = user,
        )
    }

    /**
     * Parses `settings list <namespace>` output. Each non-blank line is `key=value`; the first
     * `=` separates the key from a value that may itself contain `=`. Entries are sorted by key.
     */
    fun parseList(output: String): List<SettingsEntry> =
        output.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                val key = if (separator < 0) line.trim() else line.substring(0, separator)
                if (key.isEmpty()) null
                else SettingsEntry(key, if (separator < 0) "" else line.substring(separator + 1))
            }
            .sortedBy { it.key }
            .toList()

    /**
     * Leaves plain identifier-like tokens unquoted for readability; every other value is wrapped in
     * double quotes with shell-significant characters escaped. Inside double quotes only `\`, `"`,
     * `$` and backticks are interpreted, so quoting also neutralizes `<`, `>`, `(`, `)`, `~`, `#`,
     * glob characters and blank values.
     */
    private fun quoteIfNeeded(value: String): String {
        if (SAFE_TOKEN.matches(value)) return value
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\$", "\\\$")
            .replace("`", "\\`")
        return "\"$escaped\""
    }
}
