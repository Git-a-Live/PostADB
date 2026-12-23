package com.gitalive.services

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.TimeUnit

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
    }

    private const val KILL_WAIT_TIMEOUT_MS = 2000L
    private const val READER_JOIN_TIMEOUT_MS = 2000L
    private const val READER_BUFFER_SIZE = 4096

    data class Result(val output: String, val timedOut: Boolean)

    suspend fun run(command: List<String>, timeoutSeconds: Long): Result = coroutineScope {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val reader = async(Dispatchers.IO) { readOutput(process) }

        val finished = try {
            runInterruptible {
                process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            }
        } catch (e: CancellationException) {
            process.destroyForcibly()
            reader.cancel()
            throw e
        } catch (e: InterruptedException) {
            process.destroyForcibly()
            reader.cancel()
            throw e
        }
        if (!finished) {
            process.destroyForcibly()
            withTimeoutOrNull(KILL_WAIT_TIMEOUT_MS) {
                runInterruptible { process.waitFor() }
            }
        }
        val output = withTimeoutOrNull(READER_JOIN_TIMEOUT_MS) { reader.await() }
        if (output == null) {
            reader.cancel()
        }
        Result(output.orEmpty(), !finished)
    }

    private fun readOutput(process: Process): String {
        return try {
            process.inputStream.bufferedReader().use { input ->
                val buffer = CharArray(READER_BUFFER_SIZE)
                val result = StringBuilder()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    result.append(buffer, 0, read)
                }
                result.toString()
            }
        } catch (_: IOException) {
            ""
        }
    }
}
