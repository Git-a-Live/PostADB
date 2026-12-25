package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.DeviceView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Device tab presenter: built-in quick commands.
 */
class DevicePresenter(
    private val view: DeviceView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"
    }

    override val log = logger<DevicePresenter>()
    private var attached = false

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
    }

    override fun detach() {
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
    }

    private fun runQuickCommand(command: String) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely(
            "run device command",
            onError = {
                view.setQuickCommandStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) {
                when (val parsed = AdbCommandLine.parse(command)) {
                    is AdbCommandLine.Command.Shell -> adb.executeShell(device, parsed.command)
                    is AdbCommandLine.Command.RawAdb -> adb.runRawAdb(device, parsed.args)
                }
            }.trim()
            view.setQuickCommandStatus(quickCommandStatusMessage(output), output.ifEmpty { null })
        }
    }

    private fun quickCommandStatusMessage(output: String): String {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            val detail = output.removePrefix(ADB_ERROR_PREFIX).trim()
            return MyMessageBundle.message("adb.status.failed", detail)
        }
        return output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private fun rebootDevice() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("reboot device") {
            withContext(ioDispatcher) { adb.reboot(device) }
        }
    }
}
