package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomCommandLineTest {

    @Test
    fun adbCommandsStayUnchangedAndShellCommandsGetPrefix() {
        assertEquals("adb devices -l", CustomCommandLine.toTerminalCommand("  adb devices -l  "))
        assertEquals("ADB shell ls", CustomCommandLine.toTerminalCommand("ADB shell ls"))
        assertEquals("adb shell pm list packages", CustomCommandLine.toTerminalCommand("pm list packages"))
        assertEquals(
            "adb shell input swipe 100 200 300 400 300",
            CustomCommandLine.toTerminalCommand("input swipe 100 200 300 400 300")
        )
        assertEquals("", CustomCommandLine.toTerminalCommand("   "))
    }

    @Test
    fun resolvedAdbExecutableReplacesLeadingTokenAndQuotesSpaces() {
        val adbPath = "C:\\Android SDK\\platform-tools\\adb.exe"
        assertEquals(
            "\"C:\\Android SDK\\platform-tools\\adb.exe\" devices -l",
            CustomCommandLine.toTerminalCommand("adb devices -l", adbPath)
        )
        assertEquals(
            "\"C:\\Android SDK\\platform-tools\\adb.exe\" shell pm list packages",
            CustomCommandLine.toTerminalCommand("pm list packages", adbPath)
        )
    }

    @Test
    fun displayTextsTruncateOverflowingContentWithEllipsis() {
        val longCommand = "adb shell " + "a".repeat(80)
        val commandPreview = CustomCommandLine.displayCommand(longCommand)
        assertTrue(commandPreview.endsWith("\u2026"))
        assertTrue(commandPreview.length < longCommand.length)

        assertEquals("pm list packages", CustomCommandLine.remarkText("   ", "pm list packages"))
        assertEquals("wifi toggle", CustomCommandLine.remarkText(" wifi toggle ", "adb shell svc wifi enable"))
        val longRemark = "r".repeat(60)
        assertTrue(CustomCommandLine.shorten(longRemark, 40).endsWith("\u2026"))

        val multiline = "pm list packages\n| grep tencent"
        assertEquals("pm list packages | grep tencent", CustomCommandLine.displayCommand(multiline))
    }

    @Test
    fun terminalTitleFallsBackToCommandWhenRemarkIsBlank() {
        assertEquals("show devices", CustomCommandLine.terminalTitle(" show devices ", "adb devices"))
        assertEquals("adb devices", CustomCommandLine.terminalTitle(" ", "  adb devices  "))
        val longCommand = "adb shell " + "b".repeat(60)
        assertEquals(40, CustomCommandLine.terminalTitle("", longCommand).length)
    }
}
