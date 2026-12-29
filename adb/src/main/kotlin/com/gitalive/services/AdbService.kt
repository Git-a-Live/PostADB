package com.gitalive.services

import com.gitalive.domain.InputTextEscaper
import com.gitalive.model.DeviceInfo
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.CancellationException

/**
 * Executes ADB commands via process invocation for maximum compatibility.
 * Uses device serial number to target the correct device.
 */
@Service(Service.Level.PROJECT)
class AdbService(private val project: Project) : AdbCommands {

    companion object {
        private val LOG = logger<AdbService>()

        /**
         * Long-running raw adb commands need a larger timeout than short queries. Global options
         * such as `-s <serial>` may precede the command, so the first non-option token is used.
         */
        internal fun rawAdbTimeoutSeconds(args: List<String>): Long {
            return when (rawAdbCommand(args)) {
                "install", "install-multiple" -> AdbProcessRunner.Timeouts.INSTALL_SECONDS
                "push" -> AdbProcessRunner.Timeouts.PUSH_SECONDS
                else -> AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS
            }
        }

        private fun rawAdbCommand(args: List<String>): String? {
            var index = 0
            while (index < args.size) {
                val arg = args[index]
                when {
                    arg in OPTIONS_WITH_VALUE -> index += 2
                    arg.startsWith("-") -> index++
                    else -> return arg
                }
            }
            return null
        }

        private val OPTIONS_WITH_VALUE = setOf("-s", "-t", "-H", "-P", "-L")
    }

    override suspend fun executeShell(device: DeviceInfo, command: String): String =
        executeShell(device, command, AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS)

    override suspend fun executeShell(
        device: DeviceInfo,
        command: String,
        timeoutSeconds: Long
    ): String = runAdb(device.serial, timeoutSeconds, "shell", command)

    override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String =
        executeShell(device, "input ${displayPrefix(displayId)}keyevent $key")

    override suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String): String =
        executeShell(device, "input ${displayPrefix(displayId)}keycombination $keys")

    override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String {
        val escaped = InputTextEscaper.escape(text)
        return executeShell(device, "input ${displayPrefix(displayId)}text \"$escaped\"")
    }

    /** `input [-d DISPLAY_ID] <command>` places the display option before the subcommand. */
    private fun displayPrefix(displayId: String): String =
        displayId.trim().takeIf { it.isNotEmpty() }?.let { "-d $it " }.orEmpty()

    override suspend fun startIntent(device: DeviceInfo, uri: String, action: String): String {
        val actionPart = if (action.isBlank()) "" else "-a $action "
        return executeShell(device, "am start ${actionPart}-d \"$uri\"")
    }

    override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String =
        runAdb(device.serial, "uninstall", packageName)
    override suspend fun reboot(device: DeviceInfo): String = runAdb(device.serial, "reboot")

    override suspend fun shutdown(device: DeviceInfo): String = runAdb(device.serial, "reboot", "-p")

    override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>): String =
        runAdb(device.serial, AdbProcessRunner.Timeouts.INSTALL_SECONDS, "install", *args.toTypedArray(), apkPath)

    override suspend fun installMultipleApks(
        device: DeviceInfo,
        apkPaths: List<String>,
        args: List<String>
    ): String = runAdb(
        device.serial,
        AdbProcessRunner.Timeouts.INSTALL_SECONDS,
        "install-multiple",
        *args.toTypedArray(),
        *apkPaths.toTypedArray()
    )

    override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String): String =
        runAdb(device.serial, AdbProcessRunner.Timeouts.PUSH_SECONDS, "push", localPath, remotePath)

    override suspend fun bugreport(device: DeviceInfo, localPath: String): String =
        runAdb(device.serial, AdbProcessRunner.Timeouts.BUGREPORT_SECONDS, "bugreport", localPath)

    override suspend fun runRawAdb(device: DeviceInfo, args: List<String>): String =
        runRawAdb(device, args, rawAdbTimeoutSeconds(args))

    override suspend fun runRawAdb(
        device: DeviceInfo,
        args: List<String>,
        timeoutSeconds: Long
    ): String =
        if (args.firstOrNull() == "-s") runAdbArgs(timeoutSeconds, *args.toTypedArray())
        else runAdb(device.serial, timeoutSeconds, *args.toTypedArray())

    private suspend fun runAdb(serial: String, vararg args: String): String =
        runAdbArgs(AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS, "-s", serial, *args)

    private suspend fun runAdb(
        serial: String,
        timeoutSeconds: Long,
        vararg args: String
    ): String = runAdbArgs(timeoutSeconds, "-s", serial, *args)

    private suspend fun runAdbArgs(vararg args: String): String =
        runAdbArgs(AdbProcessRunner.Timeouts.DEFAULT_COMMAND_SECONDS, *args)

    private suspend fun runAdbArgs(timeoutSeconds: Long, vararg args: String): String {
        return try {
            val adbPath = AndroidSdkLocator.cachedAdbPath(project.basePath) ?: return "ERROR: adb not found"
            val adbSection = AdbCriticalSection.getInstance(project)
            val result = adbSection.withAdb {
                AdbProcessRunner.run(
                    listOf(adbPath) + args.toList(),
                    timeoutSeconds
                )
            }
            val output = result.toAdbOutput(timeoutSeconds)
            val monitor = AdbResourceConflictMonitor.getInstance(project)
            if (output.startsWith("ERROR:")) {
                monitor.requestProbe("$adbPath\n${result.output}")
            } else if (monitor.current != null) {
                monitor.requestProbe("")
            }
            output
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LOG.warn("ADB failed: ${args.joinToString(" ")}", t)
            "ERROR: ${t.message}"
        }
    }
}
