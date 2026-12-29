package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentBind
import com.gitalive.domain.ContentCommand
import com.gitalive.domain.ContentCommandCodec
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.DeeplinkQueryParam
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.InputFields
import com.gitalive.domain.InputGesture
import com.gitalive.domain.InstallOption
import com.gitalive.domain.IntentCommand
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.IntentExtra
import com.gitalive.domain.IntentFields
import com.gitalive.domain.KeyInputFields
import com.gitalive.domain.KeyEventOption
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PackageAction
import com.gitalive.domain.PermissionAction
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.SettingsAction
import com.gitalive.domain.SettingsFields
import com.gitalive.domain.SettingsNamespace
import com.gitalive.domain.WmAction
import com.gitalive.domain.WmCommandType
import com.gitalive.domain.WmFields
import com.gitalive.model.DeviceInfo
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbProcessRunner
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.AdbToolView
import com.gitalive.ui.view.CommandsView
import com.gitalive.ui.view.DeviceView
import com.gitalive.ui.view.KeyInputMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PresenterTest {

    private val device = DeviceInfo("serial-1", "Pixel")

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun legacyCommandsPresenter(
        view: CommandsView,
        devices: DeviceRegistry,
        adb: AdbCommands,
        settings: AdbToolsSettings,
        history: InputHistoryState,
        loadKeyEvents: () -> List<KeyEventItem>,
        scope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher,
    ): CommandsPresenter = CommandsPresenter(
        view, devices, adb, settings, scope, ioDispatcher, FakeTerminalLauncher(), history, loadKeyEvents
    )

    @Test
    fun devicePresenterSendsTextAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val history = InputHistoryState()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), history, { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onTextSend?.invoke("  hello world  ", "")

        assertEquals(listOf("text:serial-1:hello world"), adb.calls)
        assertEquals(listOf("hello world"), history.getRecords())
        assertEquals(listOf("hello world"), view.history)
        assertEquals(1, view.cleared)

        adb.calls.clear()
        view.onTextSend?.invoke("second", "2")
        assertEquals(listOf("text:serial-1:-d 2 second"), adb.calls)
        presenter.detach()
    }

    @Test
    fun devicePresenterRoutesQuickCommandsThroughAdbParsing() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "restarting adbd as root" }
        val view = FakeQuickDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        adb.calls.clear()
        view.onQuickCommand?.invoke("adb root")
        view.onQuickCommand?.invoke("svc wifi enable")
        assertEquals(listOf("raw:serial-1:root", "shell:serial-1:svc wifi enable"), adb.calls)
        assertEquals("restarting adbd as root", view.lastQuickStatus)
        assertEquals("restarting adbd as root", view.lastQuickTooltip)
        presenter.detach()
    }

    @Test
    fun devicePresenterReportsQuickCommandFailureAndFirstOutputLine() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "ERROR: adb exited with code 1: adbd cannot run as root in production builds"
        }
        val view = FakeQuickDeviceView()
        val presenter = DevicePresenter(
            view, devices, adb, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onQuickCommand?.invoke("adb root")
        assertEquals(
            MyMessageBundle.message(
                "adb.status.failed",
                "adb exited with code 1: adbd cannot run as root in production builds"
            ),
            view.lastQuickStatus
        )
        assertEquals(adb.shellOutput, view.lastQuickTooltip)

        adb.shellOutput = "remount succeeded\nsecond line"
        view.onQuickCommand?.invoke("adb remount")
        assertEquals("remount succeeded", view.lastQuickStatus)
        assertEquals("remount succeeded\nsecond line", view.lastQuickTooltip)
        presenter.detach()
    }

    @Test
    fun devicePresenterResolvesCompletionLabelToKeyCode() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view,
            devices,
            adb,
            AdbToolsSettings(),
            InputHistoryState(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(),
            Dispatchers.Unconfined
        )

        presenter.attach()
        assertEquals(listOf("KEYCODE_BACK (4)"), view.onKeyCompletionQuery?.invoke(KeyInputMode.SINGLE, "back"))
        assertEquals(listOf("KEYCODE_BACK"), view.onKeyCompletionQuery?.invoke(KeyInputMode.COMBINATION, "back"))
        view.onKeySend?.invoke(KeyInputFields(keys = "KEYCODE_BACK (4)"))

        assertEquals(listOf("key:serial-1:4"), adb.calls)
        presenter.detach()
    }

    @Test
    fun devicePresenterResolvesManualKeyNameAndRawCode() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view,
            devices,
            adb,
            AdbToolsSettings(),
            InputHistoryState(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(),
            Dispatchers.Unconfined
        )

        presenter.attach()
        view.onKeySend?.invoke(KeyInputFields(keys = "BACK"))
        view.onKeySend?.invoke(KeyInputFields(keys = "KEYCODE_BACK"))
        view.onKeySend?.invoke(KeyInputFields(keys = "4"))
        view.onKeySend?.invoke(KeyInputFields(keys = "KEYCODE_UNKNOWN"))

        assertEquals(
            listOf("key:serial-1:4", "key:serial-1:4", "key:serial-1:4", "key:serial-1:KEYCODE_UNKNOWN"),
            adb.calls
        )
        presenter.detach()
    }

    @Test
    fun commandsPresenterCopiesKeyCommandAndRecordsKeyHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, settings, InputHistoryState(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onKeyCopy?.invoke(
            KeyInputFields(
                keys = "BACK",
                delayMs = "100",
                displayId = "2",
                options = setOf(KeyEventOption.ASYNC)
            )
        )
        assertEquals("input -d 2 keyevent --async --delay 100 4", view.copiedText)

        view.onKeySend?.invoke(KeyInputFields(keys = "BACK"))
        assertEquals(listOf("key:serial-1:4"), adb.calls)
        assertEquals(listOf("input keyevent 4"), settings.getKeyHistory())

        view.onKeyHistory?.invoke()
        assertEquals(listOf("input keyevent 4"), view.lastKeyHistory)
        view.lastKeyPick?.invoke("input keyevent 4")
        assertEquals(KeyInputFields(keys = "4"), view.appliedKeyFields)

        view.onKeyCopy?.invoke(KeyInputFields(keys = "  "))
        assertEquals(MyMessageBundle.message("adb.status.nothingToCopy"), view.lastResult?.summary)
        presenter.detach()
    }

    @Test
    fun remotePresenterBuildsDeeplinkAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Finished" }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        val fields = DeeplinkFields(
            action = "android.intent.action.VIEW",
            scheme = "demo",
            host = "host",
            path = "p",
            queryParams = listOf(DeeplinkQueryParam("q", "1"))
        )
        presenter.attach()
        view.onDeeplinkGo?.invoke(fields)
        assertEquals(
            listOf("shell:serial-1:am start -a android.intent.action.VIEW -d \"demo://host/p?q=1\""),
            adb.calls
        )
        assertEquals(
            "am start -a android.intent.action.VIEW -d \"demo://host/p?q=1\"",
            settings.getDeeplinkHistory().first()
        )
        assertEquals("Finished", view.lastResult?.summary)
        presenter.detach()
    }

    @Test
    fun remotePresenterExecutesDeeplinkDisplayAndExtraOptions() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Status: ok" }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        val fields = DeeplinkFields(
            action = "android.intent.action.VIEW",
            scheme = "demo",
            host = "host",
            path = "p",
            displayId = "2",
            extraOptions = "-p com.example.app -f 0x10000000"
        )
        presenter.attach()
        view.onDeeplinkGo?.invoke(fields)
        assertEquals(
            listOf(
                "shell:serial-1:am start -a android.intent.action.VIEW --display 2 " +
                    "-d \"demo://host/p\" -p com.example.app -f 0x10000000"
            ),
            adb.calls
        )
        assertEquals("Status: ok", view.lastResult?.summary)
        presenter.detach()
    }

    @Test
    fun remotePresenterBuildsMonkeyCommandAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Events injected: 500\n** Monkey finished" }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        val fields = MonkeyFields(
            packageName = "com.example.app",
            eventCount = "500",
            seed = "42",
            throttle = "100",
            verbosity = 1,
            ignoreCrashes = true,
        )
        presenter.attach()
        view.onMonkeyRun?.invoke(fields)
        val command = "monkey -p com.example.app -s 42 --throttle 100 -v --ignore-crashes 500"
        assertEquals(listOf("shell:serial-1:$command"), adb.calls)
        assertEquals(AdbProcessRunner.Timeouts.MONKEY_SECONDS, adb.lastShellTimeout)
        assertEquals(command, settings.getMonkeyHistory().first())
        assertEquals(MyMessageBundle.message("adb.monkey.finished"), view.lastResult?.summary)
        presenter.detach()
    }

    @Test
    fun remotePresenterAppliesMonkeyDefaultFlagsOnAttach() {
        val settings = AdbToolsSettings().apply {
            setMonkeyDefaultIgnoreCrashes(true)
            setMonkeyDefaultIgnoreTimeouts(false)
        }
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, FakeDeviceRegistry(device), FakeAdb(), settings,
            testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        assertTrue(view.defaultIgnoreCrashes)
        assertFalse(view.defaultIgnoreTimeouts)
        presenter.detach()
    }

    @Test
    fun remotePresenterStopsAndCopiesMonkeyAndRejectsEmptyCount() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "killall: monkey: no process killed" }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        view.onMonkeyStop?.invoke()
        assertEquals(listOf("shell:serial-1:killall monkey"), adb.calls)
        assertEquals(MyMessageBundle.message("adb.monkey.stopped"), view.lastResult?.summary)

        view.onMonkeyCopy?.invoke(MonkeyFields(eventCount = "100"))
        assertEquals("monkey -v 100", view.copiedText)

        view.onMonkeyRun?.invoke(MonkeyFields())
        assertEquals(MyMessageBundle.message("adb.monkey.nothingToRun"), view.lastResult?.summary)
        assertEquals(1, adb.calls.size)
        presenter.detach()
    }

    @Test
    fun contentBindTypeLabelsRoundTripThroughLocalizedNames() {
        val integerLabel = "Integer"
        assertEquals("i", ContentCommandCodec.bindTypeFromLabel("$integerLabel：i"))
        assertEquals("i", ContentCommandCodec.bindTypeFromLabel("Entier：i"))
        assertEquals("s", ContentCommandCodec.bindTypeFromLabel(integerLabel))
        assertEquals("b", ContentCommandCodec.bindTypeFromLabel("布尔值：b"))
    }

    @Test
    fun devicePresenterPushesFileAndReportsStatus() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
            testScope(), Dispatchers.Unconfined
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
    fun remotePresenterSendsIntentAndRecordsHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "Broadcasting: Intent { act=com.example.ACTION }\nBroadcast completed: result=0\n"
        }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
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
        assertEquals("Broadcast completed: result=0", view.lastResult?.summary)
        assertEquals(
            "\$ $command\nBroadcasting: Intent { act=com.example.ACTION }\nBroadcast completed: result=0\n",
            view.lastResult?.output
        )
        assertEquals(command, settings.getIntentHistory().first())
        presenter.detach()
    }

    @Test
    fun remotePresenterReportsFailedStartIntent() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "Starting: Intent { act=com.example.ACTION }\nError: Activity not started, unable to resolve Intent\n"
        }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        val fields = IntentFields(command = IntentCommand.START, action = "com.example.ACTION")
        presenter.attach()
        view.onIntentSend?.invoke(fields)

        val command = IntentCommandCodec.build(fields)
        assertEquals("am start -a com.example.ACTION", command)
        assertEquals(
            MyMessageBundle.message("adb.status.failed", "Error: Activity not started, unable to resolve Intent"),
            view.lastResult?.summary
        )
        presenter.detach()
    }

    @Test
    fun remotePresenterExecutesContentAndPermissionCommands() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Row: 0 {name=foo}\n" }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        val contentCommand = "content query --uri content://settings/secure --where \"name='foo'\""
        view.onContentRun?.invoke(
            ContentFields(command = ContentCommand.QUERY, uri = "content://settings/secure", where = "name='foo'")
        )
        assertEquals(listOf("shell:serial-1:$contentCommand"), adb.calls)
        assertEquals("Row: 0 {name=foo}", view.lastResult?.summary)
        assertEquals("\$ $contentCommand\nRow: 0 {name=foo}\n", view.lastResult?.output)
        assertEquals(contentCommand, settings.getContentHistory().first())

        adb.shellOutput = ""
        val permissionCommand = "pm grant --user 0 com.example.app android.permission.CAMERA"
        view.onPermissionRun?.invoke(
            PermissionFields(
                action = PermissionAction.GRANT,
                packageName = "com.example.app",
                permission = "android.permission.CAMERA",
                user = "0"
            )
        )
        assertEquals(
            listOf("shell:serial-1:$contentCommand", "shell:serial-1:$permissionCommand"),
            adb.calls
        )
        assertEquals(MyMessageBundle.message("adb.result.shellDone"), view.lastResult?.summary)
        assertEquals(permissionCommand, settings.getPermissionHistory().first())
        presenter.detach()
    }

    @Test
    fun remotePresenterCopiesAndRestoresNewModuleHistory() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, FakeAdb(), settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )
        presenter.attach()

        val contentCommand = "content insert --uri content://settings/secure --bind name:s:key --bind value:s:val"
        view.onContentCopy?.invoke(
            ContentFields(
                command = ContentCommand.INSERT,
                uri = "content://settings/secure",
                binds = listOf(ContentBind("name", "s", "key"), ContentBind("value", "s", "val"))
            )
        )
        assertEquals(contentCommand, view.copiedText)
        view.onContentHistory?.invoke()
        view.lastContentPick?.invoke(contentCommand)
        assertEquals(ContentCommand.INSERT, view.appliedContentFields.command)
        assertEquals(2, view.appliedContentFields.binds.size)

        val permissionCommand = "pm revoke com.example.app android.permission.CAMERA"
        view.onPermissionCopy?.invoke(
            PermissionFields(
                action = PermissionAction.REVOKE,
                packageName = "com.example.app",
                permission = "android.permission.CAMERA"
            )
        )
        assertEquals(permissionCommand, view.copiedText)
        view.onPermissionHistory?.invoke()
        view.lastPermissionPick?.invoke(permissionCommand)
        assertEquals(PermissionAction.REVOKE, view.appliedPermissionFields.action)
        presenter.detach()
    }

    @Test
    fun commonOperationsPresenterRejectsAabWithGuidance() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, settings, InputHistoryState(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onInstall?.invoke("C:/builds/app.aab", "-r", "")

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
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
            testScope(), Dispatchers.Unconfined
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

        val noDeviceView = FakeCommandsView()
        val noDevicePresenter = legacyCommandsPresenter(
            noDeviceView, FakeDeviceRegistry(device), adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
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
    fun commonOperationsPresenterLoadsPackagesAndUpdatesList() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "package:com.b\npackage:com.a\n" }
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onLoadPackages?.invoke()

        assertEquals(listOf("com.a", "com.b"), view.loadedPackages)
        assertEquals(MyMessageBundle.message("adb.app.foundPackages", 2), view.lastStatus)
        presenter.detach()
    }

    @Test
    fun keyEventOptionsPassFlagsAndValueArgsBeforeKeyCode() {
        KeyEventOption.entries.forEach { option ->
            val label = option.label()
            assertTrue("$label should start with flag ${option.flag}", label.startsWith(option.flag))
            assertTrue("$label should carry an explanation", label.length > option.flag.length + 1)
            assertFalse("${option.flag} should not carry description", option.flag.contains(' '))
        }
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(),
            { listOf(KeyEventItem("KEYCODE_BACK", 4)) },
            testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onKeySend?.invoke(
            KeyInputFields(
                keys = "BACK",
                options = setOf(KeyEventOption.LONG_PRESS, KeyEventOption.ASYNC),
                delayMs = "100"
            )
        )
        assertEquals(
            listOf("key:serial-1:--longpress --async --delay 100 4"),
            adb.calls
        )

        adb.calls.clear()
        view.onKeySend?.invoke(
            KeyInputFields(keys = "BACK", options = setOf(KeyEventOption.LONG_PRESS), durationMs = "500")
        )
        assertTrue(adb.calls.isEmpty())
        assertEquals(
            MyMessageBundle.message("adb.remote.keyOption.conflict"),
            view.lastKeyHint
        )

        adb.calls.clear()
        view.onKeySend?.invoke(KeyInputFields(keys = "4", displayId = "2"))
        assertEquals(listOf("key:serial-1:-d 2 4"), adb.calls)
        presenter.detach()
    }

    @Test
    fun keyCombinationResolvesKeysAndPassesDurationAndDisplay() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(),
            { listOf(KeyEventItem("KEYCODE_CTRL_LEFT", 113), KeyEventItem("KEYCODE_A", 29)) },
            testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onKeySend?.invoke(KeyInputFields(combination = true, keys = "CTRL_LEFT A", durationMs = "3000"))
        assertEquals(listOf("combo:serial-1:-t 3000 113 29"), adb.calls)

        adb.calls.clear()
        view.onKeySend?.invoke(
            KeyInputFields(combination = true, keys = "KEYCODE_CTRL_LEFT KEYCODE_A", displayId = "2")
        )
        assertEquals(listOf("combo:serial-1:-d 2 113 29"), adb.calls)

        adb.calls.clear()
        view.onKeySend?.invoke(KeyInputFields(combination = true, keys = "  ", durationMs = "3000"))
        assertTrue(adb.calls.isEmpty())
        assertNull(view.lastKeyHint)

        adb.calls.clear()
        view.onKeySend?.invoke(KeyInputFields(combination = true, keys = "CTRL_LEFT", durationMs = "3000"))
        assertTrue(adb.calls.isEmpty())
        assertEquals(MyMessageBundle.message("adb.remote.keyOption.minCombinationKeys"), view.lastKeyHint)

        adb.calls.clear()
        view.onKeySend?.invoke(KeyInputFields(combination = true, keys = "CTRL_LEFT A"))
        assertEquals(listOf("combo:serial-1:113 29"), adb.calls)
        assertNull(view.lastKeyHint)
        presenter.detach()
    }

    @Test
    fun installOptionLabelsContainDescriptionButOnlyFlagIsPassed() {
        assertEquals(
            "-r -d -g -t --instant --force-sdk --streaming",
            InstallOption.entries.joinToString(" ") { it.flag }
        )
        InstallOption.entries.forEach { option ->
            val label = option.label()
            assertTrue("$label should start with flag ${option.flag}", label.startsWith(option.flag))
            assertTrue("$label should carry an explanation", label.length > option.flag.length + 1)
            assertFalse("${option.flag} should not carry description", option.flag.contains(' '))
        }
    }

    @Test
    fun commonOperationsPresenterPassesInstallFlagsAndOptions() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { installOutput = "Success" }
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
            testScope(), Dispatchers.Unconfined
        )
        val apk = Files.createTempFile("adbtools-install-", ".apk").toFile()
        try {
            presenter.attach()
            view.onInstall?.invoke(apk.absolutePath, "-r -g -d", "--user 0 -r")
            assertEquals(
                listOf("install:serial-1:-r -g -d --user 0:${apk.absolutePath}"),
                adb.calls
            )
            assertEquals(MyMessageBundle.message("adb.app.installComplete"), view.lastInstallStatus)
            presenter.detach()
        } finally {
            apk.delete()
        }
    }

    @Test
    fun commonOperationsPresenterExecutesDisableAndEnableActions() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Package com.example.app new state: disabled-user" }
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
            testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onPackageAction?.invoke(PackageAction.DISABLE, "com.example.app", "10")
        assertEquals(
            listOf("shell:serial-1:pm disable-user --user 10 com.example.app"),
            adb.calls
        )
        assertEquals(
            MyMessageBundle.message("adb.app.actionDone", PackageAction.DISABLE.label(), "com.example.app"),
            view.lastStatus
        )

        adb.calls.clear()
        adb.shellOutput = "Package com.example.app new state: enabled"
        view.onPackageAction?.invoke(PackageAction.ENABLE, "com.example.app", "0")
        assertEquals(listOf("shell:serial-1:pm enable --user 0 com.example.app"), adb.calls)
        assertEquals(
            MyMessageBundle.message("adb.app.actionDone", PackageAction.ENABLE.label(), "com.example.app"),
            view.lastStatus
        )
        presenter.detach()
    }

    @Test
    fun commonOperationsPresenterReportsPackageActionFailures() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "Error: java.lang.SecurityException" }
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() },
            testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        adb.shellOutput = "Failure [DELETE_FAILED_INTERNAL_ERROR]"
        view.onPackageAction?.invoke(PackageAction.ENABLE, "com.example.app", "0")
        assertEquals(
            MyMessageBundle.message("adb.status.failed", "Failure [DELETE_FAILED_INTERNAL_ERROR]"),
            view.lastStatus
        )
        adb.calls.clear()
        view.onPackageAction?.invoke(PackageAction.DISABLE, "com.example.app", "abc")
        assertTrue(adb.calls.isEmpty())
        assertEquals(
            MyMessageBundle.message("adb.app.invalidUser", "abc"),
            view.lastStatus
        )
        presenter.detach()
    }

    @Test
    fun commonOperationsPresenterReportsUninstallFailureInsteadOfSuccess() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        adb.uninstallResult = "ERROR: adb command timed out after 30s"
        view.onPackageAction?.invoke(PackageAction.UNINSTALL, "com.example.app", "0")

        assertEquals(
            MyMessageBundle.message("adb.status.failed", "adb command timed out after 30s"),
            view.lastStatus
        )
        presenter.detach()
    }

    @Test
    fun commonOperationsPresenterReportsUninstallFailureOutputInsteadOfSuccess() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        adb.uninstallResult = "Failure [DELETE_FAILED_INTERNAL_ERROR]"
        view.onPackageAction?.invoke(PackageAction.UNINSTALL, "com.example.app", "0")

        assertEquals(
            MyMessageBundle.message("adb.status.failed", "Failure [DELETE_FAILED_INTERNAL_ERROR]"),
            view.lastStatus
        )
        presenter.detach()
    }

    @Test
    fun commonOperationsPresenterReportsPackageLoadFailureInsteadOfEmptyList() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { shellOutput = "ERROR: adb not found" }
        val view = FakeCommandsView()
        val presenter = legacyCommandsPresenter(
            view, devices, adb, AdbToolsSettings(), InputHistoryState(), { emptyList() }, testScope(), Dispatchers.Unconfined
        )

        presenter.attach()
        view.onLoadPackages?.invoke()

        assertEquals(
            MyMessageBundle.message("adb.status.failed", "adb not found"),
            view.lastStatus
        )
        assertTrue(view.loadedPackages.isEmpty())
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

    @Test
    fun adbToolPresenterRendersSelectionChangedOutsideCombo() {
        val second = DeviceInfo("serial-2", "Tablet")
        val devices = FakeDeviceRegistry(device, second)
        val view = FakeToolView()
        val presenter = AdbToolPresenter(view, devices, testScope(), Dispatchers.Unconfined)

        presenter.attach()
        assertEquals(listOf(device, second), view.renderedDevices)
        assertEquals(device, view.selectedDevice)

        devices.selectDevice(second)
        assertEquals(listOf(device, second), view.renderedDevices)
        assertEquals(second, view.selectedDevice)

        presenter.detach()
        assertEquals(0, devices.listenerCount())
        assertEquals(0, devices.selectionListenerCount())
    }

    @Test
    fun commandsPresenterSerializesConcurrentAdbCalls() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply { holdFirstShell() }
        val view = FakeCommandsView()
        val io = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val presenter = CommandsPresenter(
                view, devices, adb, AdbToolsSettings(), scope, io, FakeTerminalLauncher()
            )
            presenter.attach()
            view.onKeySend?.invoke(KeyInputFields(keys = "3"))
            // The first adb call is now held inside the critical section.
            assertTrue(adb.holdEntered.await(5, TimeUnit.SECONDS))
            // A second key press while the critical section is held is rejected with a busy dialog
            // and never starts a second adb call.
            view.onKeySend?.invoke(KeyInputFields(keys = "4"))
            assertEquals(1, adb.maxInFlight.get())
            assertEquals(1, adb.inFlight.get())
            adb.releaseHold()
            assertEquals(listOf("key:serial-1:3"), adb.calls)
            presenter.detach()
        } finally {
            io.close()
            scope.cancel()
        }
    }

    private class FakeDeviceRegistry(vararg initial: DeviceInfo) : DeviceRegistry {
        private val devices = initial.toMutableList()
        private val listeners = mutableListOf<(List<DeviceInfo>) -> Unit>()
        private val selectionListeners = mutableListOf<(DeviceInfo?) -> Unit>()
        private var current: DeviceInfo? = null

        override fun getDevices(): List<DeviceInfo> = devices

        override fun getCurrentDevice(): DeviceInfo? = current

        override fun selectDevice(device: DeviceInfo?) {
            if (current == device) return
            current = device
            selectionListeners.toList().forEach { it(device) }
        }

        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
            listeners += listener
        }

        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
            listeners -= listener
        }

        override fun addDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
            selectionListeners += listener
        }

        override fun removeDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
            selectionListeners -= listener
        }

        override suspend fun connectTcp(ip: String): String = ""
        override suspend fun disconnectTcp(serial: String): String = ""

        fun listenerCount(): Int = listeners.size

        fun selectionListenerCount(): Int = selectionListeners.size
    }

    private class FakeAdb : AdbCommands {
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        var shellOutput = ""
        var installOutput = "Success"
        var lastShellTimeout: Long? = null

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            calls += "shell:${device.serial}:$command"
            return shellOutput
        }

        override suspend fun executeShell(
            device: DeviceInfo,
            command: String,
            timeoutSeconds: Long
        ): String {
            lastShellTimeout = timeoutSeconds
            calls += "shell:${device.serial}:$command"
            return shellOutput
        }

        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val holdEntered = CountDownLatch(1)
        val secondCalled = CountDownLatch(1)
        private val holdRelease = CountDownLatch(1)
        private var holdFirst = false
        private val keyCallCount = AtomicInteger(0)

        fun holdFirstShell() { holdFirst = true }
        fun releaseHold() { holdRelease.countDown() }

        private suspend fun runAdbCall(block: suspend () -> String): String {
            val now = inFlight.incrementAndGet()
            maxInFlight.updateAndGet { maxOf(it, now) }
            try {
                return block()
            } finally {
                inFlight.decrementAndGet()
            }
        }

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String {
            return runAdbCall {
                if (holdFirst && keyCallCount.incrementAndGet() == 1) {
                    calls += "key:${device.serial}:${if (displayId.isBlank()) "" else "-d $displayId "}$key"
                    holdEntered.countDown()
                    holdRelease.await(5, TimeUnit.SECONDS)
                } else if (holdFirst) {
                    secondCalled.countDown()
                    calls += "key:${device.serial}:${if (displayId.isBlank()) "" else "-d $displayId "}$key"
                } else {
                    calls += "key:${device.serial}:${if (displayId.isBlank()) "" else "-d $displayId "}$key"
                }
                ""
            }
        }

        override suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String): String {
            calls += "combo:${device.serial}:${if (displayId.isBlank()) "" else "-d $displayId "}$keys"
            return ""
        }

        override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String {
            calls += "text:${device.serial}:${if (displayId.isBlank()) "" else "-d $displayId "}$text"
            return ""
        }

        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String): String {
            calls += "intent:${device.serial}:$action:$uri"
            return "Finished"
        }

        var uninstallResult = "Success"
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String {
            calls += "uninstall:${device.serial}:$packageName"
            return uninstallResult
        }

        override suspend fun reboot(device: DeviceInfo): String {
            calls += "reboot:${device.serial}"
            return ""
        }

        override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>): String {
            calls += "install:${device.serial}:${args.joinToString(" ")}:$apkPath"
            return installOutput
        }

        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String>): String {
            calls += "install-multiple:${device.serial}:${args.joinToString(" ")}:${apkPaths.joinToString(",")}"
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

    @Test
    fun remotePresenterExecutesInputCommand() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        view.onInputRun?.invoke(
            InputFields(gesture = InputGesture.TAP, x = "100", y = "200")
        )
        assertEquals(listOf("shell:serial-1:input tap 100 200"), adb.calls)
        assertEquals("input tap 100 200", settings.getInputHistory().first())
        view.onInputCopy?.invoke(
            InputFields(gesture = InputGesture.SWIPE, x = "1", y = "2", x2 = "3", y2 = "4", durationMs = "300")
        )
        assertEquals("input swipe 1 2 3 4 300", view.copiedText)
        view.onInputHistory?.invoke()
        view.lastInputPick?.invoke("input tap 100 200")
        assertEquals(InputFields(gesture = InputGesture.TAP, x = "100", y = "200"), view.appliedInputFields)
        presenter.detach()
    }

    @Test
    fun remotePresenterExecutesSettingsCommand() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        adb.shellOutput = "0.5"
        val get = SettingsFields(
            action = SettingsAction.GET,
            namespace = SettingsNamespace.GLOBAL,
            key = "animator_duration_scale"
        )
        view.onSettingsRun?.invoke(get)
        assertEquals(listOf("shell:serial-1:settings get global animator_duration_scale"), adb.calls)
        assertEquals("settings get global animator_duration_scale", settings.getSettingsHistory().first())
        assertEquals("0.5", view.lastResult?.summary)

        adb.calls.clear()
        adb.shellOutput = ""
        val put = SettingsFields(
            action = SettingsAction.PUT,
            namespace = SettingsNamespace.SYSTEM,
            key = "screen_brightness",
            value = "150"
        )
        view.onSettingsRun?.invoke(put)
        assertEquals(1, view.confirmations.size)
        assertTrue(view.confirmations.single().second.contains("screen_brightness"))
        assertTrue(view.confirmations.single().second.contains(device.displayName))
        assertEquals(listOf("shell:serial-1:settings put system screen_brightness 150"), adb.calls)
        assertEquals("settings put system screen_brightness 150", settings.getSettingsHistory().first())

        adb.calls.clear()
        view.confirmResult = false
        val delete = SettingsFields(
            action = SettingsAction.DELETE,
            namespace = SettingsNamespace.SECURE,
            key = "mock_location"
        )
        view.onSettingsRun?.invoke(delete)
        assertEquals(2, view.confirmations.size)
        assertTrue(adb.calls.isEmpty())
        assertFalse(settings.getSettingsHistory().contains("settings delete secure mock_location"))

        view.onSettingsCopy?.invoke(get)
        assertEquals("settings get global animator_duration_scale", view.copiedText)
        view.onSettingsHistory?.invoke()
        view.lastSettingsPick?.invoke("settings get global animator_duration_scale")
        assertEquals(get, view.appliedSettingsFields)
        presenter.detach()
    }

    @Test
    fun remotePresenterLoadsSettingsEntriesFromDevice() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        adb.shellOutput = "beta=2\r\nalpha=1\njson={\"a\":\"b=c\"}\n\n"
        view.onSettingsLoadEntries?.invoke(SettingsNamespace.GLOBAL, "")
        assertEquals(listOf("shell:serial-1:settings list global"), adb.calls)
        assertEquals("global", view.lastSettingsEntriesNamespace)
        assertEquals(
            listOf(
                com.gitalive.domain.SettingsEntry("alpha", "1"),
                com.gitalive.domain.SettingsEntry("beta", "2"),
                com.gitalive.domain.SettingsEntry("json", "{\"a\":\"b=c\"}")
            ),
            view.lastSettingsEntries
        )
        assertFalse(view.lastSettingsEntriesBusy)

        adb.calls.clear()
        adb.shellOutput = "mock_location=0\n"
        view.onSettingsLoadEntries?.invoke(SettingsNamespace.SECURE, "10")
        assertEquals(listOf("shell:serial-1:settings --user 10 list secure"), adb.calls)
        assertEquals("secure", view.lastSettingsEntriesNamespace)
        assertEquals(listOf(com.gitalive.domain.SettingsEntry("mock_location", "0")), view.lastSettingsEntries)

        adb.calls.clear()
        adb.shellOutput = "ERROR: Permission denied"
        view.onSettingsLoadEntries?.invoke(SettingsNamespace.SYSTEM, "")
        assertTrue(view.lastResult?.summary.orEmpty().contains("Permission denied"))
        assertFalse(view.lastSettingsEntriesBusy)

        adb.calls.clear()
        adb.shellOutput = "usage: settings [--user <USER_ID> | current] list namespace"
        view.onSettingsLoadEntries?.invoke(SettingsNamespace.SYSTEM, "")
        assertTrue(view.lastResult?.isError == true)
        assertTrue(view.lastResult?.summary.orEmpty().contains("usage: settings"))
        assertFalse(view.lastSettingsEntriesBusy)
        presenter.detach()
    }

    @Test
    fun settingsPresenterAcceptsListKeysStartingWithFailureOrException() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb().apply {
            shellOutput = "failure_count=0\nexception_flag=1\nnormal=ok"
        }
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )
        presenter.attach()

        view.onSettingsRun?.invoke(SettingsFields(action = SettingsAction.LIST, namespace = SettingsNamespace.GLOBAL))
        assertTrue(view.lastResult?.isError == false)
        assertEquals("normal=ok", view.lastResult?.summary)

        adb.shellOutput = "usage: settings [--user <USER_ID> | current] get namespace key"
        view.onSettingsRun?.invoke(SettingsFields(action = SettingsAction.GET, key = "k"))
        assertTrue(view.lastResult?.isError == true)
        assertTrue(view.lastResult?.summary.orEmpty().contains("usage: settings"))
        presenter.detach()
    }

    @Test
    fun settingsPresenterValidatesUserAndAllowsEmptyPutValue() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )
        presenter.attach()

        view.onSettingsRun?.invoke(SettingsFields(key = "k", user = "user"))
        assertTrue(view.lastResult?.isError == true)
        view.onSettingsCopy?.invoke(SettingsFields(key = "k", user = "0 1"))
        assertTrue(view.lastResult?.isError == true)
        view.onSettingsLoadEntries?.invoke(SettingsNamespace.GLOBAL, "-1")
        assertTrue(view.lastResult?.isError == true)
        assertTrue(adb.calls.isEmpty())

        adb.shellOutput = ""
        view.onSettingsRun?.invoke(
            SettingsFields(
                action = SettingsAction.PUT,
                namespace = SettingsNamespace.GLOBAL,
                key = "my_key",
                value = ""
            )
        )
        assertEquals(1, view.confirmations.size)
        assertEquals(listOf("shell:serial-1:settings put global my_key \"\""), adb.calls)
        assertEquals("settings put global my_key \"\"", settings.getSettingsHistory().first())
        presenter.detach()
    }

    @Test
    fun remotePresenterExecutesWmCommand() {
        val devices = FakeDeviceRegistry(device).apply { selectDevice(device) }
        val adb = FakeAdb()
        val settings = AdbToolsSettings()
        val view = FakeCommandsView()
        val presenter = CommandsPresenter(
            view, devices, adb, settings, testScope(), Dispatchers.Unconfined, FakeTerminalLauncher()
        )

        presenter.attach()
        val size = WmFields(type = WmCommandType.SIZE, action = WmAction.SET, width = "1080", height = "1920")
        view.onWmRun?.invoke(size)
        assertEquals(listOf("shell:serial-1:wm size 1080x1920"), adb.calls)
        assertEquals("wm size 1080x1920", settings.getWmHistory().first())
        val density = WmFields(type = WmCommandType.DENSITY, action = WmAction.SET, density = "420")
        view.onWmCopy?.invoke(density)
        assertEquals("wm density 420", view.copiedText)
        view.onWmHistory?.invoke()
        view.lastWmPick?.invoke("wm size 1080x1920")
        assertEquals(size, view.appliedWmFields)
        presenter.detach()
    }

    private data class ResultDialog(
        val title: String,
        val summary: String,
        val output: String,
        val isError: Boolean,
    )

    private class FakeTerminalLauncher : TerminalLauncher {
        var lastTitle: String? = null
        var lastCommand: String? = null

        override suspend fun resolveAdbPath(): String = "C:/sdk/platform-tools/adb.exe"

        override fun executeInNewTab(title: String, command: String) {
            lastTitle = title
            lastCommand = command
        }
    }

    private class FakeCommandsView : CommandsViewStub() {
        override var onIntentSend: ((IntentFields) -> Unit)? = null
        override var onIntentCopy: ((IntentFields) -> Unit)? = null
        override var onIntentHistory: (() -> Unit)? = null
        override var onDeeplinkGo: ((DeeplinkFields) -> Unit)? = null
        override var onDeeplinkCopy: ((DeeplinkFields) -> Unit)? = null
        override var onDeeplinkHistory: (() -> Unit)? = null
        override var onMonkeyRun: ((MonkeyFields) -> Unit)? = null
        override var onMonkeyStop: (() -> Unit)? = null
        override var onMonkeyCopy: ((MonkeyFields) -> Unit)? = null
        override var onMonkeyHistory: (() -> Unit)? = null
        override var onContentRun: ((ContentFields) -> Unit)? = null
        override var onContentCopy: ((ContentFields) -> Unit)? = null
        override var onContentHistory: (() -> Unit)? = null
        override var onPermissionRun: ((PermissionFields) -> Unit)? = null
        override var onPermissionCopy: ((PermissionFields) -> Unit)? = null
        override var onPermissionHistory: (() -> Unit)? = null
        override var onInputRun: ((InputFields) -> Unit)? = null
        override var onInputCopy: ((InputFields) -> Unit)? = null
        override var onInputHistory: (() -> Unit)? = null
        override var onWmRun: ((WmFields) -> Unit)? = null
        override var onWmCopy: ((WmFields) -> Unit)? = null
        override var onWmHistory: (() -> Unit)? = null
        val history = mutableListOf<String>()
        var cleared = 0
        var lastKeyHint: String? = null
        var lastTransferStatus = ""
        var lastTransferTooltip: String? = null
        var lastStatus = ""
        var lastInstallStatus = ""
        var packageListCleared = 0
        val loadedPackages = mutableListOf<String>()
        var appliedMonkeyFields = MonkeyFields()
        var defaultIgnoreCrashes = false
        var defaultIgnoreTimeouts = false
        var copiedText = ""
        var lastResult: ResultDialog? = null
        var appliedContentFields = ContentFields()
        var appliedPermissionFields = PermissionFields()
        var lastContentHistory: List<String> = emptyList()
        var lastPermissionHistory: List<String> = emptyList()
        var lastContentPick: ((String) -> Unit)? = null
        var appliedInputFields = InputFields()
        var appliedKeyFields = KeyInputFields()
        var lastKeyHistory: List<String> = emptyList()
        var lastKeyPick: ((String) -> Unit)? = null
        var appliedWmFields = WmFields()
        var appliedSettingsFields = SettingsFields()
        var lastSettingsEntriesNamespace = ""
        var lastSettingsEntries: List<com.gitalive.domain.SettingsEntry> = emptyList()
        var lastSettingsEntriesBusy = false
        var lastInputHistory: List<String> = emptyList()
        var lastWmHistory: List<String> = emptyList()
        var lastSettingsHistory: List<String> = emptyList()
        var lastInputPick: ((String) -> Unit)? = null
        var lastWmPick: ((String) -> Unit)? = null
        var lastSettingsPick: ((String) -> Unit)? = null
        var confirmResult = true
        val confirmations = mutableListOf<Pair<String, String>>()
        var lastPermissionPick: ((String) -> Unit)? = null

        override fun setIntentFields(fields: IntentFields) = Unit
        override fun showIntentHistory(history: List<String>, onPick: (String) -> Unit) = Unit
        override fun setDeeplinkFields(fields: DeeplinkFields) = Unit
        override fun setMonkeyFields(fields: MonkeyFields) {
            appliedMonkeyFields = fields
        }

        override fun setMonkeyDefaultFlags(ignoreCrashes: Boolean, ignoreTimeouts: Boolean) {
            defaultIgnoreCrashes = ignoreCrashes
            defaultIgnoreTimeouts = ignoreTimeouts
        }

        override fun copyToClipboard(text: String) {
            copiedText = text
        }

        override fun showHistoryDialog(history: List<String>, onPick: (String) -> Unit) = Unit
        override fun showMonkeyHistory(history: List<String>, onPick: (String) -> Unit) = Unit

        override fun setContentFields(fields: ContentFields) {
            appliedContentFields = fields
        }

        override fun showContentHistory(history: List<String>, onPick: (String) -> Unit) {
            lastContentHistory = history
            lastContentPick = onPick
        }

        override fun setPermissionFields(fields: PermissionFields) {
            appliedPermissionFields = fields
        }

        override fun showPermissionHistory(history: List<String>, onPick: (String) -> Unit) {
            lastPermissionHistory = history
            lastPermissionPick = onPick
        }

        override fun setInputFields(fields: InputFields) {
            appliedInputFields = fields
        }

        override fun showInputHistory(history: List<String>, onPick: (String) -> Unit) {
            lastInputHistory = history
            lastInputPick = onPick
        }

        override fun setKeyFields(fields: KeyInputFields) {
            appliedKeyFields = fields
        }

        override fun showKeyHistory(history: List<String>, onPick: (String) -> Unit) {
            lastKeyHistory = history
            lastKeyPick = onPick
        }

        override fun setWmFields(fields: WmFields) {
            appliedWmFields = fields
        }

        override fun showWmHistory(history: List<String>, onPick: (String) -> Unit) {
            lastWmHistory = history
            lastWmPick = onPick
        }

        override fun setSettingsFields(fields: SettingsFields) {
            appliedSettingsFields = fields
        }

        override fun showSettingsHistory(history: List<String>, onPick: (String) -> Unit) {
            lastSettingsHistory = history
            lastSettingsPick = onPick
        }

        override fun setSettingsEntriesBusy(busy: Boolean) {
            lastSettingsEntriesBusy = busy
        }

        override fun showSettingsEntries(namespace: String, entries: List<com.gitalive.domain.SettingsEntry>) {
            lastSettingsEntriesNamespace = namespace
            lastSettingsEntries = entries
        }

        override fun confirm(title: String, message: String): Boolean {
            confirmations += title to message
            return confirmResult
        }

        override fun showResultDialog(title: String, summary: String, output: String, isError: Boolean) {
            lastResult = ResultDialog(title, summary, output, isError)
        }

        override fun setInstallStatus(message: String, tooltip: String?, isError: Boolean) {
            lastInstallStatus = message
        }

        override fun setStatus(message: String, isError: Boolean) {
            lastStatus = message
        }

        override fun setPackages(packages: List<String>) {
            loadedPackages += packages
        }

        override fun clearPackages() {
            loadedPackages.clear()
        }

        override fun clearPackageList() {
            packageListCleared++
        }

        override fun setPackageHistory(history: List<String>) = Unit

        override fun setTransferStatus(message: String, tooltip: String?, isError: Boolean) {
            lastTransferStatus = message
            lastTransferTooltip = tooltip
        }

        override fun showHistory(records: List<String>) {
            history.clear()
            history.addAll(records)
        }

        override fun clearTextInput() {
            cleared++
        }

        override fun setKeyEventHint(message: String?) {
            lastKeyHint = message
        }
    }

    private class FakeQuickDeviceView : DeviceView {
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
        var lastQuickStatus = ""
        var lastQuickTooltip: String? = null
        val switchStates = mutableMapOf<com.gitalive.ui.view.DeviceSwitch, Boolean>()
        val switchBusy = mutableMapOf<com.gitalive.ui.view.DeviceSwitch, Boolean>()
        var privateDnsVisible = false
        var privateDnsHostname = ""

        override fun setQuickCommandStatus(message: String, tooltip: String?, isError: Boolean) {
            lastQuickStatus = message
            lastQuickTooltip = tooltip
        }

        override fun setSwitchState(switch: com.gitalive.ui.view.DeviceSwitch, enabled: Boolean) {
            switchStates[switch] = enabled
        }

        override fun setSwitchBusy(switch: com.gitalive.ui.view.DeviceSwitch, busy: Boolean) {
            switchBusy[switch] = busy
        }

        override fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String) {
            privateDnsVisible = visible
            privateDnsHostname = hostname
        }

        override fun setNightMode(mode: com.gitalive.domain.NightMode) {
        }

        override fun setNightModeBusy(busy: Boolean) {
        }

        override fun setPowerActionsEnabled(enabled: Boolean) {
        }

        override fun showDeviceInfoDialog(items: List<com.gitalive.domain.SystemInfoItem>) {
        }

        override fun showTextResultDialog(title: String, summary: String, output: String, isError: Boolean) {
        }

        override fun setDebugStatus(message: String, tooltip: String?, isError: Boolean) {
        }

        override fun confirm(title: String, message: String): Boolean {
            return true
        }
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
