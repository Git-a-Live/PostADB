package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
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
 * Device tab presenter: built-in quick commands plus the merged shell console
 * that executes shell or full adb commands, with persisted history and saved commands.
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
    private var commandJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onCommandRun = { command -> runCommand(command) }
        view.onCommandSave = { command -> saveCommand(command) }
        view.onCommandDelete = { command -> deleteCommand(command) }
        view.onCommandHistory = { showHistory() }
        view.onCommandCompletionQuery = { query -> queryCommands(query) }
        view.setCustomCommands(settings.getCustomCommands())
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onCommandRun = null
        view.onCommandSave = null
        view.onCommandDelete = null
        view.onCommandHistory = null
        view.onCommandCompletionQuery = null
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

    private fun runCommand(rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            view.setOutput(MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        settings.addCustomCommandHistory(command)
        commandJob?.cancel()
        val prompt = "$ $command\n"
        view.setOutput(prompt)
        commandJob = launchSafely(
            "run command",
            onError = {
                view.setOutput(prompt + MyMessageBundle.message("adb.status.shellError", it.message.orEmpty()))
            },
        ) {
            val output = withContext(ioDispatcher) {
                when (val parsed = AdbCommandLine.parse(command)) {
                    is AdbCommandLine.Command.Shell -> adb.executeShell(device, parsed.command)
                    is AdbCommandLine.Command.RawAdb -> adb.runRawAdb(device, parsed.args)
                }
            }
            view.setOutput(
                prompt + output.trim().ifEmpty { MyMessageBundle.message("adb.status.shellNoOutput") }
            )
        }
    }

    private fun saveCommand(rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return
        settings.addCustomCommand(command)
        view.setCustomCommands(settings.getCustomCommands())
        view.setCommandStatus(MyMessageBundle.message("adb.device.customSaved", command))
    }

    private fun deleteCommand(command: String) {
        settings.removeCustomCommand(command)
        view.setCustomCommands(settings.getCustomCommands())
    }

    private fun showHistory() {
        view.showHistoryDialog(settings.getCustomCommandHistory()) { command ->
            view.setCommandInput(command)
        }
    }

    private fun queryCommands(query: String): List<String> =
        (settings.getCustomCommandHistory() + settings.getCustomCommands())
            .distinct()
            .filter { query.isBlank() || it.contains(query, ignoreCase = true) }
            .take(AdbToolsSettings.MAX_CUSTOM_COMMAND_HISTORY)
}
