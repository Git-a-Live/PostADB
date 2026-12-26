package com.gitalive.services

import org.junit.Assert.assertEquals
import org.junit.Test

class AdbServiceTest {

    @Test
    fun rawAdbTimeoutsExtendInstallAndPushCommands() {
        assertEquals(
            AdbProcessRunner.Timeouts.INSTALL_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("install", "-r", "app.apk"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.INSTALL_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("install-multiple", "-r", "a.apk", "b.apk"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.PUSH_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("push", "local.txt", "/sdcard/local.txt"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.INSTALL_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("-s", "serial-1", "install", "-r", "app.apk"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.PUSH_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("-s", "serial-1", "-t", "1", "push", "a", "b"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS,
            AdbService.rawAdbTimeoutSeconds(listOf("shell", "ls"))
        )
        assertEquals(
            AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS,
            AdbService.rawAdbTimeoutSeconds(emptyList())
        )
    }
}
