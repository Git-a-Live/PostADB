package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.DeviceView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * Device tab presenter: quick commands, deeplink builder/history and shell execution.
 */
class DevicePresenter(
    private val view: DeviceView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    override val log = logger<DevicePresenter>()
    private var attached = false
    private var deeplinkJob: Job? = null
    private var shellJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onDeeplinkGo = { fields -> launchDeeplink(fields) }
        view.onDeeplinkCopy = { fields -> copyDeeplink(fields) }
        view.onDeeplinkHistory = { showDeeplinkHistory() }
        view.onShellRun = { command -> runShellCommand(command) }
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onDeeplinkGo = null
        view.onDeeplinkCopy = null
        view.onDeeplinkHistory = null
        view.onShellRun = null
    }

    private fun runQuickCommand(command: String) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("run device command") {
            withContext(ioDispatcher) { adb.executeShell(device, command) }
        }
    }

    private fun rebootDevice() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("reboot device") {
            withContext(ioDispatcher) { adb.reboot(device) }
        }
    }

    private fun launchDeeplink(fields: DeeplinkFields) {
        val uri = DeeplinkCommandCodec.buildUri(fields)
        if (uri.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            view.setDeeplinkStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        val action = fields.action.trim()
        val command = DeeplinkCommandCodec.buildCommand(fields)
        deeplinkJob?.cancel()
        settings.addDeeplinkHistory(command)
        view.setDeeplinkStatus(MyMessageBundle.message("adb.status.starting"), command)
        deeplinkJob = launchSafely(
            "launch deeplink",
            onError = {
                view.setDeeplinkStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) { adb.startIntent(device, uri, action) }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.started")
            val success = !output.contains("Error", ignoreCase = true) &&
                !output.contains("unable to resolve", ignoreCase = true)
            view.setDeeplinkStatus(
                if (success) summary else MyMessageBundle.message("adb.status.failed", summary),
                output
            )
        }
    }

    private fun copyDeeplink(fields: DeeplinkFields) {
        val command = DeeplinkCommandCodec.buildCommand(fields)
        if (command.isEmpty()) {
            view.setDeeplinkStatus(MyMessageBundle.message("adb.status.nothingToCopy"), null)
            return
        }
        view.copyToClipboard(command)
        view.setDeeplinkStatus(MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showDeeplinkHistory() {
        view.showHistoryDialog(settings.getDeeplinkHistory()) { command ->
            view.setDeeplinkFields(DeeplinkCommandCodec.parse(command))
        }
    }

    private fun runShellCommand(rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            view.setShellOutput(MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        shellJob?.cancel()
        val prompt = "$ $command\n"
        view.setShellOutput(prompt)
        shellJob = launchSafely(
            "run shell command",
            onError = {
                view.setShellOutput(prompt + MyMessageBundle.message("adb.status.shellError", it.message.orEmpty()))
            },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            view.setShellOutput(
                prompt + output.trim().ifEmpty { MyMessageBundle.message("adb.status.shellNoOutput") }
            )
        }
    }
}
