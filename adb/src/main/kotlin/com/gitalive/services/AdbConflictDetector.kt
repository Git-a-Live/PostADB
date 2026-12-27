package com.gitalive.services

/**
 * Detects ADB resource conflicts caused by processes outside this IDE instance. Parsing is a
 * pure function over raw command output so it can be unit tested without host process state.
 *
 * Evidence kinds:
 * - [Kind.PORT_HIJACKED]: `adb` could not bind port 5037 because a non-adb process is listening
 *   there (emulator, phone assistant, another debug bridge).
 * - [Kind.DAEMON_START_FAILED]: `adb` could not start its daemon and no foreign listener explains
 *   it (for example a legacy USB-direct transport or a transient failure).
 * - [Kind.SERVER_VERSION_MISMATCH]: the running ADB server speaks a different protocol than the
 *   client binary; the client restarts the server, callers see the failure once.
 * - [Kind.EXTERNAL_ADB_CLIENT]: a long-running `adb` client process outside this IDE is present.
 */
object AdbConflictDetector {

    const val ADB_SERVER_PORT = 5037

    /** Long-running adb clients only: short-lived commands from other tools finish in seconds. */
    const val EXTERNAL_CLIENT_MIN_ELAPSED_SECONDS = 30L

    enum class Kind {
        PORT_HIJACKED,
        DAEMON_START_FAILED,
        SERVER_VERSION_MISMATCH,
        EXTERNAL_ADB_CLIENT,
    }

    data class Listener(val pid: Int, val processName: String)

    data class Evidence(
        val kind: Kind,
        val processName: String = "",
        val pid: Int? = null,
        val detail: String = "",
    )

    /**
     * Classifies `adb` failure output. [listeners] is the current list of processes listening on
     * port 5037, consulted only when the output reports a bind failure.
     */
    fun detect(adbOutput: String, listeners: List<Listener>): Evidence? {
        val text = adbOutput.lowercase()
        if ("cannot bind" in text || "could not install *smartsocket* listener" in text) {
            val listener = listeners.firstOrNull()
            if (listener != null && !isAdb(listener.processName)) {
                return Evidence(
                    kind = Kind.PORT_HIJACKED,
                    processName = listener.processName,
                    pid = listener.pid,
                    detail = adbOutput.trim(),
                )
            }
            return Evidence(kind = Kind.DAEMON_START_FAILED, detail = adbOutput.trim())
        }
        if (Regex("adb server version \\(\\d+\\) doesn't match this client \\(\\d+\\)").containsMatchIn(text)) {
            return Evidence(kind = Kind.SERVER_VERSION_MISMATCH, detail = adbOutput.trim())
        }
        if ("failed to start daemon" in text || "cannot connect to daemon" in text ||
            "failed to check server version" in text
        ) {
            return Evidence(kind = Kind.DAEMON_START_FAILED, detail = adbOutput.trim())
        }
        return null
    }

