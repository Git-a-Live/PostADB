package com.gitalive.domain

/** Result of listing child directories of one directory on the connected device. */
data class DeviceDirectoryListing(
    val directories: List<String> = emptyList(),
    val error: String? = null,
)

/** Builds and parses `adb shell ls -1p` commands used by the device directory tree picker. */
object DeviceDirectoryListingParser {

    const val ROOT = "/"

    /** Normalizes a user-entered device path: absolute, collapsed slashes, no trailing slash except root. */
    fun normalize(path: String?): String {
        val raw = path?.trim().orEmpty()
        if (raw.isEmpty()) return ROOT
        val absolute = if (raw.startsWith("/")) raw else "/$raw"
        val collapsed = absolute.replace(Regex("/+"), "/")
        return if (collapsed.length > 1) collapsed.trimEnd('/').ifEmpty { ROOT } else ROOT
    }

    fun childPath(parent: String, name: String): String {
        val base = normalize(parent)
        val child = name.trim('/')
        return if (base == ROOT) "/$child" else "$base/$child"
    }

    /** POSIX single-quote escaping for device shell arguments. */
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Command passed to `adb shell` that lists one directory entry per line, suffixing folders with `/`. */
    fun listCommand(path: String): String = "ls -1p ${shellQuote(normalize(path))}"

    fun parse(output: String): DeviceDirectoryListing {
        val text = output.trim()
        if (text.isEmpty()) return DeviceDirectoryListing()
        if (text.startsWith("ERROR:", ignoreCase = true)) {
            return DeviceDirectoryListing(error = text.substringAfter(':').trim().ifEmpty { text })
        }
        val lines = text.lines().map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return DeviceDirectoryListing()

        val error = lines.firstOrNull { line ->
            val trimmed = line.trim()
            trimmed.startsWith("ls:", ignoreCase = true) ||
                trimmed.startsWith("adb:", ignoreCase = true) ||
                trimmed.startsWith("error:", ignoreCase = true) ||
                trimmed.contains("Permission denied", ignoreCase = true) ||
                trimmed.contains("No such file or directory", ignoreCase = true) ||
                trimmed.contains("Not a directory", ignoreCase = true)
        }
        if (error != null) {
            return DeviceDirectoryListing(error = text)
        }

        val directories = lines.asSequence()
            .map { it.trim() }
            .filter { it.endsWith("/") }
            .map { it.dropLast(1) }
            .filter { it.isNotEmpty() && it != "." && it != ".." && !it.contains('/') }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .toList()
        return DeviceDirectoryListing(directories = directories)
    }
}
