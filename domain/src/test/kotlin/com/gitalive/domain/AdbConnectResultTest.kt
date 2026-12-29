package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AdbConnectResultTest {

    @Test
    fun parsesConnectedOutput() {
        assertEquals(
            AdbConnectResult.Connected("192.168.1.100:5555"),
            AdbConnectResult.parse("connected to 192.168.1.100:5555")
        )
    }

    @Test
    fun parsesAlreadyConnectedOutput() {
        assertEquals(
            AdbConnectResult.Connected("192.168.1.100:5555"),
            AdbConnectResult.parse("already connected to 192.168.1.100:5555")
        )
    }

    @Test
    fun parsesSuccessAfterDaemonStartupLines() {
        val output = "* daemon not running; starting now at tcp:5037\n" +
            "* daemon started successfully\n" +
            "connected to 192.168.1.100:5555"
        assertEquals(
            AdbConnectResult.Connected("192.168.1.100:5555"),
            AdbConnectResult.parse(output)
        )
    }

    @Test
    fun parsesFailureReasonFromLastLine() {
        val output = "* daemon not running; starting now at tcp:5037\n" +
            "* daemon started successfully\n" +
            "cannot connect to 192.168.1.100:5555: Connection refused"
        assertEquals(
            AdbConnectResult.Failed("cannot connect to 192.168.1.100:5555: Connection refused"),
            AdbConnectResult.parse(output)
        )
    }

    @Test
    fun stripsRunnerErrorPrefix() {
        assertEquals(
            AdbConnectResult.Failed("adb command timed out after 15s"),
            AdbConnectResult.parse("ERROR: adb command timed out after 15s")
        )
    }

    @Test
    fun emptyOutputIsFailedWithoutReason() {
        assertEquals(AdbConnectResult.Failed(""), AdbConnectResult.parse("  \n "))
    }
}