    /**
     * Parses `netstat -ano -p tcp` output and returns the PIDs with a TCP listener on [port].
     * Lines look like `TCP 127.0.0.1:5037 0.0.0.0:0 LISTENING 28244`.
     */
    fun parseListeningPids(netstatOutput: String, port: Int = ADB_SERVER_PORT): List<Int> =
        netstatOutput.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(WHITESPACE)
            if (parts.size < 5 || !parts[0].equals("TCP", ignoreCase = true)) return@mapNotNull null
            if (!parts[1].endsWith(":$port")) return@mapNotNull null
            if (!parts[3].equals("LISTENING", ignoreCase = true)) return@mapNotNull null
            parts[4].toIntOrNull()
        }.distinct().toList()

    /**
     * Parses `tasklist /FO CSV /NH` rows and returns `PID` to image name. Rows look like
     * `"adb.exe","28244","Console","6","11,252 K"`.
     */
    fun parseTaskListCsv(tasklistOutput: String): Map<Int, String> =
        tasklistOutput.lineSequence().mapNotNull { line ->
            val fields = line.split("\",\"").map { it.trim('"', ' ') }
            if (fields.size < 2) return@mapNotNull null
            val pid = fields[1].toIntOrNull() ?: return@mapNotNull null
            val name = fileName(fields[0])
            if (name.isEmpty()) return@mapNotNull null
            pid to name
        }.toMap()

    /**
     * Parses `Get-CimInstance Win32_Process | ConvertTo-Csv -NoTypeInformation` (or WMIC CSV)
     * output and returns the command lines of `adb`/`adb.exe` processes.
     */
    fun parseAdbCommandLines(csvOutput: String): List<String> =
        csvOutput.lineSequence().mapNotNull { line ->
            val commandLine = csvCommandLine(line.trim()) ?: return@mapNotNull null
            val first = firstToken(commandLine) ?: return@mapNotNull null
            if (isAdb(fileName(first))) commandLine else null
        }.toList()

    /**
     * Parses `ps -eo pid,etimes,comm,args` output and returns `(elapsedSeconds, commandLine)`
     * for `adb` processes.
     */
    fun parseAdbProcessCommAndArgs(psOutput: String): List<Pair<Long, String>> =
        psOutput.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(WHITESPACE, limit = 4)
            if (parts.size < 4) return@mapNotNull null
            val elapsed = parts[1].toLongOrNull() ?: return@mapNotNull null
            if (!isAdb(fileName(parts[2]))) return@mapNotNull null
            elapsed to parts[3]
        }.toList()

    /**
     * Reads processes listening on [port] with their image names via `netstat` and `tasklist`.
     * A missing tool yields an empty list.
     */
    suspend fun listenersOnPort(port: Int = ADB_SERVER_PORT): List<Listener> {
        val netstat = runHost(listOf("netstat", "-ano", "-p", "tcp"))
        if (netstat == null) return emptyList()
        val pids = parseListeningPids(netstat, port)
        if (pids.isEmpty()) return emptyList()
        val tasklist = runHost(listOf("tasklist", "/FO", "CSV", "/NH")) ?: return emptyList()
        val names = parseTaskListCsv(tasklist)
        return pids.mapNotNull { pid -> names[pid]?.let { Listener(pid, it) } }
    }

    /**
     * Lists long-running `adb` client processes: `ps` on POSIX hosts, CIM on Windows.
     * Short-lived commands from other tools finish in seconds, so only processes older than
     * [minElapsedSeconds] are reported. A missing tool yields an empty list.
     */
    suspend fun externalAdbClients(minElapsedSeconds: Long = EXTERNAL_CLIENT_MIN_ELAPSED_SECONDS): List<String> {
        val osName = System.getProperty("os.name").lowercase()
        if (osName.contains("win")) {
            val script = "Get-CimInstance Win32_Process -Filter \"Name='adb.exe'\" | " +
                "Select-Object ProcessId,CommandLine | ConvertTo-Csv -NoTypeInformation"
            val result = runHost(listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", script))
                ?: return emptyList()
            return parseAdbCommandLines(result)
        }
        val result = runHost(listOf("ps", "-eo", "pid,etimes,comm,args")) ?: return emptyList()
        return parseAdbProcessCommAndArgs(result)
            .filter { (elapsed, _) -> elapsed >= minElapsedSeconds }
            .map { (_, args) -> args }
    }

    private suspend fun runHost(command: List<String>): String? {
        val result = runCatching {
            AdbProcessRunner.run(command, AdbProcessRunner.Timeouts.WHERE_LOOKUP_SECONDS)
        }.getOrNull() ?: return null
        if (result.timedOut || result.exitCode != 0) return null
        return result.output
    }

    private fun csvCommandLine(line: String): String? {
        if (line.isEmpty()) return null
        if (!line.startsWith("\"")) return line
        val fields = line.split("\",\"").map { it.trim('"') }
        if (fields.size < 2) return null
        // Get-CimInstance selects ProcessId first, CommandLine second.
        val commandLine = fields[1].trim()
        return commandLine.takeIf { it.isNotEmpty() }
    }

    /** True when a command line is an adb command, tolerating quoted and unquoted paths. */
    fun isAdbCommandLine(commandLine: String): Boolean {
        val first = firstToken(commandLine) ?: return false
        return isAdb(fileName(first))
    }

    private fun firstToken(commandLine: String): String? {
        val trimmed = commandLine.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("\"")) {
            val end = trimmed.indexOf('"', 1)
            return if (end > 1) trimmed.substring(1, end) else trimmed
        }
        return trimmed.substringBefore(' ')
    }

    private fun fileName(path: String): String =
        path.trim('"', '\'').substringAfterLast('/').substringAfterLast('\\')

    /** True when [processName] is the adb binary. */
    fun isAdb(processName: String): Boolean {
        val name = fileName(processName).lowercase()
        return name == "adb" || name == "adb.exe"
    }

    /** Short display label for a process name, without the platform executable suffix. */
    fun displayName(processName: String): String {
        val name = fileName(processName)
        return if (name.lowercase().endsWith(".exe")) name.dropLast(4) else name
    }

    private val WHITESPACE = Regex("\\s+")
}
