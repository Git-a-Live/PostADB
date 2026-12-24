package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbCommandLineTest {

    @Test
    fun plainInputRunsInsideAdbShell() {
        val parsed = AdbCommandLine.parse("  dumpsys battery  ")
        assertTrue(parsed is AdbCommandLine.Command.Shell)
        assertEquals("dumpsys battery", (parsed as AdbCommandLine.Command.Shell).command)
    }

    @Test
    fun adbPrefixedInputIsParsedAsRawAdbInvocation() {
        val parsed = AdbCommandLine.parse("adb install -r \"/tmp/app x.apk\"")
        assertTrue(parsed is AdbCommandLine.Command.RawAdb)
        assertEquals(
            listOf("install", "-r", "/tmp/app x.apk"),
            (parsed as AdbCommandLine.Command.RawAdb).args
        )
        val shell = AdbCommandLine.parse("ADB shell am broadcast -a com.example.ACTION")
        assertEquals(
            listOf("shell", "am", "broadcast", "-a", "com.example.ACTION"),
            (shell as AdbCommandLine.Command.RawAdb).args
        )
    }

    @Test
    fun tokenizerHonorsQuotesAndEscapes() {
        assertEquals(listOf("adb", "shell", "echo", "hello world"), AdbCommandLine.tokenize("adb shell echo 'hello world'"))
        assertEquals(listOf("a", "b c", "d"), AdbCommandLine.tokenize("a \"b c\" d"))
        assertEquals(listOf("a", "b c"), AdbCommandLine.tokenize("a b\\ c"))
        assertEquals(emptyList<String>(), AdbCommandLine.tokenize("   "))
        assertEquals(
            AdbCommandLine.Command.Shell("adb"),
            AdbCommandLine.parse("adb")
        )
    }
}
