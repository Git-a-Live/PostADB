package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.IntentFields
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.ApplicationView
import com.gitalive.ui.view.DeviceView
import com.gitalive.ui.view.RemoteView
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

    private fun singleThreadDispatcher() =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "Test-ADB-Queue").apply { isDaemon = true }
        }.asCoroutineDispatcher()

    @Test
    fun repeatedLoadPackagesDiscardsStaleResult() {
        val io = singleThreadDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val devices = SimpleDeviceRegistry(device).apply { selectDevice(device) }
            val adb = BlockingPackagesAdb()
            val view = FakeApplicationView()
            val presenter = ApplicationPresenter(
                view, devices, adb, AdbToolsSettings(), scope, io
            )

            presenter.attach()
            view.onLoadPackages?.invoke()
            assertTrue(adb.firstEntered.await(5, TimeUnit.SECONDS))
            view.onLoadPackages?.invoke()
            adb.releaseFirst.countDown()

            assertTrue(view.foundLatch.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("fresh"), view.loadedPackages)
            assertEquals(MyMessageBundle.message("adb.app.foundPackages", 1), view.lastStatus)
            presenter.detach()
        } finally {
            io.close()
            scope.cancel()
        }
    }

    @Test
    fun keyEventsKeepSubmissionOrderOnSerializedDispatcher() {
        val io = singleThreadDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val devices = SimpleDeviceRegistry(device).apply { selectDevice(device) }
            val adb = RecordingAdb(expectedCalls = 3)
            val view = FakeDeviceView()
            val presenter = DevicePresenter(
                view, devices, adb, InputHistoryState(), { emptyList() }, scope, io
            )

            presenter.attach()
            view.onKeyClick?.invoke(4)
            view.onKeyClick?.invoke(3)
            view.onKeyClick?.invoke(24)

            assertTrue(adb.allDone.await(5, TimeUnit.SECONDS))
            assertEquals(
                listOf("key:serial-1:4", "key:serial-1:3", "key:serial-1:24"),
                adb.calls.toList()
            )
            presenter.detach()
        } finally {
            io.close()
            scope.cancel()
        }
    }

    @Test
    fun newCustomCommandCancelsPreviousCommand() {
        val io = singleThreadDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val devices = SimpleDeviceRegistry(device).apply { selectDevice(device) }
            val adb = BlockingCommandAdb()
            val view = FakeRemoteView()
            val presenter = RemoteControlPresenter(
                view, devices, adb, AdbToolsSettings(), scope, io
            )

            presenter.attach()
            view.onCommandRun?.invoke("slow")
            assertTrue(adb.firstEntered.await(5, TimeUnit.SECONDS))
            view.onCommandRun?.invoke("fast")
            adb.releaseFirst.countDown()

            assertTrue(view.freshOutput.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("slow", "fast"), adb.commands.toList())
            assertFalse(
                "Cancelled command must not publish its output",
                view.outputs.any { it.contains("stale") }
            )
            assertEquals("$ fast\nfresh", view.outputs.last())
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
    }

    private class BlockingPackagesAdb : AdbCommands {
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        private val callCount = AtomicInteger(0)

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            return if (callCount.incrementAndGet() == 1) {
                firstEntered.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
                "package:stale"
            } else {
                "package:fresh"
            }
        }

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String) = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = "Success"
        override suspend fun reboot(device: DeviceInfo) = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String) = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>) = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String) = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>) = ""
    }

    private class BlockingCommandAdb : AdbCommands {
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val commands: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            commands += command
            return if (command == "slow") {
                firstEntered.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
                "stale"
            } else {
                "fresh"
            }
        }

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String) = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = "Success"
        override suspend fun reboot(device: DeviceInfo) = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String) = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>) = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String) = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>) = ""
    }

    private class FakeDeviceView : DeviceView {
        override var onQuickCommand: ((String) -> Unit)? = null
        override var onReboot: (() -> Unit)? = null
        override var onPushFile: ((String, String) -> Unit)? = null
        override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
        override var onCancelDirectoryListings: (() -> Unit)? = null
        override var onKeyClick: ((Int) -> Unit)? = null
        override var onManualKeySend: ((String) -> Unit)? = null
        override var onTextSend: ((String) -> Unit)? = null
        override var onKeyCompletionQuery: ((String) -> List<String>)? = null

        override fun setQuickCommandStatus(message: String, tooltip: String?) = Unit
        override fun setTransferStatus(message: String, tooltip: String?) = Unit
        override fun showHistory(records: List<String>) = Unit
        override fun clearTextInput() = Unit
    }

    private class RecordingAdb(private val expectedCalls: Int) : AdbCommands {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val allDone = CountDownLatch(1)

        private fun record(call: String) {
            calls += call
            if (calls.size >= expectedCalls) allDone.countDown()
        }

        override suspend fun executeShell(device: DeviceInfo, command: String): String = ""
        override suspend fun sendKeyEvent(device: DeviceInfo, key: String): String {
            record("key:${device.serial}:$key")
            return ""
        }
        override suspend fun sendText(device: DeviceInfo, text: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String) = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = "Success"
        override suspend fun reboot(device: DeviceInfo) = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String) = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>) = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String) = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>) = ""
    }

    private class FakeRemoteView : RemoteView {
        override var onDeeplinkGo: ((com.gitalive.domain.DeeplinkFields) -> Unit)? = null
        override var onDeeplinkCopy: ((com.gitalive.domain.DeeplinkFields) -> Unit)? = null
        override var onDeeplinkHistory: (() -> Unit)? = null
        override var onMonkeyRun: ((com.gitalive.domain.MonkeyFields) -> Unit)? = null
        override var onMonkeyStop: (() -> Unit)? = null
        override var onMonkeyCopy: ((com.gitalive.domain.MonkeyFields) -> Unit)? = null
        override var onMonkeyHistory: (() -> Unit)? = null
        override var onCommandRun: ((String) -> Unit)? = null
        override var onCommandSave: ((String) -> Unit)? = null
        override var onCommandDelete: ((String) -> Unit)? = null
        override var onCommandHistory: (() -> Unit)? = null
        override var onCommandCompletionQuery: ((String) -> List<String>)? = null
        val outputs: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val freshOutput = CountDownLatch(1)

        override fun setDeeplinkStatus(message: String, tooltip: String?) = Unit
        override fun setDeeplinkFields(fields: com.gitalive.domain.DeeplinkFields) = Unit
        override fun setMonkeyStatus(message: String, tooltip: String?) = Unit
        override fun setMonkeyFields(fields: com.gitalive.domain.MonkeyFields) = Unit
        override fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean) = Unit
        override fun copyToClipboard(text: String) = Unit
        override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) = Unit
        override fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit) = Unit
        override fun showCommandHistory(history: List<String>, onPick: (String) -> Unit) = Unit
        override fun setCustomCommands(commands: List<String>) = Unit
        override fun setCommandStatus(message: String) = Unit
        override fun setCommandInput(text: String) = Unit
        override fun setOutput(text: String) {
            outputs += text
            if (text.contains("fresh")) freshOutput.countDown()
        }
    }

    private class FakeApplicationView : ApplicationView {
        override var onInstall: ((String) -> Unit)? = null
        override var onLoadPackages: (() -> Unit)? = null
        override var onStartApp: ((String) -> Unit)? = null
        override var onForceStopApp: ((String) -> Unit)? = null
        override var onWipeData: ((String) -> Unit)? = null
        override var onUninstallApp: ((String) -> Unit)? = null
        override var onIntentSend: ((IntentFields) -> Unit)? = null
        override var onIntentCopy: ((IntentFields) -> Unit)? = null
        override var onIntentHistory: (() -> Unit)? = null

        val loadedPackages = mutableListOf<String>()
        var lastStatus = ""
        val foundLatch = CountDownLatch(1)

        override fun setInstallStatus(message: String, tooltip: String?) = Unit
        override fun setStatus(message: String) {
            lastStatus = message
            if (message == MyMessageBundle.message("adb.app.foundPackages", 1)) foundLatch.countDown()
        }
        override fun setPackages(packages: List<String>) {
            loadedPackages += packages
        }
        override fun clearPackages() {
            loadedPackages.clear()
        }
        override fun setPackageHistory(history: List<String>) = Unit
        override fun setIntentStatus(message: String, tooltip: String?) = Unit
        override fun setIntentFields(fields: IntentFields) = Unit
        override fun copyToClipboard(text: String) = Unit
        override fun showIntentHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    }
}
