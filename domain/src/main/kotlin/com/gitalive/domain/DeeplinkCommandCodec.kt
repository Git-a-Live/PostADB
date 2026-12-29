package com.gitalive.domain

data class DeeplinkQueryParam(
    val key: String = "",
    val value: String = "",
)

data class DeeplinkFields(
    val action: String = "",
    val scheme: String = "",
    val host: String = "",
    val path: String = "",
    val queryParams: List<DeeplinkQueryParam> = emptyList(),
    val displayId: String = "",
    /** Free-form `am start` arguments (e.g. `-p`, `-n`, `-f`, `-W`) appended after the `-d` URI. */
    val extraOptions: String = "",
)

/**
 * Converts between the deeplink form fields and the `am start` shell command.
 */
object DeeplinkCommandCodec {
    const val ACTION_VIEW = "android.intent.action.VIEW"
    private const val COMMAND_PREFIX = "am"
    private const val SUBCOMMAND_START = "start"

    fun buildQuery(params: List<DeeplinkQueryParam>): String =
        params.mapNotNull { param ->
            val key = param.key.trim()
            if (key.isEmpty()) return@mapNotNull null
            val value = param.value.trim()
            if (value.isEmpty()) key else "$key=$value"
        }.joinToString("&")

    fun parseQuery(query: String): List<DeeplinkQueryParam> {
        val cleaned = query.trim().removePrefix("?")
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('&').filter { it.isNotEmpty() }.map { part ->
            val eqIndex = part.indexOf('=')
            if (eqIndex < 0) {
                DeeplinkQueryParam(key = part)
            } else {
                DeeplinkQueryParam(key = part.substring(0, eqIndex), value = part.substring(eqIndex + 1))
            }
        }
    }

    fun buildUri(fields: DeeplinkFields): String {
        val scheme = fields.scheme.trim().removeSuffix("://")
        val host = fields.host.trim()
        val path = fields.path.trim()
        val query = buildQuery(fields.queryParams)
        if (scheme.isEmpty() && host.isEmpty()) return ""
        val sb = StringBuilder()
        if (scheme.isNotEmpty()) sb.append(scheme).append("://")
        sb.append(host)
        if (path.isNotEmpty()) {
            if (!path.startsWith("/")) sb.append('/')
            sb.append(path)
        }
        if (query.isNotEmpty()) sb.append('?').append(query)
        return sb.toString()
    }

    fun buildCommand(fields: DeeplinkFields): String {
        val uri = buildUri(fields)
        if (uri.isEmpty()) return ""
        val action = fields.action.trim()
        val actionPart = if (action.isEmpty()) "" else "-a $action "
        val displayId = fields.displayId.trim()
        val displayPart = if (displayId.isEmpty()) "" else "--display $displayId "
        val extra = fields.extraOptions.trim()
        val extraPart = if (extra.isEmpty()) "" else " $extra"
        return "am start ${actionPart}${displayPart}-d \"$uri\"$extraPart"
    }

    fun parse(command: String): DeeplinkFields {
        val tokens = CommandTokenizer.tokenize(command)
        var action = ""
        var uri = ""
        var displayId = ""
        val extraTokens = mutableListOf<String>()
        var i = 0
        if (i < tokens.size && tokens[i] == COMMAND_PREFIX) i++
        if (i < tokens.size && tokens[i] == SUBCOMMAND_START) i++
        while (i < tokens.size) {
            when (tokens[i]) {
                "-a" -> { if (i + 1 < tokens.size) action = tokens[i + 1]; i += 2 }
                "-d" -> { if (i + 1 < tokens.size) uri = tokens[i + 1]; i += 2 }
                "--display" -> { if (i + 1 < tokens.size) displayId = tokens[i + 1]; i += 2 }
                else -> { extraTokens += tokens[i]; i++ }
            }
        }
        val extraOptions = extraTokens.joinToString(" ") { quoteIfNeeded(it) }
        if (uri.isEmpty()) {
            return DeeplinkFields(action = action, displayId = displayId, extraOptions = extraOptions)
        }

        val schemeEnd = uri.indexOf("://")
        if (schemeEnd < 0) {
            return DeeplinkFields(action = action, host = uri, displayId = displayId, extraOptions = extraOptions)
        }
        val scheme = uri.substring(0, schemeEnd)
        var rest = uri.substring(schemeEnd + 3)
        var query = ""
        val queryIdx = rest.indexOf('?')
        if (queryIdx >= 0) {
            query = rest.substring(queryIdx + 1)
            rest = rest.substring(0, queryIdx)
        }
        val queryParams = parseQuery(query)
        var host = rest
        var path = ""
        val slashIdx = rest.indexOf('/')
        if (slashIdx >= 0) {
            host = rest.substring(0, slashIdx)
            path = rest.substring(slashIdx + 1)
        }
        return DeeplinkFields(action, scheme, host, path, queryParams, displayId, extraOptions)
    }

    private fun quoteIfNeeded(value: String): String =
        if (value.any { it.isWhitespace() || it == '"' }) "\"${value.replace("\"", "\\\"")}\"" else value
}
