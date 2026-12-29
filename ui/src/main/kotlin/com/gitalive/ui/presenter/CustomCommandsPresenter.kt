package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.CustomCommandLine
import com.gitalive.model.CustomCommand
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.settings.AdbToolsSettings.CustomCommandSaveResult
import com.gitalive.ui.view.CustomCommandsView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Custom commands presenter: executes commands in the IDE terminal and
 * persists saved custom commands through [AdbToolsSettings].
 */
class CustomCommandsPresenter(
    private val view: CustomCommandsView,
    private val settings: AdbToolsSettings,
    private val terminal: TerminalLauncher,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    override val log = logger<CustomCommandsPresenter>()
    private var attached = false

    companion object {
        private const val ADB_HELP_COMMAND = "adb help"
    }

    fun attach() {
        if (attached) return
        attached = true
        view.onExecuteInput = { remark, command -> executeCommand(remark, command) }
        view.onSaveInput = { remark, command -> saveCommand(remark, command) }
        view.onOpenAdbHelp = { openAdbHelp() }
        view.onExecuteItem = { command -> executeCommand(command.remark, command.command) }
        view.onDeleteItem = { command -> deleteCommand(command) }
        view.onDeleteItems = { commands -> deleteCommands(commands) }
        view.showCommands(settings.getCustomCommands())
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onExecuteInput = null
        view.onSaveInput = null
        view.onOpenAdbHelp = null
        view.onExecuteItem = null
        view.onDeleteItem = null
        view.onDeleteItems = null
    }

    private fun executeCommand(remark: String, rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) {
            view.showNotice(MyMessageBundle.message("adb.custom.emptyCommand"))
            return
        }
        launchSafely(
            "execute custom command",
            onError = { view.showNotice(MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val adbPath = withContext(ioDispatcher) { terminal.resolveAdbPath() }?.takeIf { it.isNotBlank() } ?: "adb"
            val terminalCommand = CustomCommandLine.toTerminalCommand(command, adbPath)
            terminal.executeInNewTab(CustomCommandLine.terminalTitle(remark, command), terminalCommand)
        }
    }

    private fun openAdbHelp() {
        launchSafely(
            "open adb help",
            onError = { view.showNotice(MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val adbPath = withContext(ioDispatcher) { terminal.resolveAdbPath() }?.takeIf { it.isNotBlank() } ?: "adb"
            val terminalCommand = CustomCommandLine.toTerminalCommand(ADB_HELP_COMMAND, adbPath)
            terminal.executeInNewTab(CustomCommandLine.terminalTitle("", ADB_HELP_COMMAND), terminalCommand)
        }
    }

    private fun saveCommand(remark: String, rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) {
            view.showNotice(MyMessageBundle.message("adb.custom.emptyCommand"))
            return
        }
        when (settings.saveCustomCommand(remark, command)) {
            CustomCommandSaveResult.SAVED -> {
                view.clearInputs()
                view.showCommands(settings.getCustomCommands())
                view.setStatus(MyMessageBundle.message("adb.custom.statusSaved"))
            }
            CustomCommandSaveResult.DUPLICATE ->
                view.showNotice(MyMessageBundle.message("adb.custom.duplicate"))
            CustomCommandSaveResult.LIMIT_REACHED ->
                view.showNotice(
                    MyMessageBundle.message("adb.custom.limitReached", AdbToolsSettings.MAX_CUSTOM_COMMANDS)
                )
        }
    }

    private fun deleteCommand(target: CustomCommand) {
        val message = MyMessageBundle.message(
            "adb.custom.deleteConfirm",
            CustomCommandLine.displayCommand(target.command)
        )
        if (!view.confirm(MyMessageBundle.message("adb.custom.confirmTitle"), message)) return
        settings.deleteCustomCommands(listOf(target.command))
        view.showCommands(settings.getCustomCommands())
    }

    private fun deleteCommands(targets: List<CustomCommand>) {
        if (targets.isEmpty()) return
        val message = MyMessageBundle.message("adb.custom.batchDeleteConfirm", targets.size)
        if (!view.confirm(MyMessageBundle.message("adb.custom.confirmTitle"), message)) return
        settings.deleteCustomCommands(targets.map { it.command })
        view.showCommands(settings.getCustomCommands())
    }
}
