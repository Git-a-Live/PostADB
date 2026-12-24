package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.DeviceDirectoryListingParser
import com.gitalive.domain.DeviceFileTransfer
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.ui.view.DeviceView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Device tab presenter: built-in quick commands, file transfer, and key event / text input
 * with persisted text history and key catalog completion.
 */
class DevicePresenter(
    private val view: DeviceView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val history: InputHistoryState,
    private val loadKeyEvents: () -> List<KeyEventItem>,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val KEYCODE_PREFIX = "KEYCODE_"
        private const val ADB_ERROR_PREFIX = "ERROR:"
    }

    override val log = logger<DevicePresenter>()
    private var keyEvents: List<KeyEventItem> = emptyList()
    private var attached = false
    private var pushJob: Job? = null
    private val directoryListingJobs = mutableListOf<Job>()

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onPushFile = { localPath, remoteDir -> pushFile(localPath, remoteDir) }
        view.onListDirectories = { path, onResult -> listDirectories(path, onResult) }
        view.onCancelDirectoryListings = { cancelDirectoryListings() }
        view.onKeyClick = { keyCode -> sendKey(keyCode.toString()) }
        view.onManualKeySend = { text ->
            val key = text.trim()
            if (key.isNotEmpty()) {
                sendKey(resolveKeyCode(key))
            }
        }
        view.onTextSend = { raw -> sendText(raw) }
        view.onKeyCompletionQuery = { query ->
            keyEvents.map { it.label }.filter { it.contains(query.trim(), ignoreCase = true) }
        }
        view.showHistory(history.getRecords())
        loadKeyEventCatalog()
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onPushFile = null
        view.onListDirectories = null
        view.onCancelDirectoryListings = null
        view.onKeyClick = null
        view.onManualKeySend = null
        view.onTextSend = null
        view.onKeyCompletionQuery = null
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

    private fun loadKeyEventCatalog() {
        launchSafely("load key event catalog") {
            keyEvents = withContext(ioDispatcher) { loadKeyEvents() }
        }
    }

    /**
     * Resolves completion labels (`KEYCODE_HOME (3)`), Android key names (`KEYCODE_HOME` / `HOME`)
     * and raw numeric codes to the value passed to `input keyevent`.
     */
    private fun resolveKeyCode(input: String): String {
        if (input.toIntOrNull() != null) return input
        val matched = keyEvents.firstOrNull { it.label.equals(input, ignoreCase = true) }
            ?: keyEvents.firstOrNull { it.name.equals(input, ignoreCase = true) }
            ?: keyEvents.firstOrNull { it.name.equals(KEYCODE_PREFIX + input, ignoreCase = true) }
        return matched?.code?.toString() ?: input
    }

    private fun sendKey(key: String) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely(
            "send key event",
            onError = { logKeyEventFailure("key", key, it) },
        ) {
            val output = withContext(ioDispatcher) { adb.sendKeyEvent(device, key) }
            reportKeyEventAdbFailure("key", key, output)
        }
    }

    private fun sendText(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val device = devices.getCurrentDevice() ?: return

        history.addRecord(text)
        view.showHistory(history.getRecords())
        view.clearTextInput()

        launchSafely(
            "send text",
            onError = { logKeyEventFailure("text", text, it) },
        ) {
            val output = withContext(ioDispatcher) { adb.sendText(device, text) }
            reportKeyEventAdbFailure("text", text, output)
        }
    }

    private fun reportKeyEventAdbFailure(kind: String, payload: String, output: String) {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            log.warn("ADBToolsWithGUI: send $kind failed: $output [$payload]")
        }
    }

    private fun logKeyEventFailure(kind: String, payload: String, error: Throwable) {
        log.warn("ADBToolsWithGUI: send $kind failed [$payload]", error)
    }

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
