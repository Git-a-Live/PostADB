package com.gitalive.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbProcessRunnerTest {

    private val isWindows: Boolean =
        System.getProperty("os.name").lowercase().contains("win")

    @Test
    fun runCapturesNormalOutput() = runBlocking {
        val command = if (isWindows) listOf("cmd", "/c", "echo", "hello")
        else listOf("sh", "-c", "echo hello")
        val result = AdbProcessRunner.run(command, 10L)
        assertFalse(result.timedOut)
        assertFalse(result.truncated)
        assertTrue(result.output.trim().endsWith("hello"))
    }

    @Test
    fun runTruncatesLargeOutputAndFlagsIt() = runBlocking {
        val command = if (isWindows) {
            listOf("cmd", "/c", "for /l %i in (1,1,4000) do @<nul set /p \"=1234567890\"")
        } else {
            listOf("sh", "-c", "yes 1234567890 | head -c 40000")
        }
        val result = AdbProcessRunner.run(command, 20L, maxOutputChars = 100)
        assertFalse(result.timedOut)
        assertTrue(result.truncated)
        assertTrue(result.output.endsWith(AdbProcessRunner.TRUNCATION_NOTICE))
        assertTrue(result.output.length <= 100 + 1 + AdbProcessRunner.TRUNCATION_NOTICE.length)
    }

    @Test
    fun runReportsTimeout() = runBlocking {
        val command = if (isWindows) listOf("cmd", "/c", "ping -n 10 127.0.0.1 > nul")
        else listOf("sh", "-c", "sleep 10")
        val result = AdbProcessRunner.run(command, 1L)
        assertTrue(result.timedOut)
    }

    @Test
    fun cancellingRunAbortsTheProcessWithoutHanging() = runBlocking {
        val command = if (isWindows) listOf("cmd", "/c", "ping -n 30 127.0.0.1 > nul")
        else listOf("sh", "-c", "sleep 30")
        val job = async(Dispatchers.Default) { AdbProcessRunner.run(command, 60L) }
        delay(500)
        withTimeout(10_000) {
            job.cancel()
            job.join()
        }
        assertTrue(job.isCancelled)
    }
}
