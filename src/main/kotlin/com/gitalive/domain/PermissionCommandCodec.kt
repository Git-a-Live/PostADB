package com.gitalive.domain

enum class PermissionAction(val subcommand: String) {
    GRANT("grant"),
    REVOKE("revoke"),
}

data class PermissionFields(
    val action: PermissionAction = PermissionAction.GRANT,
    val packageName: String = "",
    val permission: String = "",
    val user: String = "",
)

/** Converts between the pm grant/revoke form fields and `pm <action>` shell commands. */
object PermissionCommandCodec {

    fun baseCommand(action: PermissionAction): String = "pm ${action.subcommand}"

    fun actionLabelKey(action: PermissionAction): String = when (action) {
        PermissionAction.GRANT -> "adb.permission.action.grant"
        PermissionAction.REVOKE -> "adb.permission.action.revoke"
    }

    /** Resolves the actual `grant`/`revoke` subcommand from a labelled or raw combo item. */
    fun actionFromLabel(label: String): PermissionAction {
        val text = label.trim()
        return PermissionAction.entries.firstOrNull { it.subcommand == text }
            ?: PermissionAction.entries.firstOrNull { text.endsWith("：${it.subcommand}") || text.endsWith(" ${it.subcommand}") }
            ?: PermissionAction.GRANT
    }

    fun isEmpty(fields: PermissionFields): Boolean = build(fields) == baseCommand(fields.action)

    fun build(fields: PermissionFields): String {
        val parts = mutableListOf("pm", fields.action.subcommand)
        val user = fields.user.trim()
        if (user.isNotEmpty()) parts += listOf("--user", user)
        val packageName = fields.packageName.trim()
        val permission = fields.permission.trim()
        if (packageName.isNotEmpty()) parts += packageName
        if (permission.isNotEmpty()) parts += permission
        return parts.joinToString(" ")
    }

    fun parse(command: String): PermissionFields {
        val tokens = CommandTokenizer.tokenize(command)
        var i = 0
        if (i < tokens.size && tokens[i] == "pm") i++
        var action = PermissionAction.GRANT
        if (i < tokens.size) {
            val parsed = PermissionAction.entries.firstOrNull { it.subcommand == tokens[i] }
            if (parsed != null) {
                action = parsed
                i++
            }
        }
        var user = ""
        val positionals = mutableListOf<String>()
        while (i < tokens.size) {
            if (tokens[i] == "--user" && i + 1 < tokens.size) {
                user = tokens[i + 1]
                i += 2
            } else {
                positionals += tokens[i]
                i++
            }
        }
        return PermissionFields(
            action = action,
            packageName = positionals.getOrNull(0).orEmpty(),
            permission = positionals.getOrNull(1).orEmpty(),
            user = user,
        )
    }
}
