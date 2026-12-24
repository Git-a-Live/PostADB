package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentFields
import com.gitalive.domain.SplitApkExtractor
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.ApplicationView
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
 * Application tab presenter: APK install, package actions, generic intent builder/history.
 */
class ApplicationPresenter(
    private val view: ApplicationView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    override val log = logger<ApplicationPresenter>()
    private var attached = false
    private var installJob: Job? = null
    private var loadPackagesJob: Job? = null
    private var packageActionJob: Job? = null
    private var intentJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onInstall = { path -> installApk(path) }
        view.onLoadPackages = { loadPackages() }
        view.onStartApp = { pkg -> startApp(pkg) }
        view.onForceStopApp = { pkg -> forceStopApp(pkg) }
        view.onWipeData = { pkg -> wipeData(pkg) }
        view.onUninstallApp = { pkg -> uninstallApp(pkg) }
        view.onIntentSend = { fields -> sendIntent(fields) }
        view.onIntentCopy = { fields -> copyIntent(fields) }
        view.onIntentHistory = { showIntentHistory() }
        view.setPackageHistory(settings.getPackageHistory())
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onInstall = null
        view.onLoadPackages = null
        view.onStartApp = null
        view.onForceStopApp = null
        view.onWipeData = null
        view.onUninstallApp = null
        view.onIntentSend = null
        view.onIntentCopy = null
        view.onIntentHistory = null
    }

    private fun installApk(rawPath: String) {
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
            val output = withContext(ioDispatcher) {
                if (extension == "apk") adb.installApk(device, path)
                else installSplitArchive(device, path)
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

    private suspend fun installSplitArchive(device: DeviceInfo, archivePath: String): String {
        val tempDir = Files.createTempDirectory("adbtools-apks-")
        return try {
            val apks = SplitApkExtractor.extractApks(Path.of(archivePath), tempDir)
            if (apks.isEmpty()) {
                MyMessageBundle.message("adb.app.noApkInArchive")
            } else {
                adb.installMultipleApks(device, apks.map { it.toString() })
            }
        } catch (e: SplitApkExtractor.BundleToolArchiveException) {
            MyMessageBundle.message("adb.app.bundleToolArchive")
        } finally {
            SplitApkExtractor.deleteDirectory(tempDir)
        }
    }

    companion object {
        private val INSTALL_EXTENSIONS = setOf("apk", "apkm", "apks", "aab")
        private const val ADB_ERROR_PREFIX = "ERROR:"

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
    }

    private fun loadPackages() {
        val device = devices.getCurrentDevice() ?: run {
            view.setStatus(MyMessageBundle.message("adb.app.noDeviceSelected"))
            return
        }
        loadPackagesJob?.cancel()
        view.setStatus(MyMessageBundle.message("adb.app.loadingPackages"))
        view.clearPackages()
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

    private fun startApp(rawPackage: String) = executePackageAction(
        rawPackage,
        pendingText = { MyMessageBundle.message("adb.app.starting", it) },
        action = { device, pkg -> adb.executeShell(device, AdbShellCommands.launchApp(pkg)) },
        onSuccess = { result, pkg -> result.ifEmpty { MyMessageBundle.message("adb.app.started", pkg) } },
    )

    private fun forceStopApp(rawPackage: String) = executePackageAction(
        rawPackage,
        pendingText = { MyMessageBundle.message("adb.app.forceStopping", it) },
        action = { device, pkg -> adb.executeShell(device, AdbShellCommands.forceStop(pkg)) },
        onSuccess = { result, pkg -> result.ifEmpty { MyMessageBundle.message("adb.app.stopped", pkg) } },
    )

    private fun wipeData(rawPackage: String) = executePackageAction(
        rawPackage,
        pendingText = { MyMessageBundle.message("adb.app.clearingData", it) },
        action = { device, pkg -> adb.executeShell(device, AdbShellCommands.clearData(pkg)) },
        onSuccess = { result, _ -> result.ifEmpty { MyMessageBundle.message("adb.app.dataCleared") } },
    )

    private fun uninstallApp(rawPackage: String) = executePackageAction(
        rawPackage,
        pendingText = { MyMessageBundle.message("adb.app.uninstalling", it) },
        action = { device, pkg -> adb.uninstallApp(device, pkg) },
        onSuccess = { result, pkg ->
            if (isUninstallFailure(result)) {
                val trimmed = result.trim()
                val detail = if (isAdbFailure(trimmed)) trimmed.removePrefix(ADB_ERROR_PREFIX).trim() else trimmed
                MyMessageBundle.message("adb.status.failed", detail)
            } else {
                MyMessageBundle.message("adb.app.uninstalled", pkg)
            }
        },
    )

    private fun executePackageAction(
        rawPackage: String,
        pendingText: (String) -> String,
        action: suspend (DeviceInfo, String) -> String,
        onSuccess: (String, String) -> String,
    ) {
        val pkg = rawPackage.trim()
        if (pkg.isEmpty()) {
            view.setStatus(MyMessageBundle.message("adb.app.enterPackage"))
            return
        }
        val device = devices.getCurrentDevice() ?: run {
            view.setStatus(MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        addPackageHistory(pkg)
        packageActionJob?.cancel()
        view.setStatus(pendingText(pkg))
        packageActionJob = launchSafely(
            "package action",
            onError = { view.setStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val result = withContext(ioDispatcher) { action(device, pkg) }
            view.setStatus(onSuccess(result, pkg))
        }
    }

    private fun addPackageHistory(pkg: String) {
        settings.addPackageHistory(pkg)
        view.setPackageHistory(settings.getPackageHistory())
    }

    private fun sendIntent(fields: IntentFields) {
        if (IntentCommandCodec.isEmpty(fields)) {
            view.setIntentStatus(MyMessageBundle.message("adb.intent.nothingToSend"), null)
            return
        }
        val command = IntentCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            view.setIntentStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        settings.addIntentHistory(command)
        intentJob?.cancel()
        view.setIntentStatus(MyMessageBundle.message("adb.intent.sending"), command)
        intentJob = launchSafely(
            "send intent",
            onError = {
                view.setIntentStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                view.setIntentStatus(
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    output
                )
                return@launchSafely
            }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.noOutput")
            val failed = isFailedIntentOutput(output)
            view.setIntentStatus(
                if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary,
                output
            )
        }
    }

    private fun isFailedIntentOutput(output: String): Boolean {
        if (output.isBlank()) return true
        return output.lineSequence().map { it.trim() }.any { line ->
            line.startsWith("Error:", ignoreCase = true) ||
                line.startsWith("Failure", ignoreCase = true) ||
                line.startsWith("Exception", ignoreCase = true) ||
                line.contains("Exception occurred while executing", ignoreCase = true)
        }
    }

    private fun copyIntent(fields: IntentFields) {
        if (IntentCommandCodec.isEmpty(fields)) {
            view.setIntentStatus(MyMessageBundle.message("adb.status.nothingToCopy"), null)
            return
        }
        val command = IntentCommandCodec.build(fields)
        view.copyToClipboard(command)
        view.setIntentStatus(MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showIntentHistory() {
        view.showIntentHistory(settings.getIntentHistory()) { command ->
            view.setIntentFields(IntentCommandCodec.parse(command))
        }
    }

}
