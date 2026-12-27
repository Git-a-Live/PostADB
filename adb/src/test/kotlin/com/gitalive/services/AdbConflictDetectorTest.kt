package com.gitalive.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbConflictDetectorTest {

    private val foreign = AdbConflictDetector.Listener(5456, "360MobileLink.exe")
    private val adbListener = AdbConflictDetector.Listener(28244, "adb.exe")

    @Test
    fun bindFailureWithForeignListenerIsPortHijacked() {
        val output = "error: could not install *smartsocket* listener: cannot bind to 127.0.0.1:5037: " +
            "通常每个套接字地址(协议/网络地址/端口)只允许使用一次。 (10048)\n" +
            "could not read ok from ADB Server\n* failed to start daemon\nerror: cannot connect to daemon"
        val evidence = AdbConflictDetector.detect(output, listOf(foreign))
        assertEquals(AdbConflictDetector.Kind.PORT_HIJACKED, evidence?.kind)
        assertEquals("360MobileLink.exe", evidence?.processName)
        assertEquals(5456, evidence?.pid)
    }

    @Test
    fun bindFailureWithoutForeignListenerIsDaemonStartFailure() {
        val output = "error: could not install *smartsocket* listener: cannot bind to 0.0.0.0:5037: " +
            "通常每个套接字地址(协议/网络地址/端口)只允许使用一次。 (10048)\n* failed to start daemon"
        val evidence = AdbConflictDetector.detect(output, listOf(adbListener))
        assertEquals(AdbConflictDetector.Kind.DAEMON_START_FAILED, evidence?.kind)
        assertNull(evidence?.pid)
    }

    @Test
    fun serverVersionMismatchIsDetected() {
        val output = "adb server version (41) doesn't match this client (39); killing...\n" +
            "* daemon not running; starting now at tcp:5037\n* daemon started successfully"
        val evidence = AdbConflictDetector.detect(output, emptyList())
        assertEquals(AdbConflictDetector.Kind.SERVER_VERSION_MISMATCH, evidence?.kind)
    }

    @Test
    fun cannotConnectToDaemonIsDaemonFailure() {
        val evidence = AdbConflictDetector.detect("cannot connect to daemon at tcp:5037: Connection refused", emptyList())
        assertEquals(AdbConflictDetector.Kind.DAEMON_START_FAILED, evidence?.kind)
    }

    @Test
    fun unrelatedOutputIsNotEvidence() {
        assertNull(AdbConflictDetector.detect("List of devices attached\nserial device model:Pixel", emptyList()))
    }

    @Test
    fun parsesListeningPidFromNetstat() {
        val output = """
              TCP    127.0.0.1:5037         0.0.0.0:0              LISTENING       28244
              TCP    127.0.0.1:5037         127.0.0.1:6510         TIME_WAIT       0
              TCP    0.0.0.0:5037           0.0.0.0:0              LISTENING       5456
              TCP    127.0.0.1:5123         0.0.0.0:0              LISTENING       9999
              TCP    127.0.0.1:50371        0.0.0.0:0              LISTENING       8888
        """.trimIndent()
        assertEquals(listOf(28244, 5456), AdbConflictDetector.parseListeningPids(output))
    }

    @Test
    fun parsesTaskListCsv() {
        val output = "\"adb.exe\",\"28244\",\"Console\",\"6\",\"11,252 K\"\n" +
            "\"Notepad.exe\",\"1234\",\"Console\",\"1\",\"5,000 K\""
        val names = AdbConflictDetector.parseTaskListCsv(output)
        assertEquals("adb.exe", names[28244])
        assertEquals("Notepad.exe", names[1234])
    }

    @Test
    fun parsesAdbCommandLinesFromCimCsv() {
        val output = "\"ProcessId\",\"CommandLine\"\n" +
            "\"28244\",\"adb -L tcp:5037 fork-server server --reply-fd 560\"\n" +
            "\"9999\",\"adb -s emulator-5554 logcat\"\n" +
            "\"7777\",\"notepad.exe\""
        assertEquals(
            listOf("adb -L tcp:5037 fork-server server --reply-fd 560", "adb -s emulator-5554 logcat"),
            AdbConflictDetector.parseAdbCommandLines(output)
        )
    }

    @Test
    fun parsesAdbProcessesFromPs() {
        val output = """
              PID ETIMES COMMAND         COMMAND
            28244  1200 adb             /usr/local/bin/adb -s emulator-5554 logcat
             1398    12 adb             adb devices
             1399    90 ssh             ssh user@host
        """.trimIndent()
        val parsed = AdbConflictDetector.parseAdbProcessCommAndArgs(output)
        assertEquals(2, parsed.size)
        assertEquals(1200L to "/usr/local/bin/adb -s emulator-5554 logcat", parsed[0])
        assertEquals(12L to "adb devices", parsed[1])
    }

    @Test
    fun recognizesAdbBinaryNames() {
        assertTrue(AdbConflictDetector.isAdb("adb"))
        assertTrue(AdbConflictDetector.isAdb("ADB.EXE"))
        assertTrue(AdbConflictDetector.isAdb("C:\\Android\\sdk\\platform-tools\\adb.exe"))
        assertFalse(AdbConflictDetector.isAdb("360MobileLink.exe"))
        assertFalse(AdbConflictDetector.isAdb("adbd"))
        assertEquals("360MobileLink", AdbConflictDetector.displayName("360MobileLink.exe"))
    }
}
