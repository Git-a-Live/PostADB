package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbProcessRunner
import com.gitalive.services.DeviceRegistry
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.RemoteView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * Remote control presenter: deeplink builder/history, Monkey stress-test builder/history,
 * and the custom command console (shell execution, saved commands, history and completion).
 */
class RemoteControlPresenter(
    private val view: RemoteView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    override val log = logger<RemoteControlPresenter>()
    private var attached = false
    private var deeplinkJob: Job? = null
    private var monkeyJob: Job? = null
    private var commandJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onDeeplinkGo = { fields -> launchDeeplink(fields) }
        view.onDeeplinkCopy = { fields -> copyDeeplink(fields) }
        view.onDeeplinkHistory = { showDeeplinkHistory() }
        view.onMonkeyRun = { fields -> runMonkey(fields) }
        view.onMonkeyStop = { stopMonkey() }
        view.onMonkeyCopy = { fields -> copyMonkey(fields) }
        view.onMonkeyHistory = { showMonkeyHistory() }
        view.onCommandRun = { command -> runCommand(command) }
        view.onCommandSave = { command -> saveCommand(command) }
        view.onCommandDelete = { command -> deleteCommand(command) }
        view.onCommandHistory = { showCommandHistory() }
        view.onCommandCompletionQuery = { query -> queryCommands(query) }
        view.setMonkeyDefaultFlags(settings.monkeyDefaultIgnoreCrashes, settings.monkeyDefaultIgnoreTimeouts)
        view.setCustomCommands(settings.getCustomCommands())
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onDeeplinkGo = null
        view.onDeeplinkCopy = null
        view.onDeeplinkHistory = null
        view.onMonkeyRun = null
        view.onMonkeyStop = null
        view.onMonkeyCopy = null
        view.onMonkeyHistory = null
        view.onCommandRun = null
        view.onCommandSave = null
        view.onCommandDelete = null
        view.onCommandHistory = null
        view.onCommandCompletionQuery = null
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

    private fun runMonkey(fields: MonkeyFields) {
        if (MonkeyCommandCodec.isEmpty(fields)) {
            view.setMonkeyStatus(MyMessageBundle.message("adb.monkey.nothingToRun"), null)
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            view.setMonkeyStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        settings.addMonkeyHistory(command)
        monkeyJob?.cancel()
        view.setMonkeyStatus(MyMessageBundle.message("adb.monkey.running"), command)
        monkeyJob = launchSafely(
            "run monkey",
            onError = {
                view.setMonkeyStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, command, AdbProcessRunner.Timeouts.MONKEY_SECONDS)
            }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.noOutput")
            val failed = MonkeyCommandCodec.isFailedOutput(output)
            view.setMonkeyStatus(
                if (failed) MyMessageBundle.message("adb.status.failed", summary)
                else MyMessageBundle.message("adb.monkey.finished"),
                output
            )
        }
    }

    private fun stopMonkey() {
        val device = devices.getCurrentDevice() ?: run {
            view.setMonkeyStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        monkeyJob?.cancel()
        launchSafely(
            "stop monkey",
            onError = {
                view.setMonkeyStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, MonkeyCommandCodec.STOP_COMMAND) }
            view.setMonkeyStatus(MyMessageBundle.message("adb.monkey.stopped"), output)
        }
    }

    private fun copyMonkey(fields: MonkeyFields) {
        if (MonkeyCommandCodec.isEmpty(fields)) {
            view.setMonkeyStatus(MyMessageBundle.message("adb.status.nothingToCopy"), null)
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        view.copyToClipboard(command)
        view.setMonkeyStatus(MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showMonkeyHistory() {
        view.showMonkeyHistory(settings.getMonkeyHistory()) { command ->
            view.setMonkeyFields(MonkeyCommandCodec.parse(command))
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

    private fun showCommandHistory() {
        view.showCommandHistory(settings.getCustomCommandHistory()) { command ->
            view.setCommandInput(command)
        }
    }

    private fun queryCommands(query: String): List<String> =
        (settings.getCustomCommandHistory() + settings.getCustomCommands())
            .distinct()
            .filter { query.isBlank() || it.contains(query, ignoreCase = true) }
            .take(AdbToolsSettings.MAX_CUSTOM_COMMAND_HISTORY)
}
