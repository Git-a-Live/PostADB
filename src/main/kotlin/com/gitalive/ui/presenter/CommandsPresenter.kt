package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.PLUGIN_NAME
import com.gitalive.domain.ContentCommandCodec
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.InputCommandCodec
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionCommandCodec
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.WmCommandCodec
import com.gitalive.domain.WmFields
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbProcessRunner
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CommandsView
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
        view.setMonkeyDefaultFlags(settings.monkeyDefaultIgnoreCrashes, settings.monkeyDefaultIgnoreTimeouts)
        view.onInstall = { path, flags, options -> installApk(path, flags, options) }
        view.onLoadPackages = { loadPackages() }
        view.onPackageAction = { action, pkg, user -> executePackageAction(action, pkg, user) }
        view.onPushFile = { localPath, remoteDir -> pushFile(localPath, remoteDir) }
        view.onListDirectories = { path, onResult -> listDirectories(path, onResult) }
        view.onCancelDirectoryListings = { cancelDirectoryListings() }
        view.onManualKeySend = { text, args, displayId ->
            val key = text.trim()
            if (key.isNotEmpty()) {
                val trimmedArgs = args.trim()
                if (isMutuallyExclusiveKeyArgs(trimmedArgs)) {
                    view.setKeyEventHint(MyMessageBundle.message("adb.remote.keyOption.conflict"))
                } else {
                    view.setKeyEventHint(null)
                    sendKey(trimmedArgs, resolveKeyCode(key), displayId.trim())
                }
            }
        }
        view.onTextSend = { raw, displayId -> sendText(raw, displayId.trim()) }
        view.onKeyCompletionQuery = { query ->
            keyEvents.map { it.label }.filter { it.contains(query.trim(), ignoreCase = true) }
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
        view.onInstall = null
        view.onLoadPackages = null
        view.onPackageAction = null
        view.onPushFile = null
        view.onListDirectories = null
        view.onCancelDirectoryListings = null
        view.onManualKeySend = null
        view.onTextSend = null
        view.onKeyCompletionQuery = null
    }

    private fun showResult(title: String, summary: String, output: String = "") {
        view.showResultDialog(title, summary, output)
    }

    private fun lastNonEmptyLine(output: String): String =
        output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: MyMessageBundle.message("adb.status.noOutput")

    private fun sendIntent(fields: IntentFields) {
        val title = MyMessageBundle.message("adb.intent.title")
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.intent.nothingToSend"))
            return
        }
        val command = IntentCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        settings.addIntentHistory(command)
        intentJob?.cancel()
        intentJob = launchSafely(
            "send intent",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            val prompt = "$ $command\n"
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = lastNonEmptyLine(output)
            val failed = isFailedIntentOutput(output)
            showResult(
                title,
                if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary,
                prompt + output
            )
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

    private fun copyIntent(fields: IntentFields) {
        val title = MyMessageBundle.message("adb.intent.title")
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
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
        val title = MyMessageBundle.message("adb.tab.deeplink")
        val uri = DeeplinkCommandCodec.buildUri(fields)
        if (uri.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val action = fields.action.trim()
        val command = DeeplinkCommandCodec.buildCommand(fields)
        val prompt = "$ $command\n"
        deeplinkJob?.cancel()
        settings.addDeeplinkHistory(command)
        deeplinkJob = launchSafely(
            "launch deeplink",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) { adb.startIntent(device, uri, action) }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.started")
            val success = !output.contains("Error", ignoreCase = true) &&
                !output.contains("unable to resolve", ignoreCase = true)
            showResult(
                title,
                if (success) summary else MyMessageBundle.message("adb.status.failed", summary),
                prompt + output
            )
        }
    }

    private fun copyDeeplink(fields: DeeplinkFields) {
        val title = MyMessageBundle.message("adb.tab.deeplink")
        val command = DeeplinkCommandCodec.buildCommand(fields)
        if (command.isEmpty()) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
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
        val title = MyMessageBundle.message("adb.monkey.title")
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.monkey.nothingToRun"))
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addMonkeyHistory(command)
        monkeyJob?.cancel()
        monkeyJob = launchSafely(
            "run monkey",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, command, AdbProcessRunner.Timeouts.MONKEY_SECONDS)
            }
            val summary = lastNonEmptyLine(output)
            val failed = MonkeyCommandCodec.isFailedOutput(output)
            showResult(
                title,
                if (failed) MyMessageBundle.message("adb.status.failed", summary)
                else MyMessageBundle.message("adb.monkey.finished"),
                prompt + output
            )
        }
    }

    private fun stopMonkey() {
        val title = MyMessageBundle.message("adb.monkey.title")
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        monkeyJob?.cancel()
        launchSafely(
            "stop monkey",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val command = MonkeyCommandCodec.STOP_COMMAND
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            showResult(title, MyMessageBundle.message("adb.monkey.stopped"), "$ $command\n$output")
        }
    }

    private fun copyMonkey(fields: MonkeyFields) {
        val title = MyMessageBundle.message("adb.monkey.title")
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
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
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"))
            return
        }
        val command = ContentCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addContentHistory(command)
        contentJob?.cancel()
        contentJob = launchSafely(
            "run content command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.status.noOutput") else lastNonEmptyLine(output)
            val failed = hasErrorOutput(output)
            showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output)
        }
    }

    private fun copyContent(fields: ContentFields) {
        val title = MyMessageBundle.message("adb.content.title")
        if (fields.uri.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"))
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
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"))
            return
        }
        val command = PermissionCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addPermissionHistory(command)
        permissionJob?.cancel()
        permissionJob = launchSafely(
            "run permission command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) {
                MyMessageBundle.message("adb.result.shellDone")
            } else {
                lastNonEmptyLine(output)
            }
            val failed = hasErrorOutput(output)
            showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output)
        }
    }

    private fun copyPermission(fields: PermissionFields) {
        val title = MyMessageBundle.message("adb.permission.title")
        if (fields.packageName.isBlank() || fields.permission.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"))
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
            showResult(title, MyMessageBundle.message("adb.input.nothingToRun"))
            return
        }
        val command = InputCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addInputHistory(command)
        inputJob?.cancel()
        inputJob = launchSafely(
            "run input command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
            showResult(title, summary, prompt + output)
        }
    }

    private fun copyInput(fields: InputFields) {
        val title = MyMessageBundle.message("adb.input.title")
        if (InputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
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
            showResult(title, MyMessageBundle.message("adb.wm.nothingToRun"))
            return
        }
        val command = WmCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addWmHistory(command)
        wmJob?.cancel()
        wmJob = launchSafely(
            "run wm command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
            showResult(title, summary, prompt + output)
        }
    }

    private fun copyWm(fields: WmFields) {
        val title = MyMessageBundle.message("adb.wm.title")
        if (WmCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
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

    private fun installApk(rawPath: String, flags: String, options: String) {
        val path = rawPath.trim()
        if (path.isEmpty()) {
            view.setInstallStatus(MyMessageBundle.message("adb.app.selectApkFirst"), null)
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setInstallStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        val extension = File(path).extension.lowercase(Locale.ROOT)
        if (extension == "aab") {
            view.setInstallStatus(MyMessageBundle.message("adb.app.aabNotInstallable"), path)
            return
        }
        if (extension !in INSTALL_EXTENSIONS) {
            view.setInstallStatus(MyMessageBundle.message("adb.app.installFailed"), path)
            return
        }
        view.setInstallStatus(MyMessageBundle.message("adb.app.installing"), path)
        installJob?.cancel()
        installJob = launchSafely(
            "install APK",
            onError = {
                view.setInstallStatus(
                    MyMessageBundle.message("adb.app.installFailed"),
                    it.message.orEmpty()
                )
            },
        ) {
            val installArgs = buildInstallArgs(flags, options)
            val output = withContext(ioDispatcher) {
                if (extension == "apk") adb.installApk(device, path, installArgs)
                else installSplitArchive(device, path, installArgs)
            }
            val success = output.contains("Success", ignoreCase = true)
            if (success) {
                view.setInstallStatus(MyMessageBundle.message("adb.app.installComplete"), output)
            } else {
                view.setInstallStatus(
                    MyMessageBundle.message("adb.app.installFailed"),
                    output.ifBlank { MyMessageBundle.message("adb.status.noOutput") }
                )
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
            view.setStatus(MyMessageBundle.message("adb.app.noDeviceSelected"))
            return
        }
        loadPackagesJob?.cancel()
        view.setStatus(MyMessageBundle.message("adb.app.loadingPackages"))
        view.clearPackages()
        view.clearPackageList()
        loadPackagesJob = launchSafely(
            "load packages",
            onError = { view.setStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, AdbShellCommands.LIST_THIRD_PARTY_PACKAGES)
            }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setStatus(MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()))
                return@launchSafely
            }
            val packages = output.lines()
                .filter { it.startsWith(AdbShellCommands.PACKAGE_PREFIX) }
                .map { it.removePrefix(AdbShellCommands.PACKAGE_PREFIX) }
                .sorted()
            view.setPackages(packages)
            view.setStatus(MyMessageBundle.message("adb.app.foundPackages", packages.size))
        }
    }

    private fun executePackageAction(action: PackageAction, rawPackage: String, rawUser: String) {
        val pkg = rawPackage.trim()
        if (pkg.isEmpty()) {
            view.setStatus(MyMessageBundle.message("adb.app.enterPackage"))
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setStatus(MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val user = rawUser.trim().ifEmpty { "0" }
        if (action == PackageAction.DISABLE || action == PackageAction.ENABLE) {
            if (user.toIntOrNull() == null || user.toInt() < 0) {
                view.setStatus(MyMessageBundle.message("adb.app.invalidUser", user))
                return
            }
        }
        addPackageHistory(pkg)
        packageActionJob?.cancel()
        view.setStatus(MyMessageBundle.message("adb.app.actionRunning", action.label(), pkg))
        packageActionJob = launchSafely(
            "package action",
            onError = { view.setStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val result = withContext(ioDispatcher) { runPackageAction(action, device, pkg, user) }
            view.setStatus(packageActionResult(action, pkg, result))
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

    private fun packageActionResult(action: PackageAction, pkg: String, result: String): String {
        if (action == PackageAction.UNINSTALL) {
            if (isUninstallFailure(result)) {
                val trimmed = result.trim()
                val detail = if (isAdbFailure(trimmed)) trimmed.removePrefix(ADB_ERROR_PREFIX).trim() else trimmed
                return MyMessageBundle.message("adb.status.failed", detail)
            }
            return MyMessageBundle.message("adb.app.actionDone", action.label(), pkg)
        }
        if (isAdbFailure(result)) {
            return MyMessageBundle.message("adb.status.failed", result.removePrefix(ADB_ERROR_PREFIX).trim())
        }
        if (action == PackageAction.START && result.isNotBlank()) return result.trim()
        if (action == PackageAction.DISABLE || action == PackageAction.ENABLE) {
            val failure = result.lines().firstOrNull { it.contains("Failure", ignoreCase = true) }
            if (failure != null) return MyMessageBundle.message("adb.status.failed", failure.trim())
        }
        return MyMessageBundle.message("adb.app.actionDone", action.label(), pkg)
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

    /** AOSP rejects `--longpress` combined with `--duration`; block the send and show the hint. */
    private fun isMutuallyExclusiveKeyArgs(args: String): Boolean =
        args.split(' ').contains("--longpress") && args.split(' ').contains("--duration")

    private fun sendKey(args: String, key: String, displayId: String) {
        val device = devices.getCurrentDevice() ?: return
        val keyArg = if (args.isEmpty()) key else "$args $key"
        launchSafely(
            "send key event",
            onError = { logKeyEventFailure("key", keyArg, it) },
        ) {
            val output = withContext(ioDispatcher) { adb.sendKeyEvent(device, keyArg, displayId) }
            reportKeyEventAdbFailure("key", keyArg, output)
        }
    }

    private fun sendText(raw: String, displayId: String) {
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
            val output = withContext(ioDispatcher) { adb.sendText(device, text, displayId) }
            reportKeyEventAdbFailure("text", text, output)
        }
    }

    private fun reportKeyEventAdbFailure(kind: String, payload: String, output: String) {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            log.warn("$PLUGIN_NAME: send $kind failed: $output [$payload]")
        }
    }

    private fun logKeyEventFailure(kind: String, payload: String, error: Throwable) {
        log.warn("$PLUGIN_NAME: send $kind failed [$payload]", error)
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
    }}
