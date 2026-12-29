package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceDebugCodec
import com.gitalive.domain.NightMode
import com.gitalive.domain.SystemInfoItem
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DeviceControlPresenterTest {

    private val device = DeviceInfo("serial-1", "Pixel")

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun presenter(
        view: RecordingDeviceView,
        adb: ScriptedAdb,
        devices: DeviceRegistry = SimpleRegistry(device),
        openRunningDevices: () -> Boolean = { true },
        ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
        adbSection: AdbCriticalSection = AdbCriticalSection(),
        openLogcat: () -> Boolean = { true },
        openProfiler: () -> Boolean = { true },
    ) = DevicePresenter(
        view, devices, adb, scope(), ioDispatcher, openRunningDevices,
        adbSection = adbSection, openLogcat = openLogcat, openProfiler = openProfiler
    )

    @Test
    fun attachReadsAllSwitchStates() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["settings get global wifi_on"] = "1"
        adb.responses["settings get global mobile_data"] = "0"
        adb.responses["cmd connectivity airplane-mode"] = "Airplane mode is ON"
        adb.responses["settings get global bluetooth_on"] = "1"
        adb.responses["settings get global private_dns_specifier"] = "dns.example.com"
        adb.debugLayout = true
        adb.privateDnsMode = "hostname"
        adb.showTouches = true
        adb.pointerLocation = true
        adb.forceRtl = true
        adb.stayAwakeMask = 15
        adb.nightMode = "yes"
        adb.alwaysFinishActivities = true
        adb.animationScales = listOf("0", "0.0", "0")

        val p = presenter(view, adb)
        p.attach()

        assertEquals(listOf(AdbShellCommands.READ_SWITCH_SNAPSHOT), adb.calls)
        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])
        assertEquals(false, view.switchStates[DeviceSwitch.MOBILE_DATA])
        assertEquals(true, view.switchStates[DeviceSwitch.AIRPLANE_MODE])
        assertEquals(true, view.switchStates[DeviceSwitch.BLUETOOTH])
        assertEquals(true, view.switchStates[DeviceSwitch.PRIVATE_DNS])
        assertTrue(view.privateDnsVisible)
        assertEquals("dns.example.com", view.privateDnsHostname)
        assertEquals(true, view.switchStates[DeviceSwitch.SHOW_TOUCHES])
        assertEquals(true, view.switchStates[DeviceSwitch.POINTER_LOCATION])
        assertEquals(true, view.switchStates[DeviceSwitch.FORCE_RTL])
        assertEquals(true, view.switchStates[DeviceSwitch.STAY_AWAKE])
        assertEquals(NightMode.NIGHT, view.lastNightMode)
        assertEquals(true, view.switchStates[DeviceSwitch.DONT_KEEP_ACTIVITIES])
        assertEquals(true, view.switchStates[DeviceSwitch.DISABLE_ANIMATIONS])
        p.detach()
    }

    @Test
    fun failedOrMalformedSnapshotRefreshKeepsPreviousSwitchStates() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["settings get global wifi_on"] = "1"
        adb.showTouches = true
        adb.nightMode = "yes"
        val p = presenter(view, adb)
        p.attach()
        assertEquals(listOf(AdbShellCommands.READ_SWITCH_SNAPSHOT), adb.calls)
        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])
        assertEquals(true, view.switchStates[DeviceSwitch.SHOW_TOUCHES])
        assertEquals(NightMode.NIGHT, view.lastNightMode)
        adb.calls.clear()

        adb.responses[AdbShellCommands.READ_SWITCH_SNAPSHOT] = "ERROR: adb exited with code 1"
        view.onSwitchChanged?.invoke(DeviceSwitch.WIFI, false)
        assertTrue(adb.calls.contains("svc wifi disable"))
        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])
        assertEquals(true, view.switchStates[DeviceSwitch.SHOW_TOUCHES])
        assertEquals(NightMode.NIGHT, view.lastNightMode)

        adb.calls.clear()
        adb.responses[AdbShellCommands.READ_SWITCH_SNAPSHOT] =
            "${AdbShellCommands.SnapshotMarker.WIFI}\n0"
        view.onSwitchChanged?.invoke(DeviceSwitch.SHOW_TOUCHES, false)
        assertTrue(adb.calls.contains("settings put system show_touches 0"))
        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])
        assertEquals(true, view.switchStates[DeviceSwitch.SHOW_TOUCHES])
        assertEquals(NightMode.NIGHT, view.lastNightMode)
        p.detach()
    }

    @Test
    fun failedInitialSnapshotLeavesControlsUntouched() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses[AdbShellCommands.READ_SWITCH_SNAPSHOT] = "ERROR: device offline"
        val p = presenter(view, adb)
        p.attach()

        assertTrue(view.switchStates.isEmpty())
        assertEquals(null, view.lastNightMode)
        assertFalse(view.privateDnsVisible)
        p.detach()
    }

    @Test
    fun togglingDeveloperOptionSwitchesSendsSettingsCommands() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.SHOW_TOUCHES, true)
        assertTrue(adb.calls.contains("settings put system show_touches 1"))
        assertEquals(true, view.switchStates[DeviceSwitch.SHOW_TOUCHES])

        view.onSwitchChanged?.invoke(DeviceSwitch.POINTER_LOCATION, true)
        assertTrue(adb.calls.contains("settings put system pointer_location 1"))
        assertEquals(true, view.switchStates[DeviceSwitch.POINTER_LOCATION])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.FORCE_RTL, true)
        assertTrue(adb.calls.contains(
            "settings put global debug.force_rtl 1; setprop debug.force_rtl true; service call activity 1599295570"
        ))
        assertEquals(true, view.switchStates[DeviceSwitch.FORCE_RTL])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.STAY_AWAKE, true)
        assertTrue(adb.calls.contains("settings put global stay_on_while_plugged_in 15"))
        assertEquals(true, view.switchStates[DeviceSwitch.STAY_AWAKE])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.STAY_AWAKE, false)
        assertTrue(adb.calls.contains("settings put global stay_on_while_plugged_in 0"))
        assertEquals(false, view.switchStates[DeviceSwitch.STAY_AWAKE])
        p.detach()
    }

    @Test
    fun dontKeepActivitiesAndDisableAnimationsSendCommandsAndRefreshState() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.DONT_KEEP_ACTIVITIES, true)
        assertTrue(adb.calls.contains("settings put global always_finish_activities 1"))
        assertEquals(true, view.switchStates[DeviceSwitch.DONT_KEEP_ACTIVITIES])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.DONT_KEEP_ACTIVITIES, false)
        assertTrue(adb.calls.contains("settings put global always_finish_activities 0"))
        assertEquals(false, view.switchStates[DeviceSwitch.DONT_KEEP_ACTIVITIES])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.DISABLE_ANIMATIONS, true)
        assertTrue(adb.calls.contains(
            "settings put global window_animation_scale 0; " +
                "settings put global transition_animation_scale 0; " +
                "settings put global animator_duration_scale 0"
        ))
        assertEquals(true, view.switchStates[DeviceSwitch.DISABLE_ANIMATIONS])

        adb.calls.clear()
        view.onSwitchChanged?.invoke(DeviceSwitch.DISABLE_ANIMATIONS, false)
        assertTrue(adb.calls.contains(
            "settings put global window_animation_scale 1; " +
                "settings put global transition_animation_scale 1; " +
                "settings put global animator_duration_scale 1"
        ))
        assertEquals(false, view.switchStates[DeviceSwitch.DISABLE_ANIMATIONS])
        p.detach()
    }

    @Test
    fun nightModeOptionsSendUimodeCommandsAndRefreshState() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onNightModeChanged?.invoke(NightMode.NIGHT)
        assertTrue(adb.calls.contains("cmd uimode night yes"))
        assertEquals(NightMode.NIGHT, view.lastNightMode)
        assertFalse(view.nightModeBusyState)

        view.onNightModeChanged?.invoke(NightMode.AUTO)
        assertTrue(adb.calls.contains("cmd uimode night auto"))
        assertEquals(NightMode.AUTO, view.lastNightMode)

        view.onNightModeChanged?.invoke(NightMode.DAY)
        assertTrue(adb.calls.contains("cmd uimode night no"))
        assertEquals(NightMode.DAY, view.lastNightMode)
        p.detach()
    }

    @Test
    fun customScheduleNightModeIsReportedSeparatelyAndCanSwitchToAuto() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb().apply { nightMode = "custom_schedule" }
        val p = presenter(view, adb)
        p.attach()
        assertEquals(NightMode.CUSTOM, view.lastNightMode)
        adb.calls.clear()

        view.onNightModeChanged?.invoke(NightMode.AUTO)
        assertTrue(adb.calls.contains("cmd uimode night auto"))
        assertEquals(NightMode.AUTO, view.lastNightMode)
        assertFalse(view.nightModeBusyState)
        p.detach()
    }

    @Test
    fun unreadableNightModeIsReportedAsUnknown() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb().apply { nightMode = "not-readable" }
        val p = presenter(view, adb)
        p.attach()
        assertEquals(NightMode.UNKNOWN, view.lastNightMode)
        p.detach()
    }

    @Test
    fun nightModeChangeCancelledByConfirmationDoesNotRunCommand() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()
        view.confirmResult = false

        view.onNightModeChanged?.invoke(NightMode.NIGHT)

        assertEquals(1, view.confirmations.size)
        assertFalse(adb.calls.any { it.startsWith("cmd uimode night ") })
        assertEquals(NightMode.DAY, view.lastNightMode)
        assertFalse(view.nightModeBusyState)
        p.detach()
    }

    @Test
    fun dpadKeyPressSendsKeyCodeToAdb() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.keyEntered = CountDownLatch(3)
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onKeyPressed?.invoke(19)
        view.onKeyPressed?.invoke(23)
        view.onKeyPressed?.invoke(20)

        assertTrue(adb.keyEntered!!.await(3, TimeUnit.SECONDS))
        assertEquals(listOf("key:19", "key:23", "key:20"), adb.calls)
        p.detach()
    }

    @Test
    fun togglingWifiAndMobileDataUsesSvcCommands() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.WIFI, true)
        view.onSwitchChanged?.invoke(DeviceSwitch.MOBILE_DATA, false)

        assertTrue(adb.calls.contains("svc wifi enable"))
        assertTrue(adb.calls.contains("svc data disable"))
        p.detach()
    }

    @Test
    fun switchToggleCancelledByConfirmationDoesNotRunCommandOrChangeState() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()
        view.confirmResult = false

        view.onSwitchChanged?.invoke(DeviceSwitch.WIFI, true)

        assertEquals(1, view.confirmations.size)
        assertFalse(adb.calls.contains("svc wifi enable"))
        assertEquals(false, view.switchStates[DeviceSwitch.WIFI])
        p.detach()
    }

    @Test
    fun switchConfirmationShowsDeviceName() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.WIFI, true)

        val message = view.confirmations.single().second
        assertTrue("Confirmation should name the device: $message", message.contains(device.displayName))
        p.detach()
    }

    @Test
    fun deviceChangeDuringConfirmationCancelsSwitch() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val devices = SimpleRegistry(device)
        val p = presenter(view, adb, devices)
        p.attach()
        adb.calls.clear()
        view.onConfirm = { devices.selectDevice(DeviceInfo("serial-2", "Pixel 2")) }

        view.onSwitchChanged?.invoke(DeviceSwitch.WIFI, true)

        assertFalse(adb.calls.contains("svc wifi enable"))
        assertEquals(MyMessageBundle.message("adb.dev.confirm.deviceChanged"), view.lastQuickStatus)
        assertFalse(view.lastQuickStatusIsError)
        p.detach()
    }

    @Test
    fun rebootRequiresConfirmationBeforeSendingCommand() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.confirmResult = false
        view.onReboot?.invoke()
        assertEquals(1, view.confirmations.size)
        assertTrue(view.confirmations.single().second.contains(device.displayName))
        assertFalse(adb.calls.contains("reboot:serial-1"))

        view.confirmResult = true
        view.onReboot?.invoke()
        assertTrue(adb.calls.contains("reboot:serial-1"))
        p.detach()
    }

    @Test
    fun shutdownRequiresConfirmationBeforeSendingCommand() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.confirmResult = false
        view.onShutdown?.invoke()
        assertEquals(1, view.confirmations.size)
        assertTrue(view.confirmations.single().second.contains(device.displayName))
        assertFalse(adb.calls.contains("shutdown:serial-1"))

        view.confirmResult = true
        view.onShutdown?.invoke()
        assertTrue(adb.calls.contains("shutdown:serial-1"))
        p.detach()
    }

    @Test
    fun tempRootShowsResultDialogOnSuccess() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb().apply { rawOutput = "restarting adbd as root" }
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onQuickCommand?.invoke("adb root")

        assertTrue(adb.calls.contains("raw:root"))
        assertEquals("restarting adbd as root", view.lastTextResult?.second)
        assertEquals("restarting adbd as root", view.lastTextResult?.third)
        assertFalse(view.lastTextResultIsError)
        p.detach()
    }

    @Test
    fun tempRootShowsResultDialogOnFailure() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb().apply {
            rawOutput = "ERROR: adb exited with code 1: adbd cannot run as root in production builds"
        }
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onQuickCommand?.invoke("adb root")

        val summary = view.lastTextResult?.second.orEmpty()
        assertTrue(summary.contains("adbd cannot run as root"))
        assertTrue(view.lastTextResult?.third.orEmpty().contains("adbd cannot run as root"))
        assertTrue(view.lastTextResultIsError)
        p.detach()
    }

    @Test
    fun debugActionWithoutDeviceReportsErrorInsteadOfStayingSilent() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb, devices = EmptyRegistry())
        p.attach()

        view.onGenerateBugReport?.invoke()
        assertTrue(view.lastDebugStatusIsError)
        assertEquals(MyMessageBundle.message("adb.app.noDeviceSelected"), view.lastDebugStatus)
        assertTrue(adb.calls.isEmpty())

        view.onShowDeviceInfo?.invoke()
        assertTrue(view.lastQuickStatusIsError)
        assertEquals(MyMessageBundle.message("adb.app.noDeviceSelected"), view.lastQuickStatus)
        assertTrue(adb.calls.isEmpty())
        p.detach()
    }

    @Test
    fun batteryStateFailureIsReportedAsError() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses[DeviceDebugCodec.batteryStatusCommand()] = "ERROR: boom"
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSimulateDeviceState?.invoke()

        assertTrue(view.lastDebugStatusIsError)
        assertEquals(MyMessageBundle.message("adb.status.failed", "boom"), view.lastDebugStatus)
        assertEquals(null, view.lastTextResult)
        p.detach()
    }

    @Test
    fun batteryStateSuccessShowsNonErrorDialog() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses[DeviceDebugCodec.batteryStatusCommand()] = "Current Battery Service state:\n  level: 80"
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSimulateDeviceState?.invoke()

        assertTrue(view.lastTextResult != null)
        assertFalse(view.lastTextResultIsError)
        p.detach()
    }

    @Test
    fun connectivityAndNetworkStatsDiagnosticsShowRawOutputDialog() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["dumpsys connectivity"] = "NetworkAgentInfo{network{WIFI}}"
        adb.responses["dumpsys netstats detail"] = "Active interfaces:\n iface=wlan0"
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onShowConnectivityDiagnostics?.invoke()
        assertTrue(adb.calls.contains("dumpsys connectivity"))
        assertEquals(MyMessageBundle.message("adb.debug.connectivityTitle"), view.lastTextResult?.first)
        assertEquals(MyMessageBundle.message("adb.debug.connectivitySummary"), view.lastTextResult?.second)
        assertEquals("NetworkAgentInfo{network{WIFI}}", view.lastTextResult?.third)
        assertFalse(view.lastTextResultIsError)

        view.onShowNetworkStats?.invoke()
        assertTrue(adb.calls.contains("dumpsys netstats detail"))
        assertEquals(MyMessageBundle.message("adb.debug.networkStatsTitle"), view.lastTextResult?.first)
        assertEquals(MyMessageBundle.message("adb.debug.networkStatsSummary"), view.lastTextResult?.second)
        assertEquals("Active interfaces:\n iface=wlan0", view.lastTextResult?.third)
        assertFalse(view.lastTextResultIsError)
        p.detach()
    }

    @Test
    fun runningDebugActionRejectsFollowUpActionsWithoutQueueingThem() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses[DeviceDebugCodec.batteryStatusCommand()] = "Current Battery Service state:\n  level: 80"
        adb.bugreportEntered = CountDownLatch(1)
        adb.bugreportRelease = CountDownLatch(1)
        val adbSection = AdbCriticalSection()
        val p = presenter(view, adb, ioDispatcher = Dispatchers.IO, adbSection = adbSection)
        p.attach()
        view.refreshComplete.await(3, TimeUnit.SECONDS)
        adb.calls.clear()

        view.onGenerateBugReport?.invoke()
        assertTrue("Bug report should start", adb.bugreportEntered!!.await(3, TimeUnit.SECONDS))
        assertEquals(MyMessageBundle.message("adb.debug.bugreportRunning"), view.lastDebugStatus)
        assertFalse(view.lastDebugStatusIsError)

        // Follow-up actions while the bug report runs are rejected with a busy dialog (not queued).
        view.onSimulateDeviceState?.invoke()
        assertEquals(MyMessageBundle.message("adb.status.busy"), view.lastTextResult?.first)
        assertFalse(view.lastTextResultIsError)
        assertFalse(adb.calls.contains(DeviceDebugCodec.batteryStatusCommand()))

        view.onSwitchChanged?.invoke(DeviceSwitch.STAY_AWAKE, true)
        assertEquals(MyMessageBundle.message("adb.status.busy"), view.lastTextResult?.first)
        assertTrue(view.confirmations.isEmpty())
        assertFalse(adb.calls.contains("settings put global stay_on_while_plugged_in 15"))

        // A key press must not concurrently invoke adb while the critical resource is busy.
        view.onKeyPressed?.invoke(19)
        assertEquals(MyMessageBundle.message("adb.status.busy"), view.lastTextResult?.first)
        assertFalse(adb.calls.contains("key:19"))

        val bugreportDialog = CountDownLatch(1)
        view.textResultShown = bugreportDialog
        adb.bugreportRelease!!.countDown()
        assertTrue("Bug report should finish after release", bugreportDialog.await(3, TimeUnit.SECONDS))
        assertEquals(MyMessageBundle.message("adb.debug.bugreportTitle"), view.lastTextResult?.first)
        assertFalse(view.lastDebugStatusIsError)

        // Once the running action finishes, device actions work again. The bug-report coroutine
        // shows its result dialog before its finally block releases the user-action slot, so wait
        // for the slot to become free before starting the next action.
        awaitActionIdle(adbSection)
        val batteryDialog = CountDownLatch(1)
        view.textResultShown = batteryDialog
        view.onSimulateDeviceState?.invoke()
        assertTrue("Battery dialog should open after the bug report finished", batteryDialog.await(3, TimeUnit.SECONDS))
        assertEquals(MyMessageBundle.message("adb.debug.batteryTitle"), view.lastTextResult?.first)
        p.detach()
    }

    /**
     * The view callback (and the key press latch) fires before the coroutine's finally block
     * releases the user-action slot; wait until a follow-up action is accepted again.
     */
    private fun awaitActionIdle(section: AdbCriticalSection) {
        val deadline = System.currentTimeMillis() + 3000
        while (section.isBusy && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
        }
        assertFalse("User-action slot should be released before the next action", section.isBusy)
    }

    private class EmptyRegistry : DeviceRegistry {
        override fun getDevices(): List<DeviceInfo> = emptyList()
        override fun getCurrentDevice(): DeviceInfo? = null
        override fun selectDevice(device: DeviceInfo?) = Unit
        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override suspend fun connectTcp(ip: String): String = ""
        override suspend fun disconnectTcp(serial: String): String = ""
    }

    @Test
    fun togglingAirplaneAndBluetoothUsesCmdCommands() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.AIRPLANE_MODE, true)
        view.onSwitchChanged?.invoke(DeviceSwitch.BLUETOOTH, false)

        assertTrue(adb.calls.contains("cmd connectivity airplane-mode enable"))
        assertTrue(adb.calls.contains("cmd bluetooth_manager disable"))
        p.detach()
    }

    @Test
    fun enablingPrivateDnsOnlyRevealsHostnameRowAndValidHostnameAppliesMode() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["settings get global private_dns_mode"] = "off"
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onSwitchChanged?.invoke(DeviceSwitch.PRIVATE_DNS, true)
        // hostname mode is applied by the hostname field, not by the switch itself
        assertFalse(adb.calls.any { it == "settings put global private_dns_mode hostname" })

        view.onPrivateDnsHostnameChanged?.invoke("not a host")
        assertEquals(
            com.gitalive.MyMessageBundle.message("adb.dev.switch.privateDnsInvalid"),
            view.lastQuickStatus
        )
        assertFalse(adb.calls.contains("settings put global private_dns_mode hostname"))

        view.onPrivateDnsHostnameChanged?.invoke("dns.example.com")
        assertTrue(adb.calls.contains("settings put global private_dns_mode hostname"))
        assertTrue(adb.calls.contains("settings put global private_dns_specifier dns.example.com"))
        p.detach()
    }

    @Test
    fun disablingPrivateDnsSendsOffAndHidesHostnameRow() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["settings get global private_dns_mode"] = "hostname"
        adb.responses["settings get global private_dns_specifier"] = "dns.example.com"
        val p = presenter(view, adb)
        p.attach()
        assertTrue(view.privateDnsVisible)

        adb.responses["settings get global private_dns_mode"] = "off"
        adb.responses["settings get global private_dns_specifier"] = "null"
        view.onSwitchChanged?.invoke(DeviceSwitch.PRIVATE_DNS, false)

        assertTrue(adb.calls.contains("settings put global private_dns_mode off"))
        assertFalse(view.privateDnsVisible)
        assertEquals(false, view.switchStates[DeviceSwitch.PRIVATE_DNS])
        p.detach()
    }

    @Test
    fun selectingAnotherDeviceRefreshesSwitchStates() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.responses["settings get global wifi_on"] = "1"
        val devices = SimpleRegistry(device)
        val p = presenter(view, adb, devices)
        p.attach()
        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])

        adb.responses["settings get global wifi_on"] = "0"
        val second = DeviceInfo("serial-2", "Pixel 2")
        devices.selectDevice(second)

        assertEquals(second, devices.getCurrentDevice())
        assertEquals(false, view.switchStates[DeviceSwitch.WIFI])
        p.detach()
    }

    @Test
    fun powerActionButtonsFollowDeviceSelection() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val devices = SimpleRegistry(device)
        val p = presenter(view, adb, devices)
        p.attach()
        assertEquals(true, view.powerActionsEnabled)

        devices.selectDevice(null)
        assertEquals(false, view.powerActionsEnabled)

        devices.selectDevice(device)
        assertEquals(true, view.powerActionsEnabled)
        p.detach()
    }

    @Test
    fun attachWithoutSelectedDeviceDisablesPowerActionButtons() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val devices = SimpleRegistry(device).apply { selectDevice(null) }
        val p = presenter(view, adb, devices)
        p.attach()
        assertEquals(false, view.powerActionsEnabled)
        p.detach()
    }

    @Test
    fun switchViewUpdatesRunOnPresenterDispatcher() {
        val viewThread = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-presenter-edt").apply { isDaemon = true }
        }.asCoroutineDispatcher()
        val ioThread = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-adb-io").apply { isDaemon = true }
        }.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + viewThread)
        try {
            val view = RecordingDeviceView()
            val p = DevicePresenter(view, SimpleRegistry(device), ScriptedAdb(), scope, ioThread)
            p.attach()
            assertTrue(view.refreshComplete.await(5, TimeUnit.SECONDS))
            assertTrue(view.viewUpdateThreads.isNotEmpty())
            assertTrue(
                "Unexpected view update threads: ${view.viewUpdateThreads}",
                view.viewUpdateThreads.all { it.startsWith("test-presenter-edt") }
            )
            p.detach()
        } finally {
            scope.cancel()
            viewThread.close()
            ioThread.close()
        }
    }

    @Test
    fun openRunningDevicesRoutesThroughCallbackAndReportsUnavailable() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        var opened = 0
        val p = presenter(view, adb, openRunningDevices = { opened++; true })
        p.attach()

        view.onOpenRunningDevices?.invoke()
        assertEquals(1, opened)

        val failingView = RecordingDeviceView()
        val failing = presenter(failingView, adb, openRunningDevices = { false })
        failing.attach()
        failingView.onOpenRunningDevices?.invoke()
        assertEquals(
            com.gitalive.MyMessageBundle.message("adb.device.runningDevicesUnavailable"),
            failingView.lastQuickStatus
        )
        p.detach()
        failing.detach()
    }

    @Test
    fun openLogcatRoutesThroughCallbackAndReportsUnavailable() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        var opened = 0
        val p = presenter(view, adb, openLogcat = { opened++; true })
        p.attach()

        view.onOpenLogcat?.invoke()
        assertEquals(1, opened)
        p.detach()

        val failingView = RecordingDeviceView()
        val failing = presenter(failingView, adb, openLogcat = { false })
        failing.attach()
        failingView.onOpenLogcat?.invoke()
        assertEquals(MyMessageBundle.message("adb.dev.logcatUnavailable"), failingView.lastQuickStatus)
        assertTrue(failingView.lastQuickStatusIsError)
        failing.detach()
    }

    @Test
    fun openProfilerRoutesThroughCallbackAndReportsUnavailableOnDebugStatus() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        var opened = 0
        val p = presenter(view, adb, openProfiler = { opened++; true })
        p.attach()

        view.onOpenProfiler?.invoke()
        assertEquals(1, opened)
        p.detach()

        val failingView = RecordingDeviceView()
        val failing = presenter(failingView, adb, openProfiler = { false })
        failing.attach()
        failingView.onOpenProfiler?.invoke()
        assertEquals(MyMessageBundle.message("adb.dev.profilerUnavailable"), failingView.lastDebugStatus)
        assertTrue(failingView.lastDebugStatusIsError)
        failing.detach()
    }

    private class SimpleRegistry(initial: DeviceInfo) : DeviceRegistry {
        private var current: DeviceInfo? = initial
        private val selectionListeners = mutableListOf<(DeviceInfo?) -> Unit>()

        override fun getDevices(): List<DeviceInfo> = listOfNotNull(current)
        override fun getCurrentDevice(): DeviceInfo? = current
        override fun selectDevice(device: DeviceInfo?) {
            if (current == device) return
            current = device
            selectionListeners.forEach { it(device) }
        }
        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override fun addDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
            selectionListeners += listener
        }
        override fun removeDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
            selectionListeners -= listener
        }
        override suspend fun connectTcp(ip: String): String = ""
        override suspend fun disconnectTcp(serial: String): String = ""
    }

    private class ScriptedAdb : AdbCommands {
        val calls = mutableListOf<String>()
        val responses = mutableMapOf<String, String>()

        var debugLayout = false
        var showTouches = false
        var pointerLocation = false
        var forceRtl = false
        var stayAwakeMask = 0
        var nightMode = "no"
        var alwaysFinishActivities = false
        var animationScales = listOf("1.0", "1.0", "1.0")

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            calls += command
            if (command == AdbShellCommands.READ_SWITCH_SNAPSHOT) {
                responses[command]?.let { return it }
                return snapshotOutput()
            }
            return commandOutput(command)
        }

        private fun snapshotOutput(): String = listOf(
            AdbShellCommands.SnapshotMarker.WIFI to "settings get global wifi_on",
            AdbShellCommands.SnapshotMarker.MOBILE_DATA to "settings get global mobile_data",
            AdbShellCommands.SnapshotMarker.AIRPLANE_MODE to "cmd connectivity airplane-mode",
            AdbShellCommands.SnapshotMarker.BLUETOOTH to "settings get global bluetooth_on",
            AdbShellCommands.SnapshotMarker.PRIVATE_DNS_MODE to "settings get global private_dns_mode",
            AdbShellCommands.SnapshotMarker.PRIVATE_DNS_SPECIFIER to "settings get global private_dns_specifier",
            AdbShellCommands.SnapshotMarker.SHOW_TOUCHES to "settings get system show_touches",
            AdbShellCommands.SnapshotMarker.POINTER_LOCATION to "settings get system pointer_location",
            AdbShellCommands.SnapshotMarker.FORCE_RTL_GLOBAL to "settings get global debug.force_rtl",
            AdbShellCommands.SnapshotMarker.FORCE_RTL_PROPERTY to AdbShellCommands.READ_FORCE_RTL_PROPERTY,
            AdbShellCommands.SnapshotMarker.STAY_AWAKE to "settings get global stay_on_while_plugged_in",
            AdbShellCommands.SnapshotMarker.NIGHT_MODE to "cmd uimode night",
            AdbShellCommands.SnapshotMarker.ALWAYS_FINISH_ACTIVITIES to "settings get global always_finish_activities",
            AdbShellCommands.SnapshotMarker.ANIMATION_SCALES to AdbShellCommands.READ_ANIMATION_SCALES,
        ).joinToString("\n") { (marker, command) -> "$marker\n${commandOutput(command)}" }

        private fun commandOutput(command: String): String {
            if (command == "getprop debug.layout") return debugLayout.toString()
            if (command.startsWith("setprop debug.layout ")) {
                debugLayout = command.endsWith("true")
            }
            if (command.startsWith("settings put system show_touches ")) {
                showTouches = command.endsWith("1")
                return ""
            }
            if (command == "settings get system show_touches") return if (showTouches) "1" else "0"
            if (command.startsWith("settings put system pointer_location ")) {
                pointerLocation = command.endsWith("1")
                return ""
            }
            if (command == "settings get system pointer_location") return if (pointerLocation) "1" else "0"
            if (command.startsWith("settings put global debug.force_rtl ")) {
                forceRtl = command.contains("1;")
                return ""
            }
            if (command == "settings get global debug.force_rtl") return if (forceRtl) "1" else "0"
            if (command == AdbShellCommands.READ_FORCE_RTL_PROPERTY) return if (forceRtl) "true" else "false"
            if (command.startsWith("settings put global stay_on_while_plugged_in ")) {
                stayAwakeMask = command.substringAfterLast(' ').toIntOrNull() ?: 0
                return ""
            }
            if (command == "settings get global stay_on_while_plugged_in") return stayAwakeMask.toString()
            if (command == "cmd uimode night") return "Night mode: $nightMode"
            if (command.startsWith("cmd uimode night ")) {
                nightMode = command.substringAfterLast(' ')
                return "Night mode: $nightMode"
            }
            if (command.startsWith("settings put global always_finish_activities ")) {
                alwaysFinishActivities = command.endsWith("1")
                return ""
            }
            if (command == "settings get global always_finish_activities") {
                return if (alwaysFinishActivities) "1" else "0"
            }
            if (command.startsWith("settings put global window_animation_scale ")) {
                val value = command.substringAfter("window_animation_scale ").substringBefore(';').trim()
                animationScales = listOf(value, value, value)
                return ""
            }
            if (command == AdbShellCommands.READ_ANIMATION_SCALES) return animationScales.joinToString("\n")
            if (command.startsWith("settings put global private_dns_mode ")) {
                privateDnsMode = command.substringAfterLast(' ')
                return ""
            }
            if (command.startsWith("settings put global private_dns_specifier ")) {
                privateDnsMode = "hostname"
                return ""
            }
            responses[command]?.let { return it }
            if (command == "settings get global private_dns_mode") return privateDnsMode
            return ""
        }

        var privateDnsMode = "off"

        var keyEntered: CountDownLatch? = null
        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String {
            calls += "key:$key"
            keyEntered?.countDown()
            return ""
        }
        override suspend fun sendKeyCombination(device: DeviceInfo, keys: String, displayId: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String): String = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = ""
        override suspend fun reboot(device: DeviceInfo): String {
            calls += "reboot:${device.serial}"
            return ""
        }

        override suspend fun shutdown(device: DeviceInfo): String {
            calls += "shutdown:${device.serial}"
            return ""
        }
        override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>): String = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String>): String = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String): String = ""
        var bugreportEntered: CountDownLatch? = null
        var bugreportRelease: CountDownLatch? = null
        override suspend fun bugreport(device: DeviceInfo, localPath: String): String {
            calls += "bugreport:$localPath"
            bugreportEntered?.countDown()
            bugreportRelease?.await(5, TimeUnit.SECONDS)
            return ""
        }
        var rawOutput = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>): String {
            calls += "raw:" + args.joinToString(" ")
            return rawOutput
        }
    }

    private class RecordingDeviceView : DeviceView {
        override var onQuickCommand: ((String) -> Unit)? = null
        override var onReboot: (() -> Unit)? = null
        override var onShutdown: (() -> Unit)? = null
        override var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)? = null
        override var onPrivateDnsHostnameChanged: ((String) -> Unit)? = null
        override var onNightModeChanged: ((NightMode) -> Unit)? = null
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
        val switchStates = mutableMapOf<DeviceSwitch, Boolean>()
        val switchBusy = mutableMapOf<DeviceSwitch, Boolean>()
        val viewUpdateThreads = mutableListOf<String>()
        val refreshComplete = CountDownLatch(1)
        /** Every confirmation prompt recorded as (title, message). */
        val confirmations = mutableListOf<Pair<String, String>>()
        var confirmResult = true
        /** Optional hook invoked inside [confirm] to simulate changes while the dialog is open. */
        var onConfirm: (() -> Unit)? = null
        var privateDnsVisible = false
        var privateDnsHostname = ""
        var lastNightMode: NightMode? = null
        var nightModeBusyState = false
        var powerActionsEnabled: Boolean? = null
        var shownDeviceInfo: List<SystemInfoItem>? = null
        var lastTextResult: Triple<String, String, String>? = null
        var lastDebugStatus = ""
        var lastQuickStatus = ""
        var lastQuickStatusIsError = false
        var lastDebugStatusIsError = false
        var lastTextResultIsError = false
        var textResultShown: CountDownLatch? = null
        var debugStatusShown: CountDownLatch? = null

        override fun setQuickCommandStatus(message: String, tooltip: String?, isError: Boolean) {
            lastQuickStatus = message
            lastQuickStatusIsError = isError
        }

        override fun setSwitchState(switch: DeviceSwitch, enabled: Boolean) {
            viewUpdateThreads += Thread.currentThread().name
            switchStates[switch] = enabled
            if (switch == DeviceSwitch.STAY_AWAKE) refreshComplete.countDown()
        }

        override fun setSwitchBusy(switch: DeviceSwitch, busy: Boolean) {
            switchBusy[switch] = busy
        }

        override fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String) {
            viewUpdateThreads += Thread.currentThread().name
            privateDnsVisible = visible
            privateDnsHostname = hostname
        }

        override fun setNightMode(mode: NightMode) {
            viewUpdateThreads += Thread.currentThread().name
            lastNightMode = mode
        }

        override fun setNightModeBusy(busy: Boolean) {
            nightModeBusyState = busy
        }

        override fun setPowerActionsEnabled(enabled: Boolean) {
            powerActionsEnabled = enabled
        }

        override fun showDeviceInfoDialog(items: List<SystemInfoItem>) {
            shownDeviceInfo = items
        }

        override fun showTextResultDialog(title: String, summary: String, output: String, isError: Boolean) {
            lastTextResult = Triple(title, summary, output)
            lastTextResultIsError = isError
            textResultShown?.countDown()
        }

        override fun setDebugStatus(message: String, tooltip: String?, isError: Boolean) {
            lastDebugStatus = message
            lastDebugStatusIsError = isError
            debugStatusShown?.countDown()
        }

        override fun confirm(title: String, message: String): Boolean {
            confirmations += title to message
            onConfirm?.invoke()
            return confirmResult
        }
    }
}
