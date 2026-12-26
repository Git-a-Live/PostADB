package com.gitalive.services

import org.junit.Assert.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Properties

class AndroidSdkLocatorTest {

    @Test
    fun resolvesSdkAndAdbFromLocalProperties() {
        val projectDir = Files.createTempDirectory("adb-tools-project").toFile()
        val sdkDir = File(projectDir, "sdk").apply { mkdirs() }
        val platformTools = File(sdkDir, "platform-tools").apply { mkdirs() }
        val adbExe = File(platformTools, "adb.exe").apply { writeText("") }
        val adb = File(platformTools, "adb").apply { writeText("") }
        val properties = Properties().apply { setProperty("sdk.dir", sdkDir.absolutePath) }
        File(projectDir, "local.properties").outputStream().use { properties.store(it, null) }

        try {
            assertEquals(sdkDir.absolutePath, AndroidSdkLocator.sdkHome(projectDir.absolutePath)?.absolutePath)
            val resolvedAdb = runBlocking { AndroidSdkLocator.adbPath(projectDir.absolutePath, emptyMap()) }
            assertTrue(resolvedAdb == adbExe.absolutePath || resolvedAdb == adb.absolutePath)
        } finally {
            projectDir.deleteRecursively()
        }
    }

    @Test
    fun cachedAdbPathReturnsResolvedExecutableFromLocalProperties() = runBlocking {
        val projectDir = Files.createTempDirectory("adb-tools-project").toFile()
        val sdkDir = File(projectDir, "sdk").apply { mkdirs() }
        val platformTools = File(sdkDir, "platform-tools").apply { mkdirs() }
        val adbExe = File(platformTools, "adb.exe").apply { writeText("") }
        val adb = File(platformTools, "adb").apply { writeText("") }
        val properties = Properties().apply { setProperty("sdk.dir", sdkDir.absolutePath) }
        File(projectDir, "local.properties").outputStream().use { properties.store(it, null) }

        try {
            val first = AndroidSdkLocator.cachedAdbPath(projectDir.absolutePath)
            val second = AndroidSdkLocator.cachedAdbPath(projectDir.absolutePath)
            assertTrue(first == adbExe.absolutePath || first == adb.absolutePath)
            assertEquals(first, second)
        } finally {
            projectDir.deleteRecursively()
        }
    }

    @Test
    fun findsHighestInstalledAndroidJar() {
        val projectDir = Files.createTempDirectory("adb-tools-project").toFile()
        val sdkDir = File(projectDir, "sdk").apply { mkdirs() }
        val platforms = File(sdkDir, "platforms").apply { mkdirs() }
        val api33 = File(platforms, "android-33").apply { mkdirs() }
        val api34 = File(platforms, "android-34").apply { mkdirs() }
        val api37 = File(platforms, "android-37.0").apply { mkdirs() }
        val jar33 = File(api33, "android.jar").apply { writeText("") }
        val jar34 = File(api34, "android.jar").apply { writeText("") }
        val jar37 = File(api37, "android.jar").apply { writeText("") }

        try {
            val env = mapOf("ANDROID_HOME" to sdkDir.absolutePath)
            assertEquals(jar37.absolutePath, AndroidSdkLocator.findLatestAndroidJar(null, env)?.absolutePath)
            jar37.delete()
            assertEquals(jar34.absolutePath, AndroidSdkLocator.findLatestAndroidJar(null, env)?.absolutePath)
            jar34.delete()
            assertEquals(jar33.absolutePath, AndroidSdkLocator.findLatestAndroidJar(null, env)?.absolutePath)
        } finally {
            projectDir.deleteRecursively()
        }
    }
}
