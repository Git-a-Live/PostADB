package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.IntentCommand
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentExtra
import com.gitalive.domain.IntentFields
import com.gitalive.domain.DeeplinkFields
import com.gitalive.model.DeviceInfo
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.AdbToolView
import com.gitalive.ui.view.ApplicationView
import com.gitalive.ui.view.DeviceView
import com.gitalive.ui.view.RemoteView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class PresenterTest {

    private val device = DeviceInfo("serial-1", "Pixel")

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Test
    fun remotePresenterSendsTextAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val history = InputHistoryState()
        val view = FakeRemoteView()
        val presenter = RemoteControlPresenter(
            view, devices, adb, history, AdbToolsSettings(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onTextSend?.invoke("  hello world  ")

        assertEquals(listOf("text:serial-1:hello world"), adb.calls)
        assertEquals(listOf("hello world"), history.getRecords())
        assertEquals(listOf("hello world"), view.history)
        assertEquals(1, view.cleared)
        presenter.detach()
    }

    @Test
    fun remotePresenterResolvesCompletionLabelToKeyCode() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeRemoteView()
        val presenter = RemoteControlPresenter(
            view,
            devices,
            adb,
            InputHistoryState(),
            AdbToolsSettings(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(),
            Dispatchers.Unconfined
        )

        presenter.attach()
        assertEquals(listOf("KEYCODE_BACK (4)"), view.onKeyCompletionQuery?.invoke("back"))
        view.onManualKeySend?.invoke("KEYCODE_BACK (4)")

        assertEquals(listOf("key:serial-1:4"), adb.calls)
        presenter.detach()
    }

    @Test
    fun remotePresenterResolvesManualKeyNameAndRawCode() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeRemoteView()
        val presenter = RemoteControlPresenter(
            view,
            devices,
            adb,
            InputHistoryState(),
            AdbToolsSettings(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(),
            Dispatchers.Unconfined
        )

        presenter.attach()
        view.onManualKeySend?.invoke("BACK")
        view.onManualKeySend?.invoke("KEYCODE_BACK")
        view.onManualKeySend?.invoke("4")
        view.onManualKeySend?.invoke("KEYCODE_UNKNOWN")

        assertEquals(
            listOf("key:serial-1:4", "key:serial-1:4", "key:serial-1:4", "key:serial-1:KEYCODE_UNKNOWN"),
            adb.calls
        )
        presenter.detach()
    }

    @Test
    fun devicePresenterRunsShellCommand() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "hi\n" }
        val settings = AdbToolsSettings()
        val view = FakeDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onCommandRun?.invoke("echo hi")
        assertEquals(listOf("shell:serial-1:echo hi"), adb.calls)
        assertEquals("$ echo hi\nhi", view.lastOutput)
        assertEquals(listOf("echo hi"), settings.getCustomCommandHistory())
        presenter.detach()
    }

    @Test
    fun remotePresenterBuildsDeeplinkAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeRemoteView()
        val presenter = RemoteControlPresenter(
            view, devices, adb, InputHistoryState(), settings, { emptyList() },
            testScope(), Dispatchers.Unconfined
        )

        val fields = DeeplinkFields(
            action = "android.intent.action.VIEW",
            scheme = "demo",
            host = "host",
            path = "p",
            query = "q=1"
        )
        presenter.attach()
        view.onDeeplinkGo?.invoke(fields)
        assertEquals(
            listOf("intent:serial-1:android.intent.action.VIEW:demo://host/p?q=1"),
            adb.calls
        )
        assertEquals(
            "am start -a android.intent.action.VIEW -d \"demo://host/p?q=1\"",
            settings.getDeeplinkHistory().first()
        )
        assertEquals("Finished", view.deeplinkStatus)
        presenter.detach()
    }

    @Test
    fun devicePresenterSavesRunsAndQueriesCustomCommands() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "result-line\n" }
        val settings = AdbToolsSettings()
        val view = FakeDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        assertEquals(emptyList<String>(), view.savedCommands)

        view.onCommandSave?.invoke("  dumpsys battery  ")
        assertEquals(listOf("dumpsys battery"), settings.getCustomCommands())
        assertEquals(listOf("dumpsys battery"), view.savedCommands)
        assertEquals(MyMessageBundle.message("adb.device.customSaved", "dumpsys battery"), view.lastCommandStatus)

        view.onCommandRun?.invoke("dumpsys battery")
        assertEquals(listOf("shell:serial-1:dumpsys battery"), adb.calls)
        assertEquals(listOf("dumpsys battery"), settings.getCustomCommandHistory())
        assertEquals("$ dumpsys battery\nresult-line", view.lastOutput)

        view.onCommandSave?.invoke("dumpsys battery")
        assertEquals(listOf("dumpsys battery"), settings.getCustomCommands())

        assertEquals(listOf("dumpsys battery"), view.onCommandCompletionQuery?.invoke("bat"))
        assertEquals(emptyList<String>(), view.onCommandCompletionQuery?.invoke("wifi"))

        view.onCommandHistory?.invoke()
        assertEquals(listOf("dumpsys battery"), view.lastHistory)
        view.lastPick?.invoke("dumpsys battery")
        assertEquals("dumpsys battery", view.lastCommandInput)

        view.onCommandDelete?.invoke("dumpsys battery")
        assertEquals(emptyList<String>(), settings.getCustomCommands())
        assertEquals(emptyList<String>(), view.savedCommands)

        adb.calls.clear()
        view.onCommandRun?.invoke("adb install -r \"C:/builds/app x.apk\"")
        assertEquals(listOf("raw:serial-1:install -r C:/builds/app x.apk"), adb.calls)
        assertEquals(
            listOf("adb install -r \"C:/builds/app x.apk\"", "dumpsys battery"),
            settings.getCustomCommandHistory()
        )
        presenter.detach()
    }

    @Test
    fun devicePresenterPushesFileAndReportsStatus() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )
        val localFile = Files.createTempFile("adbtools-push-", ".txt").toFile()
        try {
            presenter.attach()

            view.onPushFile?.invoke(localFile.absolutePath, "/sdcard/Download/")
            val target = "/sdcard/Download/${localFile.name}"
            assertEquals(
                listOf("push:serial-1:${localFile.absolutePath}:$target"), adb.calls
            )
            assertEquals(
                MyMessageBundle.message("adb.device.pushComplete", target),
                view.lastTransferStatus
            )
            assertEquals("1 file pushed", view.lastTransferTooltip)

            view.onPushFile?.invoke("/no/such/file.bin", "/sdcard/")
            assertEquals(
                MyMessageBundle.message("adb.device.pushNoFile", "/no/such/file.bin"),
                view.lastTransferStatus
            )

            adb.pushOutput = "adb: error: failed to copy 'x' to '/sdcard/x': Permission denied"
            view.onPushFile?.invoke(localFile.absolutePath, "/sdcard")
            assertEquals(
                MyMessageBundle.message("adb.device.pushFailed", adb.pushOutput),
                view.lastTransferStatus
            )
            presenter.detach()
        } finally {
            localFile.delete()
        }
    }

    @Test
    fun applicationPresenterSendsIntentAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "Broadcasting: Intent { act=com.example.ACTION }\nBroadcast completed: result=0\n"
        }
        val settings = AdbToolsSettings()
        val view = FakeApplicationView()
        val presenter = ApplicationPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )

        val fields = IntentFields(
            command = IntentCommand.BROADCAST,
            action = "com.example.ACTION",
            data = "x",
            extras = listOf(IntentExtra("--es", "key", "value"))
        )
        presenter.attach()
        view.onIntentSend?.invoke(fields)

        val command = IntentCommandCodec.build(fields)
        assertEquals(listOf("shell:serial-1:$command"), adb.calls)
        assertEquals("Broadcast completed: result=0", view.lastIntentStatus)
        assertEquals(command, settings.getIntentHistory().first())
        presenter.detach()
    }

    @Test
    fun applicationPresenterReportsFailedStartIntent() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "Starting: Intent { act=com.example.ACTION }\nError: Activity not started, unable to resolve Intent\n"
        }
        val settings = AdbToolsSettings()
        val view = FakeApplicationView()
        val presenter = ApplicationPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )

        val fields = IntentFields(command = IntentCommand.START, action = "com.example.ACTION")
        presenter.attach()
        view.onIntentSend?.invoke(fields)

        val command = IntentCommandCodec.build(fields)
        assertEquals("am start -a com.example.ACTION", command)
        assertEquals(
            MyMessageBundle.message("adb.status.failed", "Error: Activity not started, unable to resolve Intent"),
            view.lastIntentStatus
        )
        presenter.detach()
    }

    @Test
    fun applicationPresenterRejectsAabWithGuidance() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeApplicationView()
        val presenter = ApplicationPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onInstall?.invoke("C:/builds/app.aab")

        assertEquals(
            MyMessageBundle.message("adb.app.aabNotInstallable"),
            view.lastInstallStatus
        )
        assertEquals(emptyList<String>(), adb.calls)
        presenter.detach()
    }

    @Test
    fun devicePresenterListsDirectoriesAndMapsErrors() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Download/\nDCIM/\nnotes.txt\n" }
        val view = FakeDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, AdbToolsSettings(), testScope(), Dispatchers.Unconfined
        )
        presenter.attach()

        var listing: DeviceDirectoryListing? = null
        view.onListDirectories?.invoke("/sdcard/storage") { listing = it }
        assertEquals(listOf("shell:serial-1:ls -1p '/sdcard/storage'"), adb.calls)
        assertEquals(listOf("DCIM", "Download"), listing?.directories)
        assertNull(listing?.error)

        adb.shellOutput = "ls: /data: Permission denied"
        view.onListDirectories?.invoke("/data") { listing = it }
        assertEquals(
            listOf("shell:serial-1:ls -1p '/sdcard/storage'", "shell:serial-1:ls -1p '/data'"),
            adb.calls
        )
        assertEquals("ls: /data: Permission denied", listing?.error)

        val noDeviceView = FakeDeviceView()
        val noDevicePresenter = DevicePresenter(
            noDeviceView, FakeDeviceRegistry(device), adb, AdbToolsSettings(),
            testScope(), Dispatchers.Unconfined
        )
        noDevicePresenter.attach()
        var noDeviceListing: DeviceDirectoryListing? = null
        noDeviceView.onListDirectories?.invoke("/sdcard") { noDeviceListing = it }
        assertEquals(MyMessageBundle.message("adb.status.noDevice"), noDeviceListing?.error)

        view.onCancelDirectoryListings?.invoke()
        noDevicePresenter.detach()
        presenter.detach()
        assertNull(noDeviceView.onListDirectories)
        assertNull(view.onCancelDirectoryListings)
    }

    @Test
    fun applicationPresenterLoadsPackagesAndUpdatesList() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "package:com.b\npackage:com.a\n" }
        val view = FakeApplicationView()
        val presenter = ApplicationPresenter(
            view, devices, adb, AdbToolsSettings(), testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onLoadPackages?.invoke()

        assertEquals(listOf("com.a", "com.b"), view.loadedPackages)
        assertEquals(MyMessageBundle.message("adb.app.foundPackages", 2), view.lastStatus)
        presenter.detach()
    }

    @Test
    fun adbToolPresenterSelectsFirstDeviceAndUnregistersOnDetach() {
        val second = DeviceInfo("serial-2", "Tablet")
        val devices = FakeDeviceRegistry(device, second)
        val view = FakeToolView()
        val presenter = AdbToolPresenter(view, devices, testScope(), Dispatchers.Unconfined)

        presenter.attach()
        assertEquals(listOf(device, second), view.renderedDevices)
        assertEquals(device, view.selectedDevice)
        assertEquals(1, devices.listenerCount())

        view.onDeviceSelected?.invoke(second)
        assertEquals(second, devices.getCurrentDevice())

        presenter.detach()
        assertEquals(0, devices.listenerCount())
        presenter.detach()
    }

    private class FakeDeviceRegistry(vararg initial: DeviceInfo) : DeviceRegistry {
        private val devices = initial.toMutableList()
        private val listeners = mutableListOf<(List<DeviceInfo>) -> Unit>()
        private var current: DeviceInfo? = null

        override fun getDevices(): List<DeviceInfo> = devices

        override fun getCurrentDevice(): DeviceInfo? = current

        override fun selectDevice(device: DeviceInfo?) {
            current = device
        }

        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
            listeners += listener
        }

        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
            listeners -= listener
        }

        override suspend fun connectTcp(ip: String): String = ""

        fun listenerCount(): Int = listeners.size
    }

    private class FakeAdb : AdbCommands {
        val calls = mutableListOf<String>()
        var shellOutput = ""
        var installOutput = "Success"

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            calls += "shell:${device.serial}:$command"
            return shellOutput
        }

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String) {
            calls += "key:${device.serial}:$key"
        }

        override suspend fun sendText(device: DeviceInfo, text: String) {
            calls += "text:${device.serial}:$text"
        }

        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String): String {
            calls += "intent:${device.serial}:$action:$uri"
            return "Finished"
        }

        override suspend fun uninstallApp(device: DeviceInfo, packageName: String) {
            calls += "uninstall:${device.serial}:$packageName"
        }

        override suspend fun reboot(device: DeviceInfo): String {
            calls += "reboot:${device.serial}"
            return ""
        }

        override suspend fun installApk(device: DeviceInfo, apkPath: String): String {
            calls += "install:${device.serial}:$apkPath"
            return installOutput
        }

        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>): String {
            calls += "install-multiple:${device.serial}:${apkPaths.joinToString(",")}"
            return installOutput
        }

        var pushOutput = "1 file pushed"
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String): String {
            calls += "push:${device.serial}:$localPath:$remotePath"
            return pushOutput
        }

        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>): String {
            calls += "raw:${device.serial}:${args.joinToString(" ")}"
            return shellOutput
        }
    }

    private class FakeRemoteView : RemoteView {
        override var onKeyClick: ((Int) -> Unit)? = null
        override var onManualKeySend: ((String) -> Unit)? = null
        override var onTextSend: ((String) -> Unit)? = null
        override var onKeyCompletionQuery: ((String) -> List<String>)? = null
        override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
        override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
        override var onDeeplinkHistory: (() -> Unit)? = null
        val history = mutableListOf<String>()
        var cleared = 0
        var deeplinkStatus = ""

        override fun showHistory(records: List<String>) {
            history.clear()
            history.addAll(records)
        }

        override fun clearTextInput() {
            cleared++
        }

        override fun setDeeplinkStatus(message: String, tooltip: String?) {
            deeplinkStatus = message
        }

        override fun setDeeplinkFields(fields: DeeplinkFields) = Unit

        override fun copyToClipboard(text: String) = Unit

        override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) = Unit
    }

    private class FakeDeviceView : DeviceView {
        override var onQuickCommand: ((String) -> Unit)? = null
        override var onReboot: (() -> Unit)? = null
        override var onCommandRun: ((String) -> Unit)? = null
        override var onCommandSave: ((String) -> Unit)? = null
        override var onCommandDelete: ((String) -> Unit)? = null
        override var onCommandHistory: (() -> Unit)? = null
        override var onCommandCompletionQuery: ((String) -> List<String>)? = null
        override var onPushFile: ((String, String) -> Unit)? = null
        override var onListDirectories: ((String, (DeviceDirectoryListing) -> Unit) -> Unit)? = null
        override var onCancelDirectoryListings: (() -> Unit)? = null
        var lastOutput = ""
        var savedCommands: List<String> = emptyList()
        var lastCommandStatus = ""
        var lastCommandInput = ""
        var lastTransferStatus = ""
        var lastTransferTooltip: String? = null
        var lastHistory: List<String> = emptyList()
        var lastPick: ((String) -> Unit)? = null

        override fun setOutput(text: String) {
            lastOutput = text
        }

        override fun setCustomCommands(commands: List<String>) {
            savedCommands = commands
        }

        override fun setCommandStatus(message: String) {
            lastCommandStatus = message
        }

        override fun setCommandInput(text: String) {
            lastCommandInput = text
        }

        override fun setTransferStatus(message: String, tooltip: String?) {
            lastTransferStatus = message
            lastTransferTooltip = tooltip
        }

        override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) {
            lastHistory = history
            lastPick = onPick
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
        var lastStatus = ""
        var lastIntentStatus = ""
        var lastInstallStatus = ""
        val loadedPackages = mutableListOf<String>()

        override fun setInstallStatus(message: String, tooltip: String?) {
            lastInstallStatus = message
        }

        override fun setStatus(message: String) {
            lastStatus = message
        }

        override fun setPackages(packages: List<String>) {
            loadedPackages += packages
        }

        override fun clearPackages() {
            loadedPackages.clear()
        }

        override fun setPackageHistory(history: List<String>) = Unit

        override fun setIntentStatus(message: String, tooltip: String?) {
            lastIntentStatus = message
        }

        override fun setIntentFields(fields: IntentFields) = Unit

        override fun copyToClipboard(text: String) = Unit

        override fun showIntentHistory(history: List<String>, onPick: (String) -> Unit) = Unit
    }

    private class FakeToolView : AdbToolView {
        override var onDeviceSelected: ((DeviceInfo?) -> Unit)? = null
        var renderedDevices: List<DeviceInfo> = emptyList()
        var selectedDevice: DeviceInfo? = null

        override fun renderDevices(devices: List<DeviceInfo>, selected: DeviceInfo?) {
            renderedDevices = devices
            selectedDevice = selected
        }
    }
}
