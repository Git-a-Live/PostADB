package com.gitalive.ui.presenter

import com.gitalive.GlobalLabels
import com.gitalive.MyMessageBundle
import com.gitalive.PLUGIN_NAME
import com.gitalive.domain.ContentCommandCodec
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.InputCommandCodec
import com.gitalive.domain.InputFields
import com.gitalive.domain.KeyEventOption
import com.gitalive.domain.KeyInputCommandCodec
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionCommandCodec
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.SettingsAction
import com.gitalive.domain.SettingsCommandCodec
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.gitalive.domain.WmCommandCodec
import com.gitalive.domain.WmFields
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.AdbProcessRunner
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CommandsView
import com.gitalive.ui.view.KeyInputMode
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.CommandTokenizer
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.DeviceDirectoryListingParser
import com.gitalive.domain.DeviceFileTransfer
import com.gitalive.domain.PackageAction
import com.gitalive.domain.SplitApkExtractor
import com.gitalive.model.DeviceInfo
import com.gitalive.model.KeyEventItem
import com.gitalive.services.InputHistoryState
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Structured commands presenter: Intent, Permission, Monkey, Deeplink and Content
 * builders with unified result dialogs.
 */
class CommandsPresenter(
    private val view: CommandsView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val terminal: TerminalLauncher,
    private val history: InputHistoryState = InputHistoryState(),
    private val loadKeyEvents: () -> List<KeyEventItem> = { emptyList() },
    private val adbSection: AdbCriticalSection = AdbCriticalSection(),
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"

        private fun isAdbFailure(output: String): Boolean =
            output.startsWith(ADB_ERROR_PREFIX, ignoreCase = true)

        private val INSTALL_EXTENSIONS = setOf("apk", "apkm", "apks", "aab")
        private const val KEYCODE_PREFIX = "KEYCODE_"

        /**
         * `adb uninstall` reports package-manager failures such as `Failure [DELETE_FAILED_...]`
         * in its output while still exiting with code 0, so the prefix must be checked separately.
         */
        private fun isUninstallFailure(output: String): Boolean {
            val text = output.trim()
            return isAdbFailure(text) || text.startsWith("Failure [", ignoreCase = true)
        }

        private fun isPushFailure(output: String): Boolean =
            output.startsWith("ERROR:") ||
                output.contains("error:", ignoreCase = true) ||
                output.contains("failed", ignoreCase = true) ||
                output.contains("No such file", ignoreCase = true) ||
                output.contains("Permission denied", ignoreCase = true)
    }

    override val log = logger<CommandsPresenter>()
    private var attached = false
    private var intentJob: Job? = null
    private var deeplinkJob: Job? = null
    private var monkeyJob: Job? = null
    private var contentJob: Job? = null
    private var permissionJob: Job? = null
    private var inputJob: Job? = null
    private var wmJob: Job? = null
    private var wmCommandJob: Job? = null
    private var settingsJob: Job? = null
    private var settingsEntriesJob: Job? = null
    private var keyEvents: List<KeyEventItem> = emptyList()
    private var installJob: Job? = null
    private var loadPackagesJob: Job? = null
    private var packageActionJob: Job? = null
    private var pushJob: Job? = null
    private val directoryListingJobs = mutableListOf<Job>()

    fun attach() {
        if (attached) return
        attached = true
        view.onIntentSend = { fields -> sendIntent(fields) }
        view.onIntentCopy = { fields -> copyIntent(fields) }
        view.onIntentHistory = { showIntentHistory() }
        view.onDeeplinkGo = { fields -> launchDeeplink(fields) }
        view.onDeeplinkCopy = { fields -> copyDeeplink(fields) }
        view.onDeeplinkHistory = { showDeeplinkHistory() }
        view.onMonkeyRun = { fields -> runMonkey(fields) }
        view.onMonkeyStop = { stopMonkey() }
        view.onMonkeyCopy = { fields -> copyMonkey(fields) }
        view.onMonkeyHistory = { showMonkeyHistory() }
        view.onContentRun = { fields -> runContent(fields) }
        view.onContentCopy = { fields -> copyContent(fields) }
        view.onContentHistory = { showContentHistory() }
        view.onPermissionRun = { fields -> runPermission(fields) }
        view.onPermissionCopy = { fields -> copyPermission(fields) }
        view.onPermissionHistory = { showPermissionHistory() }
        view.onInputRun = { fields -> runInput(fields) }
        view.onInputCopy = { fields -> copyInput(fields) }
        view.onInputHistory = { showInputHistory() }
        view.onWmRun = { fields -> runWm(fields) }
        view.onWmCopy = { fields -> copyWm(fields) }
        view.onWmHistory = { showWmHistory() }
        view.onSettingsRun = { fields -> runSettings(fields) }
        view.onSettingsCopy = { fields -> copySettings(fields) }
        view.onSettingsHistory = { showSettingsHistory() }
        view.onSettingsLoadEntries = { namespace, user -> loadSettingsEntries(namespace, user) }
        view.setMonkeyDefaultFlags(settings.monkeyDefaultIgnoreCrashes, settings.monkeyDefaultIgnoreTimeouts)
        view.onInstall = { path, flags, options -> installApk(path, flags, options) }
        view.onLoadPackages = { loadPackages() }
        view.onPackageAction = { action, pkg, user -> executePackageAction(action, pkg, user) }
        view.onPushFile = { localPath, remoteDir -> pushFile(localPath, remoteDir) }
        view.onListDirectories = { path, onResult -> listDirectories(path, onResult) }
        view.onCancelDirectoryListings = { cancelDirectoryListings() }
        view.onKeySend = { fields -> sendKeyInput(fields) }
        view.onKeyCopy = { fields -> copyKeyInput(fields) }
        view.onKeyHistory = { showKeyHistory() }
        view.onTextSend = { raw, displayId -> sendText(raw, displayId.trim()) }
        view.onKeyCompletionQuery = { mode, query ->
            val matched = keyEvents.filter { it.label.contains(query.trim(), ignoreCase = true) }
            when (mode) {
                KeyInputMode.SINGLE -> matched.map { it.label }
                KeyInputMode.COMBINATION -> matched.map { it.name }
            }
        }
        view.setPackageHistory(settings.getPackageHistory())
        view.showHistory(history.getRecords())
        loadKeyEventCatalog()
    }

    override fun detach() {
        cancelPending()
        cancelDirectoryListings()
        if (!attached) return
        attached = false
        view.onIntentSend = null
        view.onIntentCopy = null
        view.onIntentHistory = null
        view.onDeeplinkGo = null
        view.onDeeplinkCopy = null
        view.onDeeplinkHistory = null
        view.onMonkeyRun = null
        view.onMonkeyStop = null
        view.onMonkeyCopy = null
        view.onMonkeyHistory = null
        view.onContentRun = null
        view.onContentCopy = null
        view.onContentHistory = null
        view.onPermissionRun = null
        view.onPermissionCopy = null
        view.onPermissionHistory = null
        view.onInputRun = null
        view.onInputCopy = null
        view.onInputHistory = null
        view.onWmRun = null
        view.onWmCopy = null
        view.onWmHistory = null
        view.onSettingsRun = null
        view.onSettingsCopy = null
        view.onSettingsHistory = null
        view.onSettingsLoadEntries = null
        view.onInstall = null
        view.onLoadPackages = null
        view.onPackageAction = null
        view.onPushFile = null
        view.onListDirectories = null
        view.onCancelDirectoryListings = null
        view.onKeySend = null
        view.onKeyCopy = null
        view.onKeyHistory = null
        view.onTextSend = null
        view.onKeyCompletionQuery = null
    }

    private fun showResult(title: String, summary: String, output: String = "", isError: Boolean = false) {
        view.showResultDialog(title, summary, output, isError)
    }

    private fun lastNonEmptyLine(output: String): String =
        output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: MyMessageBundle.message("adb.status.noOutput")

    /**
     * Runs an adb call on the IO dispatcher. Every adb invocation is serialized through
     * [AdbCriticalSection.withAdb] inside [AdbService]; user-triggered actions also hold the
     * user-action slot through [admitUserAction].
     */
    private suspend fun adbCall(block: suspend () -> String): String =
        withContext(ioDispatcher) { block() }

    /**
     * Admits a user-triggered command action against the user-action slot. When another user
     * action (in this tab or another tool window tab) owns the slot, shows a busy dialog and
     * returns null; the action is rejected, never queued.
     */
    private fun admitUserAction(title: String): AdbCriticalSection.Acquisition.Acquired? =
        when (val acquisition = adbSection.tryAcquireForUserAction()) {
            is AdbCriticalSection.Acquisition.Acquired -> acquisition
            AdbCriticalSection.Acquisition.Busy -> {
                view.showResultDialog(title, busyMessage(), "", isError = false)
                null
            }
        }

    private fun releaseAction(acquisition: AdbCriticalSection.Acquisition.Acquired) {
        acquisition.release()
    }

    private fun busyMessage(): String = adbSection.busyMessage()

    private fun sendIntent(fields: IntentFields) {
        val title = GlobalLabels.TAB_INTENT
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.intent.nothingToSend"), isError = true)
            return
        }
        val command = IntentCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        settings.addIntentHistory(command)
        intentJob?.cancel()
        intentJob = launchSafely(
            "send intent",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), isError = true)
            },
        ) {
            try {
            val output = adbCall { adb.executeShell(device, command) }
            val prompt = "$ $command\n"
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output,
                    isError = true
                )
                return@launchSafely
            }
            val summary = lastNonEmptyLine(output)
            val failed = isFailedIntentOutput(output)
            showResult(
                title,
                if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary,
                prompt + output,
                isError = failed
            )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun isFailedIntentOutput(output: String): Boolean =
        output.isBlank() || hasErrorOutput(output)

    private fun hasErrorOutput(output: String): Boolean =
        output.lineSequence().map { it.trim() }.any(::isErrorLine)

    private fun isErrorLine(line: String): Boolean =
        line.startsWith("Error:", ignoreCase = true) ||
            line.startsWith("Failure", ignoreCase = true) ||
            line.startsWith("Exception", ignoreCase = true) ||
            line.contains("Exception occurred while executing", ignoreCase = true)

    /**
     * Error lines printed by the device `settings` command. Only matched against the fixed
     * diagnostic prefixes so ordinary values and `key=value` list lines (for example keys starting
     * with `failure_` or `exception_`) are never classified as failures.
     */
    private fun hasSettingsErrorOutput(output: String): Boolean =
        output.lineSequence().map { it.trim() }.any(::isSettingsErrorLine)

    private fun isSettingsErrorLine(line: String): Boolean =
        line.startsWith("usage: settings", ignoreCase = true) ||
            line.startsWith("Invalid command", ignoreCase = true) ||
            line.startsWith("Invalid namespace", ignoreCase = true) ||
            line.startsWith("Invalid table", ignoreCase = true) ||
            line.startsWith("Error:", ignoreCase = true) ||
            line.startsWith("Error while accessing settings provider", ignoreCase = true) ||
            line.startsWith("Unable to run settings command", ignoreCase = true) ||
            line.startsWith("Can't read key", ignoreCase = true) ||
            line.startsWith("Can't set key", ignoreCase = true) ||
            line.startsWith("Can't clear key", ignoreCase = true)

    private fun firstNonEmptyLine(output: String): String =
        output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    private fun copyIntent(fields: IntentFields) {
        val title = GlobalLabels.TAB_INTENT
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        val command = IntentCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showIntentHistory() {
        view.showIntentHistory(settings.getIntentHistory()) { command ->
            view.setIntentFields(IntentCommandCodec.parse(command))
        }
    }

    private fun launchDeeplink(fields: DeeplinkFields) {
        val title = GlobalLabels.TAB_DEEPLINK
        val uri = DeeplinkCommandCodec.buildUri(fields)
        if (uri.isEmpty()) return
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val command = DeeplinkCommandCodec.buildCommand(fields)
        val prompt = "$ $command\n"
        deeplinkJob?.cancel()
        settings.addDeeplinkHistory(command)
        deeplinkJob = launchSafely(
            "launch deeplink",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                    ?: MyMessageBundle.message("adb.status.started")
                val success = !output.contains("Error", ignoreCase = true) &&
                    !output.contains("unable to resolve", ignoreCase = true)
                showResult(
                    title,
                    if (success) summary else MyMessageBundle.message("adb.status.failed", summary),
                    prompt + output,
                    isError = !success
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyDeeplink(fields: DeeplinkFields) {
        val title = GlobalLabels.TAB_DEEPLINK
        val command = DeeplinkCommandCodec.buildCommand(fields)
        if (command.isEmpty()) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showDeeplinkHistory() {
        view.showHistoryDialog(settings.getDeeplinkHistory()) { command ->
            view.setDeeplinkFields(DeeplinkCommandCodec.parse(command))
        }
    }

    private fun runMonkey(fields: MonkeyFields) {
        val title = GlobalLabels.TAB_MONKEY
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.monkey.nothingToRun"), isError = true)
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val prompt = "$ $command\n"
        settings.addMonkeyHistory(command)
        monkeyJob?.cancel()
        monkeyJob = launchSafely(
            "run monkey",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), isError = true)
            },
        ) {
            try {
                val output = adbCall {
                    adb.executeShell(device, command, AdbProcessRunner.Timeouts.MONKEY_SECONDS)
                }
                val summary = lastNonEmptyLine(output)
                val failed = MonkeyCommandCodec.isFailedOutput(output)
                showResult(
                    title,
                    if (failed) MyMessageBundle.message("adb.status.failed", summary)
                    else MyMessageBundle.message("adb.monkey.finished"),
                    prompt + output,
                    isError = failed
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun stopMonkey() {
        val title = GlobalLabels.TAB_MONKEY
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        // Cancel the running monkey command so its adb process is terminated and the adb critical
        // section is released before the stop command runs.
        monkeyJob?.cancel()
        launchSafely(
            "stop monkey",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), isError = true) },
        ) {
            val command = MonkeyCommandCodec.STOP_COMMAND
            val output = adbCall { adb.executeShell(device, command) }
            showResult(title, MyMessageBundle.message("adb.monkey.stopped"), "$ $command\n$output")
        }
    }

    private fun copyMonkey(fields: MonkeyFields) {
        val title = GlobalLabels.TAB_MONKEY
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showMonkeyHistory() {
        view.showMonkeyHistory(settings.getMonkeyHistory()) { command ->
            view.setMonkeyFields(MonkeyCommandCodec.parse(command))
        }
    }

    private fun runContent(fields: ContentFields) {
        val title = MyMessageBundle.message("adb.content.title")
        if (fields.uri.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"), isError = true)
            return
        }
        val command = ContentCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val prompt = "$ $command\n"
        settings.addContentHistory(command)
        contentJob?.cancel()
        contentJob = launchSafely(
            "run content command",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), prompt, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        prompt + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val summary = if (output.isBlank()) MyMessageBundle.message("adb.status.noOutput") else lastNonEmptyLine(output)
                val failed = hasErrorOutput(output)
                showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyContent(fields: ContentFields) {
        val title = MyMessageBundle.message("adb.content.title")
        if (fields.uri.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"), isError = true)
            return
        }
        val command = ContentCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showContentHistory() {
        view.showContentHistory(settings.getContentHistory()) { command ->
            view.setContentFields(ContentCommandCodec.parse(command))
        }
    }

    private fun runPermission(fields: PermissionFields) {
        val title = MyMessageBundle.message("adb.permission.title")
        if (fields.packageName.isBlank() || fields.permission.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"), isError = true)
            return
        }
        val command = PermissionCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val prompt = "$ $command\n"
        settings.addPermissionHistory(command)
        permissionJob?.cancel()
        permissionJob = launchSafely(
            "run permission command",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), prompt, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        prompt + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val summary = if (output.isBlank()) {
                    MyMessageBundle.message("adb.result.shellDone")
                } else {
                    lastNonEmptyLine(output)
                }
                val failed = hasErrorOutput(output)
                showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyPermission(fields: PermissionFields) {
        val title = MyMessageBundle.message("adb.permission.title")
        if (fields.packageName.isBlank() || fields.permission.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"), isError = true)
            return
        }
        val command = PermissionCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showPermissionHistory() {
        view.showPermissionHistory(settings.getPermissionHistory()) { command ->
            view.setPermissionFields(PermissionCommandCodec.parse(command))
        }
    }
    private fun runInput(fields: InputFields) {
        val title = MyMessageBundle.message("adb.input.title")
        if (InputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.input.nothingToRun"), isError = true)
            return
        }
        val command = InputCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val prompt = "$ $command\n"
        settings.addInputHistory(command)
        inputJob?.cancel()
        inputJob = launchSafely(
            "run input command",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), prompt, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        prompt + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
                val failed = hasErrorOutput(output)
                showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyInput(fields: InputFields) {
        val title = MyMessageBundle.message("adb.input.title")
        if (InputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        val command = InputCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showInputHistory() {
        view.showInputHistory(settings.getInputHistory()) { command ->
            view.setInputFields(InputCommandCodec.parse(command))
        }
    }

    private fun runWm(fields: WmFields) {
        val title = MyMessageBundle.message("adb.wm.title")
        if (WmCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.wm.nothingToRun"), isError = true)
            return
        }
        val command = WmCommandCodec.build(fields)
        val acquisition = admitUserAction(title) ?: return
        val device = devices.getCurrentDevice() ?: run {
            releaseAction(acquisition)
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val prompt = "$ $command\n"
        settings.addWmHistory(command)
        wmJob?.cancel()
        wmJob = launchSafely(
            "run wm command",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), prompt, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        prompt + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
                val failed = hasErrorOutput(output)
                showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyWm(fields: WmFields) {
        val title = MyMessageBundle.message("adb.wm.title")
        if (WmCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        val command = WmCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showWmHistory() {
        view.showWmHistory(settings.getWmHistory()) { command ->
            view.setWmFields(WmCommandCodec.parse(command))
        }
    }

    private fun runSettings(fields: SettingsFields) {
        val title = MyMessageBundle.message("adb.setting.title")
        if (SettingsCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.setting.nothingToRun"), isError = true)
            return
        }
        if (!SettingsCommandCodec.isValidUser(fields.user)) {
            showResult(title, MyMessageBundle.message("adb.setting.invalidUser"), isError = true)
            return
        }
        val command = SettingsCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        if (fields.action == SettingsAction.PUT || fields.action == SettingsAction.DELETE) {
            val message = if (fields.action == SettingsAction.PUT) {
                MyMessageBundle.message(
                    "adb.setting.confirm.put",
                    fields.namespace.value,
                    fields.key.trim(),
                    fields.value.trim().ifEmpty { "\"\"" },
                    device.displayName
                )
            } else {
                MyMessageBundle.message(
                    "adb.setting.confirm.delete",
                    fields.namespace.value,
                    fields.key.trim(),
                    device.displayName
                )
            }
            if (!view.confirm(title, message)) return
            if (devices.getCurrentDevice()?.serial != device.serial) {
                showResult(title, MyMessageBundle.message("adb.dev.confirm.deviceChanged"))
                return
            }
        }
        val acquisition = admitUserAction(title) ?: return
        val prompt = "$ $command\n"
        settings.addSettingsHistory(command)
        settingsJob?.cancel()
        settingsJob = launchSafely(
            "run settings command",
            onError = { err ->
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), prompt, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        prompt + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val failed = hasSettingsErrorOutput(output)
                val summary = when {
                    output.isBlank() -> MyMessageBundle.message("adb.result.shellDone")
                    failed -> firstNonEmptyLine(output)
                    else -> lastNonEmptyLine(output)
                }
                showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copySettings(fields: SettingsFields) {
        val title = MyMessageBundle.message("adb.setting.title")
        if (SettingsCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        if (!SettingsCommandCodec.isValidUser(fields.user)) {
            showResult(title, MyMessageBundle.message("adb.setting.invalidUser"), isError = true)
            return
        }
        val command = SettingsCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun loadSettingsEntries(namespace: SettingsNamespace, rawUser: String) {
        val title = MyMessageBundle.message("adb.setting.title")
        val user = rawUser.trim()
        if (!SettingsCommandCodec.isValidUser(user)) {
            showResult(title, MyMessageBundle.message("adb.setting.invalidUser"), isError = true)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val acquisition = admitUserAction(title) ?: return
        val command = SettingsCommandCodec.build(
            SettingsFields(action = SettingsAction.LIST, namespace = namespace, user = user)
        )
        settingsEntriesJob?.cancel()
        view.setSettingsEntriesBusy(true)
        settingsEntriesJob = launchSafely(
            "load settings entries",
            onError = { err ->
                view.setSettingsEntriesBusy(false)
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", err.message.orEmpty()), command, isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.executeShell(device, command) }
                if (isAdbFailure(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        command,
                        isError = true
                    )
                    return@launchSafely
                }
                if (hasSettingsErrorOutput(output)) {
                    showResult(
                        title,
                        MyMessageBundle.message("adb.status.failed", firstNonEmptyLine(output)),
                        command + "\n" + output,
                        isError = true
                    )
                    return@launchSafely
                }
                val entries = SettingsCommandCodec.parseList(output)
                if (entries.isEmpty()) {
                    showResult(title, MyMessageBundle.message("adb.setting.deviceEntries.empty"), command, isError = true)
                    return@launchSafely
                }
                view.showSettingsEntries(namespace.value, entries)
            } finally {
                view.setSettingsEntriesBusy(false)
                releaseAction(acquisition)
            }
        }
    }

    private fun showSettingsHistory() {
        view.showSettingsHistory(settings.getSettingsHistory()) { command ->
            view.setSettingsFields(SettingsCommandCodec.parse(command))
        }
    }

    private fun installApk(rawPath: String, flags: String, options: String) {
        val path = rawPath.trim()
        if (path.isEmpty()) {
            view.setInstallStatus(MyMessageBundle.message("adb.app.selectApkFirst"), null, isError = true)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setInstallStatus(MyMessageBundle.message("adb.status.noDevice"), null, isError = true)
            return
        }
        val extension = File(path).extension.lowercase(Locale.ROOT)
        if (extension == "aab") {
            view.setInstallStatus(MyMessageBundle.message("adb.app.aabNotInstallable"), path, isError = true)
            return
        }
        if (extension !in INSTALL_EXTENSIONS) {
            view.setInstallStatus(MyMessageBundle.message("adb.app.installFailed"), path, isError = true)
            return
        }
        val acquisition = admitUserAction(MyMessageBundle.message("adb.ops.installTitle")) ?: return
        view.setInstallStatus(MyMessageBundle.message("adb.app.installing"), path)
        // Cancel the previous install so its adb process is killed and the user-action slot is freed.
        installJob?.cancel()
        installJob = launchSafely(
            "install APK",
            onError = {
                view.setInstallStatus(
                    MyMessageBundle.message("adb.app.installFailed"),
                    it.message.orEmpty(),
                    isError = true
                )
            },
        ) {
            try {
                val installArgs = buildInstallArgs(flags, options)
                val output = adbCall {
                    if (extension == "apk") adb.installApk(device, path, installArgs)
                    else installSplitArchive(device, path, installArgs)
                }
                val success = output.contains("Success", ignoreCase = true)
                if (success) {
                    view.setInstallStatus(MyMessageBundle.message("adb.app.installComplete"), output)
                } else {
                    view.setInstallStatus(
                        MyMessageBundle.message("adb.app.installFailed"),
                        output.ifBlank { MyMessageBundle.message("adb.status.noOutput") },
                        isError = true
                    )
                }
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    /** Checked option flags followed by free-form options; flags already checked are dropped from the text. */
    private fun buildInstallArgs(flags: String, options: String): List<String> {
        val result = flags.split(' ').filter { it.isNotBlank() }.toMutableList()
        result += CommandTokenizer.tokenize(options.trim()).filter { it !in result }
        return result
    }

    private suspend fun installSplitArchive(device: DeviceInfo, archivePath: String, installArgs: List<String>): String {
        val tempDir = Files.createTempDirectory("adbtools-apks-")
        return try {
            val apks = SplitApkExtractor.extractApks(Path.of(archivePath), tempDir)
            if (apks.isEmpty()) {
                MyMessageBundle.message("adb.app.noApkInArchive")
            } else {
                adb.installMultipleApks(device, apks.map { it.toString() }, installArgs)
            }
        } catch (e: SplitApkExtractor.BundleToolArchiveException) {
            MyMessageBundle.message("adb.app.bundleToolArchive")
        } finally {
            SplitApkExtractor.deleteDirectory(tempDir)
        }
    }

    private fun loadPackages() {
        val device = devices.getCurrentDevice() ?: run {
            view.setStatus(MyMessageBundle.message("adb.app.noDeviceSelected"), isError = true)
            return
        }
        val acquisition = admitUserAction(MyMessageBundle.message("adb.app.packagesTitle")) ?: return
        loadPackagesJob?.cancel()
        view.setStatus(MyMessageBundle.message("adb.app.loadingPackages"))
        view.clearPackages()
        view.clearPackageList()
        loadPackagesJob = launchSafely(
            "load packages",
            onError = { view.setStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), isError = true) },
        ) {
            try {
                val output = adbCall {
                    adb.executeShell(device, AdbShellCommands.LIST_THIRD_PARTY_PACKAGES)
                }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    view.setStatus(
                        MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                        isError = true
                    )
                    return@launchSafely
                }
                val packages = output.lines()
                    .filter { it.startsWith(AdbShellCommands.PACKAGE_PREFIX) }
                    .map { it.removePrefix(AdbShellCommands.PACKAGE_PREFIX) }
                    .sorted()
                view.setPackages(packages)
                view.setStatus(MyMessageBundle.message("adb.app.foundPackages", packages.size))
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun executePackageAction(action: PackageAction, rawPackage: String, rawUser: String) {
        val pkg = rawPackage.trim()
        if (pkg.isEmpty()) {
            view.setStatus(MyMessageBundle.message("adb.app.enterPackage"), isError = true)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setStatus(MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val user = rawUser.trim().ifEmpty { "0" }
        if (action == PackageAction.DISABLE || action == PackageAction.ENABLE) {
            if (user.toIntOrNull() == null || user.toInt() < 0) {
                view.setStatus(MyMessageBundle.message("adb.app.invalidUser", user), isError = true)
                return
            }
        }
        val acquisition = admitUserAction(MyMessageBundle.message("adb.app.packagesTitle")) ?: return
        addPackageHistory(pkg)
        packageActionJob?.cancel()
        view.setStatus(MyMessageBundle.message("adb.app.actionRunning", action.label(), pkg))
        packageActionJob = launchSafely(
            "package action",
            onError = { view.setStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), isError = true) },
        ) {
            try {
                val result = adbCall { runPackageAction(action, device, pkg, user) }
                val outcome = packageActionResult(action, pkg, result)
                view.setStatus(outcome.message, outcome.isError)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private suspend fun runPackageAction(action: PackageAction, device: DeviceInfo, pkg: String, user: String): String =
        when (action) {
            PackageAction.START -> adb.executeShell(device, AdbShellCommands.launchApp(pkg))
            PackageAction.FORCE_STOP -> adb.executeShell(device, AdbShellCommands.forceStop(pkg))
            PackageAction.WIPE_DATA -> adb.executeShell(device, AdbShellCommands.clearData(pkg))
            PackageAction.UNINSTALL -> adb.uninstallApp(device, pkg)
            PackageAction.DISABLE -> adb.executeShell(device, AdbShellCommands.disablePackage(pkg, user))
            PackageAction.ENABLE -> adb.executeShell(device, AdbShellCommands.enablePackage(pkg, user))
        }

    private data class PackageActionOutcome(val message: String, val isError: Boolean)

    private fun packageActionResult(action: PackageAction, pkg: String, result: String): PackageActionOutcome {
        if (action == PackageAction.UNINSTALL) {
            if (isUninstallFailure(result)) {
                val trimmed = result.trim()
                val detail = if (isAdbFailure(trimmed)) trimmed.removePrefix(ADB_ERROR_PREFIX).trim() else trimmed
                return PackageActionOutcome(MyMessageBundle.message("adb.status.failed", detail), isError = true)
            }
            return PackageActionOutcome(MyMessageBundle.message("adb.app.actionDone", action.label(), pkg), isError = false)
        }
        if (isAdbFailure(result)) {
            return PackageActionOutcome(
                MyMessageBundle.message("adb.status.failed", result.removePrefix(ADB_ERROR_PREFIX).trim()),
                isError = true
            )
        }
        if (action == PackageAction.START && result.isNotBlank()) {
            return PackageActionOutcome(result.trim(), isError = false)
        }
        if (action == PackageAction.DISABLE || action == PackageAction.ENABLE) {
            val failure = result.lines().firstOrNull { it.contains("Failure", ignoreCase = true) }
            if (failure != null) {
                return PackageActionOutcome(MyMessageBundle.message("adb.status.failed", failure.trim()), isError = true)
            }
        }
        return PackageActionOutcome(MyMessageBundle.message("adb.app.actionDone", action.label(), pkg), isError = false)
    }

    private fun addPackageHistory(pkg: String) {
        settings.addPackageHistory(pkg)
        view.setPackageHistory(settings.getPackageHistory())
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

    private fun keyCodeResolver(): (String) -> String {
        val cache = mutableMapOf<String, String>()
        return { input -> cache.getOrPut(input) { resolveKeyCode(input) } }
    }

    private fun sendKeyInput(fields: KeyInputFields) {
        if (KeyInputCommandCodec.isEmpty(fields)) return
        if (fields.combination &&
            KeyInputCommandCodec.keyCount(fields) < KeyInputCommandCodec.MIN_COMBINATION_KEYS
        ) {
            view.setKeyEventHint(MyMessageBundle.message("adb.remote.keyOption.minCombinationKeys"))
            return
        }
        // AOSP rejects `--longpress` combined with `--duration`; block the send and show the hint.
        if (!fields.combination &&
            KeyEventOption.LONG_PRESS in fields.options &&
            fields.durationMs.isNotBlank()
        ) {
            view.setKeyEventHint(MyMessageBundle.message("adb.remote.keyOption.conflict"))
            return
        }
        view.setKeyEventHint(null)
        val title = MyMessageBundle.message("adb.remote.keyEvents")
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val resolve = keyCodeResolver()
        val keyArg = KeyInputCommandCodec.arguments(fields, resolve)
        val command = KeyInputCommandCodec.build(fields, resolve)
        val acquisition = admitUserAction(title) ?: return
        settings.addKeyHistory(command)
        val kind = if (fields.combination) "keycombination" else "key"
        val displayId = fields.displayId.trim()
        launchSafely(
            "send key input",
            onError = {
                logKeyEventFailure(kind, keyArg, it)
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), isError = true)
            },
        ) {
            try {
                val output = adbCall {
                    if (fields.combination) {
                        adb.sendKeyCombination(device, keyArg, displayId)
                    } else {
                        adb.sendKeyEvent(device, keyArg, displayId)
                    }
                }
                reportKeyEventAdbFailure(title, kind, keyArg, output)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun copyKeyInput(fields: KeyInputFields) {
        val title = MyMessageBundle.message("adb.remote.keyEvents")
        if (KeyInputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"), isError = true)
            return
        }
        val command = KeyInputCommandCodec.build(fields, keyCodeResolver())
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showKeyHistory() {
        view.showKeyHistory(settings.getKeyHistory()) { command ->
            view.setKeyFields(KeyInputCommandCodec.parse(command))
        }
    }

    private fun sendText(raw: String, displayId: String) {
        val title = MyMessageBundle.message("adb.remote.textTitle")
        val text = raw.trim()
        if (text.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"), isError = true)
            return
        }
        val acquisition = admitUserAction(title) ?: return

        history.addRecord(text)
        view.showHistory(history.getRecords())
        view.clearTextInput()

        launchSafely(
            "send text",
            onError = {
                logKeyEventFailure("text", text, it)
                releaseAction(acquisition)
                showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), isError = true)
            },
        ) {
            try {
                val output = adbCall { adb.sendText(device, text, displayId) }
                reportKeyEventAdbFailure(title, "text", text, output)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun reportKeyEventAdbFailure(title: String, kind: String, payload: String, output: String) {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            log.warn("$PLUGIN_NAME: send $kind failed: $output [$payload]")
            showResult(title, MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()), isError = true)
        }
    }

    private fun logKeyEventFailure(kind: String, payload: String, error: Throwable) {
        log.warn("$PLUGIN_NAME: send $kind failed [$payload]", error)
    }

    private fun pushFile(rawLocalPath: String, rawRemoteDir: String) {
        val localPath = rawLocalPath.trim()
        if (localPath.isEmpty()) {
            view.setTransferStatus(MyMessageBundle.message("adb.device.pushSelectFirst"), null, isError = true)
            return
        }
        val localFile = File(localPath)
        if (!localFile.isFile) {
            view.setTransferStatus(MyMessageBundle.message("adb.device.pushNoFile", localPath), null, isError = true)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setTransferStatus(MyMessageBundle.message("adb.status.noDevice"), null, isError = true)
            return
        }
        val acquisition = admitUserAction(MyMessageBundle.message("adb.ops.transferTitle")) ?: return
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
                    null,
                    isError = true
                )
            },
        ) {
            try {
                val output = adbCall {
                    adb.pushFile(device, localPath, remoteTarget)
                }.trim()
                if (isPushFailure(output)) {
                    view.setTransferStatus(
                        MyMessageBundle.message(
                            "adb.device.pushFailed",
                            output.ifEmpty { MyMessageBundle.message("adb.status.noOutput") }
                        ),
                        output.ifEmpty { null },
                        isError = true
                    )
                } else {
                    view.setTransferStatus(
                        MyMessageBundle.message("adb.device.pushComplete", remoteTarget),
                        output.ifEmpty { null }
                    )
                }
            } finally {
                releaseAction(acquisition)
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
            // Background tree picker read: a running user action yields the busy message instead
            // of waiting; adb serialization itself is handled inside withAdb.
            if (adbSection.isBusy) {
                onResult(DeviceDirectoryListing(error = busyMessage()))
                return@launchSafely
            }
            val output = adbSection.withAdb {
                adbCall {
                    adb.executeShell(device, DeviceDirectoryListingParser.listCommand(path))
                }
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
    }}
