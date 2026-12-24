package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.DeviceDirectoryListingParser
import com.gitalive.domain.DeviceFileTransfer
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
import java.io.File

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
    private var pushJob: Job? = null
    private val directoryListingJobs = mutableListOf<Job>()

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
        view.onPushFile = { localPath, remoteDir -> pushFile(localPath, remoteDir) }
        view.onListDirectories = { path, onResult -> listDirectories(path, onResult) }
        view.onCancelDirectoryListings = { cancelDirectoryListings() }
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
        view.onPushFile = null
        view.onListDirectories = null
        view.onCancelDirectoryListings = null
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

    private fun pushFile(rawLocalPath: String, rawRemoteDir: String) {
        val localPath = rawLocalPath.trim()
        if (localPath.isEmpty()) {
            view.setTransferStatus(MyMessageBundle.message("adb.device.pushSelectFirst"), null)
            return
        }
        val localFile = File(localPath)
        if (!localFile.isFile) {
            view.setTransferStatus(MyMessageBundle.message("adb.device.pushNoFile", localPath), null)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setTransferStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        val remoteTarget = DeviceFileTransfer.remoteTarget(rawRemoteDir, localFile.name)
        pushJob?.cancel()
        view.setTransferStatus(
            MyMessageBundle.message("adb.device.pushPushing", localFile.name, remoteTarget),
            null
        )
        pushJob = launchSafely(
            "push file",
            onError = {
                view.setTransferStatus(
                    MyMessageBundle.message("adb.device.pushFailed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) {
                adb.pushFile(device, localPath, remoteTarget)
            }.trim()
            if (isPushFailure(output)) {
                view.setTransferStatus(
                    MyMessageBundle.message(
                        "adb.device.pushFailed",
                        output.ifEmpty { MyMessageBundle.message("adb.status.noOutput") }
                    ),
                    output.ifEmpty { null }
                )
            } else {
                view.setTransferStatus(
                    MyMessageBundle.message("adb.device.pushComplete", remoteTarget),
                    output.ifEmpty { null }
                )
            }
        }
    }

    private fun listDirectories(rawPath: String, onResult: (DeviceDirectoryListing) -> Unit) {
        val path = DeviceDirectoryListingParser.normalize(rawPath)
        val device = devices.getCurrentDevice() ?: run {
            onResult(DeviceDirectoryListing(error = MyMessageBundle.message("adb.status.noDevice")))
            return
        }
        val job = launchSafely(
            "list device directories",
            onError = { onResult(DeviceDirectoryListing(error = it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, DeviceDirectoryListingParser.listCommand(path))
            }
            onResult(DeviceDirectoryListingParser.parse(output))
        }
        synchronized(directoryListingJobs) { directoryListingJobs += job }
        job.invokeOnCompletion {
            synchronized(directoryListingJobs) { directoryListingJobs.remove(job) }
        }
    }

    private fun cancelDirectoryListings() {
        val jobs = synchronized(directoryListingJobs) {
            directoryListingJobs.toList().also { directoryListingJobs.clear() }
        }
        jobs.forEach { it.cancel() }
    }

    private fun isPushFailure(output: String): Boolean =
        output.startsWith("ERROR:") ||
            output.contains("error:", ignoreCase = true) ||
            output.contains("failed", ignoreCase = true) ||
            output.contains("No such file", ignoreCase = true) ||
            output.contains("Permission denied", ignoreCase = true)
}
