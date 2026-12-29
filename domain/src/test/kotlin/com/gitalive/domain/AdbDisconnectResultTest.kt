package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AdbDisconnectResultTest {

    @Test
    fun parsesDisconnectedDevice() {
        assertEquals(
            AdbDisconnectResult.Disconnected("192.168.1.100:5555"),
            AdbDisconnectResult.parse("disconnected 192.168.1.100:5555")
        )
    }

    @Test
    fun parsesDisconnectedEverything() {
        assertEquals(
            AdbDisconnectResult.Disconnected("everything"),
            AdbDisconnectResult.parse("disconnected everything")
        )
    }

    @Test
    fun parsesFailureReasonFromRunnerError() {
        val output = "ERROR: adb exited with code 1: error: no such device '192.168.1.100:5555'\n"
        assertEquals(
            AdbDisconnectResult.Failed("error: no such device '192.168.1.100:5555'"),
            AdbDisconnectResult.parse(output)
        )
    }

    @Test
    fun emptyOutputIsFailedWithoutReason() {
        assertEquals(AdbDisconnectResult.Failed(""), AdbDisconnectResult.parse(" \n"))
    }
}
