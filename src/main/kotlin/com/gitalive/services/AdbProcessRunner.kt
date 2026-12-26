package com.gitalive.services

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

/**
 * Runs an external CLI process with a real wall-clock timeout.
 * Output is drained concurrently by a coroutine so large stdout/stderr cannot deadlock the child process.
 */
object AdbProcessRunner {

    object Timeouts {
        const val DEFAULT_COMMAND_SECONDS = 30L
        const val HOST_COMMAND_SECONDS = 15L
        const val DEVICE_POLL_SECONDS = 10L
        const val DEVICE_POLL_INTERVAL_MS = 3_000L
        const val WHERE_LOOKUP_SECONDS = 5L

        /** Transfers and installs can legitimately outlast short shell queries on large APKs. */
        const val INSTALL_SECONDS = 300L
        const val PUSH_SECONDS = 300L

        /** Monkey stress runs inject events over minutes before finishing. */
        const val MONKEY_SECONDS = 600L

        /** Bug reports collect system services and dumps on-device; allow several minutes. */
        const val BUGREPORT_SECONDS = 300L
    }

    private const val KILL_WAIT_TIMEOUT_MS = 2000L
    private const val READER_JOIN_TIMEOUT_MS = 2000L
    private const val READER_BUFFER_SIZE = 4096

    /** Maximum characters kept per command; further output is discarded and marked by a notice. */
    const val MAX_OUTPUT_CHARS = 1_048_576
    const val TRUNCATION_NOTICE = "[output truncated]"

    data class Result(
        val output: String,
        val timedOut: Boolean,
        val truncated: Boolean = false,
        val exitCode: Int? = null,
    ) {
        /**
         * Renders this result using the presenter-facing convention: timeouts and non-zero exits
         * become `ERROR: ...` so callers surface failures, otherwise the trimmed output is returned.
         */
        fun toAdbOutput(timeoutSeconds: Long): String {
            if (timedOut) return "ERROR: adb command timed out after ${timeoutSeconds}s"
            val text = output.trim()
            val code = exitCode
            if (code != null && code != 0) {
                return if (text.isEmpty()) {
                    "ERROR: adb exited with code $code"
                } else {
                    "ERROR: adb exited with code $code: $text"
                }
            }
            return text
        }
    }

    suspend fun run(command: List<String>, timeoutSeconds: Long): Result = run(
        command,
        timeoutSeconds,
        maxOutputChars = MAX_OUTPUT_CHARS,
    )

    /** Testable overload: [maxOutputChars] caps the retained characters per run. */
    internal suspend fun run(
        command: List<String>,
        timeoutSeconds: Long,
        maxOutputChars: Int,
    ): Result = coroutineScope {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val reader = async(Dispatchers.IO) { readOutput(process, maxOutputChars) }

        val finished = try {
            runInterruptible {
                process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            }
        } catch (e: CancellationException) {
            abort(process, reader)
            throw e
        } catch (e: InterruptedException) {
            abort(process, reader)
            throw e
        }
        val output = try {
            if (!finished) {
                destroyProcessTree(process)
                withTimeoutOrNull(KILL_WAIT_TIMEOUT_MS.milliseconds) {
                    runInterruptible { process.waitFor() }
                }
            }
            withTimeoutOrNull(READER_JOIN_TIMEOUT_MS.milliseconds) { reader.await() }
        } catch (e: CancellationException) {
            abort(process, reader)
            throw e
        } catch (e: InterruptedException) {
            abort(process, reader)
            throw e
        }
        if (output == null) {
            abort(process, reader)
        }
        val exitCode = if (finished) runCatching { process.exitValue() }.getOrNull() else null
        Result(output?.first.orEmpty(), !finished, output?.second ?: false, exitCode)
    }

    /**
     * Tears down a process whose output is no longer needed. The reader thread may be blocked in
     * `input.read` on a pipe that never receives EOF, so the stream is closed after the process is
     * killed to release it instead of letting the coroutineScope wait on the child job.
     */
    private fun abort(process: Process, reader: Deferred<Pair<String, Boolean>>) {
        destroyProcessTree(process)
        runCatching { process.inputStream.close() }
        reader.cancel()
    }

    /**
     * Kills the process and any descendants it spawned. Descendants inherit the output pipe
     * handles, so killing only the direct process can leave the reader thread blocked in
     * `read` until those children exit on their own.
     */
    private fun destroyProcessTree(process: Process) {
        val descendants = runCatching { process.descendants().toList() }.getOrDefault(emptyList())
        descendants.forEach { runCatching { it.destroyForcibly() } }
        process.destroyForcibly()
    }

    private fun readOutput(process: Process, maxOutputChars: Int): Pair<String, Boolean> {
        return try {
            process.inputStream.bufferedReader().use { input ->
                val buffer = CharArray(READER_BUFFER_SIZE)
                val result = StringBuilder()
                var truncated = false
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    val remaining = maxOutputChars - result.length
                    if (remaining > 0) {
                        val take = minOf(read, remaining)
                        result.appendRange(buffer, 0, take)
                        if (take < read) truncated = true
                    } else {
                        truncated = true
                    }
                }
                if (truncated) {
                    result.append('\n').append(TRUNCATION_NOTICE)
                }
                result.toString() to truncated
            }
        } catch (_: IOException) {
            "" to false
        }
    }}
