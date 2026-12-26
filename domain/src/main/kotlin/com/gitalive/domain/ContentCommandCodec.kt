package com.gitalive.domain

enum class ContentCommand(val subcommand: String) {
    QUERY("query"),
    INSERT("insert"),
    UPDATE("update"),
    DELETE("delete"),
    CALL("call"),
}

data class ContentBind(
    val column: String = "",
    val type: String = "s",
    val value: String = "",
)

data class ContentFields(
    val command: ContentCommand = ContentCommand.QUERY,
    val uri: String = "",
    val user: String = "",
    val projection: String = "",
    val where: String = "",
    val sort: String = "",
    val method: String = "",
    val arg: String = "",
    val binds: List<ContentBind> = emptyList(),
)

/** Converts between the ContentProvider form fields and `content <subcommand>` shell commands. */
object ContentCommandCodec {
    const val DEFAULT_BIND_TYPE = "s"
    val BIND_TYPES: List<String> = listOf("s", "i", "l", "f", "d", "b", "n")
    private val BIND_TYPE_SET = BIND_TYPES.toSet()

    fun baseCommand(command: ContentCommand): String = "content ${command.subcommand}"

    fun bindTypeLabelKey(type: String): String? = when (type) {
        "s" -> "adb.content.bindType.s"
        "i" -> "adb.content.bindType.i"
        "l" -> "adb.content.bindType.l"
        "f" -> "adb.content.bindType.f"
        "d" -> "adb.content.bindType.d"
        "b" -> "adb.content.bindType.b"
        "n" -> "adb.content.bindType.n"
        else -> null
    }

    /** Resolves the bind type code from either a raw code or a labelled combo item (`Type：s`). */
    fun bindTypeFromLabel(label: String): String {
        val text = label.trim()
        if (text in BIND_TYPE_SET) return text
        val code = text.substringAfterLast('：').trim()
        return if (code in BIND_TYPE_SET) code else DEFAULT_BIND_TYPE
    }

    fun commandLabelKey(command: ContentCommand): String = when (command) {
        ContentCommand.QUERY -> "adb.content.cmd.query"
        ContentCommand.INSERT -> "adb.content.cmd.insert"
        ContentCommand.UPDATE -> "adb.content.cmd.update"
        ContentCommand.DELETE -> "adb.content.cmd.delete"
        ContentCommand.CALL -> "adb.content.cmd.call"
    }

    /** Resolves the actual `query`/`insert`… subcommand from a labelled or raw combo item. */
    fun commandFromLabel(label: String): ContentCommand {
        val text = label.trim()
        return ContentCommand.entries.firstOrNull { it.subcommand == text }
            ?: ContentCommand.entries.firstOrNull { text.endsWith("：${it.subcommand}") || text.endsWith(" ${it.subcommand}") }
            ?: ContentCommand.QUERY
    }

    fun isEmpty(fields: ContentFields): Boolean = build(fields) == baseCommand(fields.command)

    fun build(fields: ContentFields): String {
        val parts = mutableListOf("content", fields.command.subcommand)
        val uri = fields.uri.trim()
        if (uri.isNotEmpty()) parts += listOf("--uri", quoteIfNeeded(uri))

        val user = fields.user.trim()
        if (user.isNotEmpty() && fields.command != ContentCommand.CALL) {
            parts += listOf("--user", user)
        }

        fun opt(flag: String, value: String) {
            val trimmed = value.trim()
            if (trimmed.isNotEmpty()) parts += listOf(flag, quoteIfNeeded(trimmed))
        }

        val bindFlag = when (fields.command) {
            ContentCommand.INSERT, ContentCommand.UPDATE -> "--bind"
            ContentCommand.QUERY, ContentCommand.DELETE, ContentCommand.CALL -> "--extra"
        }
        when (fields.command) {
            ContentCommand.QUERY -> {
                opt("--projection", fields.projection)
                opt("--where", fields.where)
                opt("--sort", fields.sort)
            }
            ContentCommand.UPDATE, ContentCommand.DELETE -> opt("--where", fields.where)
            ContentCommand.CALL -> {
                opt("--method", fields.method)
                opt("--arg", fields.arg)
            }
            ContentCommand.INSERT -> Unit
        }
        fields.binds.forEach { bind ->
            val column = bind.column.trim()
            if (column.isEmpty()) return@forEach
            val type = bind.type.trim().ifEmpty { DEFAULT_BIND_TYPE }
            val value = bind.value.trim()
            parts += bindFlag
            parts += quoteIfNeeded("$column:$type:$value")
        }
        return parts.joinToString(" ")
    }

    fun parse(command: String): ContentFields {
        val tokens = CommandTokenizer.tokenize(command)
        var i = 0
        if (i < tokens.size && tokens[i] == "content") i++
        var commandType = ContentCommand.QUERY
        if (i < tokens.size) {
            val parsed = ContentCommand.entries.firstOrNull { it.subcommand == tokens[i] }
            if (parsed != null) {
                commandType = parsed
                i++
            }
        }
        var uri = ""
        var user = ""
        var projection = ""
        var where = ""
        var sort = ""
        var method = ""
        var arg = ""
        val binds = mutableListOf<ContentBind>()

        while (i < tokens.size) {
            val token = tokens[i]
            val next = tokens.getOrNull(i + 1)
            when {
                token in setOf("--uri", "--user", "--projection", "--where", "--sort", "--method", "--arg") && next != null -> {
                    when (token) {
                        "--uri" -> uri = next
                        "--user" -> user = next
                        "--projection" -> projection = next
                        "--where" -> where = next
                        "--sort" -> sort = next
                        "--method" -> method = next
                        "--arg" -> arg = next
                    }
                    i += 2
                }
                token == "--bind" || token == "--extra" -> {
                    if (next != null) {
                        val parts = next.split(":", limit = 3)
                        if (parts.size >= 2) {
                            binds += ContentBind(
                                column = parts[0],
                                type = parts[1].ifEmpty { DEFAULT_BIND_TYPE },
                                value = parts.getOrNull(2).orEmpty()
                            )
                        }
                        i += 2
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return ContentFields(commandType, uri, user, projection, where, sort, method, arg, binds)
    }

    private fun quoteIfNeeded(value: String): String =
        if (value.any { it.isWhitespace() || it == '"' || it == '\'' || it == '$' || it == '\\' ||
                it == ';' || it == '&' || it == '|' || it == '*' || it == '?' }) {
            "\"${value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\$", "\\" + "\$")}\""
        } else {
            value
        }
}
