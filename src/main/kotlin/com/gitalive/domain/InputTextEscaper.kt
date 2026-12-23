package com.gitalive.domain

/**
 * Escapes text for `adb shell input text "<escaped>"`.
 */
object InputTextEscaper {
    fun escape(text: String): String = text.replace(" ", "%s")
        .replace("'", "'\\''")
        .replace("\"", "\\\"")
}
