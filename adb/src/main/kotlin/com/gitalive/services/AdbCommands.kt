package com.gitalive.services

import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.model.DeviceInfo

/**
 * Device-targeted ADB operations used by presenters.
 */
interface AdbCommands {
    suspend fun executeShell(device: DeviceInfo, command: String): String

    /**
     * Executes a shell command with an operation-specific timeout. The default delegates to the
     * two-argument form so test doubles only need to implement the base method.
     */
    suspend fun executeShell(device: DeviceInfo, command: String, timeoutSeconds: Long): String =
        executeShell(device, command)

    suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String = ""): String
    suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String = ""): String
    suspend fun sendText(device: DeviceInfo, text: String, displayId: String = ""): String
    suspend fun startIntent(device: DeviceInfo, uri: String, action: String = DeeplinkCommandCodec.ACTION_VIEW): String
    suspend fun uninstallApp(device: DeviceInfo, packageName: String): String
    suspend fun reboot(device: DeviceInfo): String

    /** Powers the device off (`adb reboot -p`). */
    suspend fun shutdown(device: DeviceInfo): String = runRawAdb(device, listOf("reboot", "-p"))
    suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String> = emptyList()): String
    suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String> = emptyList()): String
    suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String): String
    suspend fun runRawAdb(device: DeviceInfo, args: List<String>): String

    /** Raw adb invocation with an explicit timeout; the default delegates to the two-argument form. */
    suspend fun runRawAdb(device: DeviceInfo, args: List<String>, timeoutSeconds: Long): String =
        runRawAdb(device, args)

    /**
     * Generates a bug report on the host at [localPath] from the device. Long-running; returns
     * the adb output or an `ERROR: ...` string.
     */
    suspend fun bugreport(device: DeviceInfo, localPath: String): String =
        runRawAdb(device, listOf("bugreport", localPath), 300L)
}