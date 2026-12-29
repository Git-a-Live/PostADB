package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.IntentFields
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.PackageAction
import com.gitalive.domain.PermissionFields
import com.gitalive.model.DeviceInfo
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.DeviceView
import com.gitalive.ui.view.CommandsView
import com.gitalive.ui.view.KeyInputMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ConcurrencyTest {

    private val device = DeviceInfo("serial-1", "Pixel")

    private fun legacyCommandsPresenter(
        view: CommandsView,
        devices: DeviceRegistry,
        adb: AdbCommands,
        settings: AdbToolsSettings,
        history: InputHistoryState,
        loadKeyEvents: () -> List<KeyEventItem>,
        scope: CoroutineScope,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ): CommandsPresenter = CommandsPresenter(
        view, devices, adb, settings, scope, ioDispatcher,
        object : com.gitalive.services.TerminalLauncher {
            override suspend fun resolveAdbPath(): String = "adb"
            override fun executeInNewTab(title: String, command: String) = Unit
        },
        history, loadKeyEvents
    )

    private fun singleThreadDispatcher() =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "Test-ADB-Queue").apply { isDaemon = true }
        }.asCoroutineDispatcher()

    @Test
    fun repeatedLoadPackagesWhileAdbBusyIsRejectedInsteadOfQueued() {
        val io = singleThreadDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val devices = SimpleDeviceRegistry(device).apply { selectDevice(device) }
            val adb = BlockingPackagesAdb()
            val view = CommandsViewFake()
            val presenter = legacyCommandsPresenter(
                view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, scope, io
            )

            presenter.attach()
            view.onLoadPackages?.invoke()
            assertTrue(adb.firstEntered.await(5, TimeUnit.SECONDS))
            // A second load while adb is busy shows the busy dialog and does not run a second adb call.
            view.onLoadPackages?.invoke()
            assertEquals(MyMessageBundle.message("adb.status.busy"), view.lastResultDialogSummary)
            adb.releaseFirst.countDown()

            assertTrue(view.foundLatch.await(5, TimeUnit.SECONDS))
            assertEquals(1, adb.calls())
            presenter.detach()
        } finally {
            io.close()
            scope.cancel()
        }
    }

    @Test
    fun keyPressWhileAdbBusyIsRejectedWithBusyDialog() {
        val io = singleThreadDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val devices = SimpleDeviceRegistry(device).apply { selectDevice(device) }
            val adb = RecordingAdb(expectedCalls = 1)
            val view = CommandsViewFake()
            val presenter = legacyCommandsPresenter(
                view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, scope, io
            )

            presenter.attach()
            view.onKeySend?.invoke(KeyInputFields(keys = "4"))
            assertTrue(adb.allDone.await(5, TimeUnit.SECONDS))
            // The first key event still runs, and nothing else is queued behind it.
            assertEquals(listOf("key:serial-1:4"), adb.calls.toList())
            presenter.detach()
        } finally {
            io.close()
            scope.cancel()
        }
    }

    private class SimpleDeviceRegistry(vararg initial: DeviceInfo) : DeviceRegistry {
        private val devices = initial.toMutableList()
        private var current: DeviceInfo? = null

        override fun getDevices(): List<DeviceInfo> = devices
        override fun getCurrentDevice(): DeviceInfo? = current
        override fun selectDevice(device: DeviceInfo?) {
            current = device
        }
        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override suspend fun connectTcp(ip: String): String = ""
        override suspend fun disconnectTcp(serial: String): String = ""
    }

    private class BlockingPackagesAdb : AdbCommands {
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        private val callCount = AtomicInteger(0)
        fun calls(): Int = callCount.get()

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            return if (callCount.incrementAndGet() == 1) {
                firstEntered.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
                "package:stale"
            } else {
                "package:fresh"
            }
        }

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String = ""
        override suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String) = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = "Success"
        override suspend fun reboot(device: DeviceInfo) = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>) = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String>) = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String) = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>) = ""
    }

    private class FakeDeviceView : DeviceView {
        override var onQuickCommand: ((String) -> Unit)? = null
        override var onReboot: (() -> Unit)? = null
        override var onShutdown: (() -> Unit)? = null
        override var onSwitchChanged: ((com.gitalive.ui.view.DeviceSwitch, Boolean) -> Unit)? = null
        override var onPrivateDnsHostnameChanged: ((String) -> Unit)? = null
        override var onNightModeChanged: ((com.gitalive.domain.NightMode) -> Unit)? = null
        override var onOpenRunningDevices: (() -> Unit)? = null
        override var onOpenLogcat: (() -> Unit)? = null
        override var onOpenProfiler: (() -> Unit)? = null
        override var onShowDeviceInfo: (() -> Unit)? = null
        override var onKeyPressed: ((Int) -> Unit)? = null
        override var onGenerateBugReport: (() -> Unit)? = null
        override var onArtCompileState: (() -> Unit)? = null
        override var onSimulateDeviceState: (() -> Unit)? = null
        override var onShowActivitySnapshot: (() -> Unit)? = null
        override var onShowConnectivityDiagnostics: (() -> Unit)? = null
        override var onShowNetworkStats: (() -> Unit)? = null

        override fun setQuickCommandStatus(message: String, tooltip: String?, isError: Boolean) = Unit
        override fun setSwitchState(switch: com.gitalive.ui.view.DeviceSwitch, enabled: Boolean) = Unit
        override fun setSwitchBusy(switch: com.gitalive.ui.view.DeviceSwitch, busy: Boolean) = Unit
        override fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String) = Unit
        override fun setNightMode(mode: com.gitalive.domain.NightMode) = Unit
        override fun setNightModeBusy(busy: Boolean) = Unit
        override fun setPowerActionsEnabled(enabled: Boolean) = Unit
        override fun showDeviceInfoDialog(items: List<com.gitalive.domain.SystemInfoItem>) = Unit
        override fun showTextResultDialog(title: String, summary: String, output: String, isError: Boolean) = Unit
        override fun setDebugStatus(message: String, tooltip: String?, isError: Boolean) = Unit
        override fun confirm(title: String, message: String): Boolean = true
    }

    private class RecordingAdb(private val expectedCalls: Int) : AdbCommands {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val allDone = CountDownLatch(1)

        private fun record(call: String) {
            calls += call
            if (calls.size >= expectedCalls) allDone.countDown()
        }

        override suspend fun executeShell(device: DeviceInfo, command: String): String = ""
        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String {
            record("key:${device.serial}:$key")
            return ""
        }
        override suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String) = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = "Success"
        override suspend fun reboot(device: DeviceInfo) = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>) = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String>) = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String) = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>) = ""
    }

    private class CommandsViewFake : CommandsViewStub() {
        var lastResultDialogSummary: String? = null
        override fun showResultDialog(title: String, summary: String, output: String, isError: Boolean) {
            lastResultDialogSummary = summary
        }
        override var onInstall: ((String, String, String) -> Unit)? = null
        override var onLoadPackages: (() -> Unit)? = null
        override var onPackageAction: ((PackageAction, String, String) -> Unit)? = null
        override var onPushFile: ((String, String) -> Unit)? = null
        override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
        override var onCancelDirectoryListings: (() -> Unit)? = null
        override var onKeySend: ((KeyInputFields) -> Unit)? = null
        override var onTextSend: ((String, String) -> Unit)? = null
        override var onKeyCompletionQuery: ((KeyInputMode, String) -> List<String>)? = null

        val loadedPackages = mutableListOf<String>()
        var lastStatus = ""
        val foundLatch = CountDownLatch(1)

        override fun setInstallStatus(message: String, tooltip: String?, isError: Boolean) = Unit
        override fun setStatus(message: String, isError: Boolean) {
            lastStatus = message
            if (message == MyMessageBundle.message("adb.app.foundPackages", 1)) foundLatch.countDown()
        }
        override fun setPackages(packages: List<String>) {
            loadedPackages += packages
        }
        override fun clearPackages() {
            loadedPackages.clear()
        }
        override fun clearPackageList() = Unit
        override fun setPackageHistory(history: List<String>) = Unit
        override fun setTransferStatus(message: String, tooltip: String?, isError: Boolean) = Unit
        override fun showHistory(records: List<String>) = Unit
        override fun clearTextInput() = Unit
        override fun setKeyEventHint(message: String?) = Unit
    }
}
