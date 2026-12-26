package com.gitalive.ui

/**
 * Converts plain-text status output into a Swing tooltip. Swing only renders HTML when the
 * string starts with `<html>`; escaping keeps markup characters in error output visible and
 * explicit `<br>` tags preserve multi-line status details.
 */
internal fun htmlTooltip(text: String?): String? {
    if (text.isNullOrEmpty()) return null
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val escaped = buildString(normalized.length + 16) {
        for (ch in normalized) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\n' -> append("<br>")
                else -> append(ch)
            }
        }
    }
    return "<html>$escaped</html>"
}
