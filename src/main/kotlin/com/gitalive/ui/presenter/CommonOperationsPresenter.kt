package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.CommandTokenizer
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.DeviceDirectoryListingParser
import com.gitalive.domain.DeviceFileTransfer
import com.gitalive.domain.PackageAction
import com.gitalive.domain.SplitApkExtractor
import com.gitalive.model.DeviceInfo
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CommonOperationsView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Common operations tab presenter: APK install, package actions, file transfer,
 * and key event / text input with persisted text history and key catalog completion.
 */
class CommonOperationsPresenter(
    private val view: CommonOperationsView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    private val history: InputHistoryState,
    private val loadKeyEvents: () -> List<KeyEventItem>,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private val INSTALL_EXTENSIONS = setOf("apk", "apkm", "apks", "aab")
        private const val ADB_ERROR_PREFIX = "ERROR:"
        private const val KEYCODE_PREFIX = "KEYCODE_"

        /**
         * ADB-layer failures arrive as `ERROR: ...` strings because AdbService converts thrown
         * failures instead of propagating them. Treat them as failed before parsing output.
         */
        private fun isAdbFailure(output: String): Boolean =
            output.startsWith(ADB_ERROR_PREFIX, ignoreCase = true)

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

    override val log = logger<CommonOperationsPresenter>()
    private var keyEvents: List<KeyEventItem> = emptyList()
    private var attached = false
    private var installJob: Job? = null
    private var loadPackagesJob: Job? = null
    private var packageActionJob: Job? = null
    private var pushJob: Job? = null
    private val directoryListingJobs = mutableListOf<Job>()

    fun attach() {
        if (attached) return
        attached = true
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
}
