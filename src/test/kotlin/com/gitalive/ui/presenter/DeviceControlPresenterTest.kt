package com.gitalive.ui.presenter

import com.gitalive.domain.SystemInfoItem
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControlPresenterTest {

    private val device = DeviceInfo("serial-1", "Pixel")

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun presenter(
        view: RecordingDeviceView,
        adb: ScriptedAdb,
        devices: DeviceRegistry = SimpleRegistry(device),
        openRunningDevices: () -> Boolean = { true },
    ) = DevicePresenter(view, devices, adb, scope(), Dispatchers.Unconfined, openRunningDevices)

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

        val p = presenter(view, adb)
        p.attach()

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
    fun dpadKeyPressSendsKeyCodeToAdb() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.onKeyPressed?.invoke(19)
        view.onKeyPressed?.invoke(23)
        view.onKeyPressed?.invoke(20)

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
    fun switchToggleCancelledByConfirmationDoesNotRunCommandAndRevertsState() {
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
    fun rebootRequiresConfirmationBeforeSendingCommand() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        view.confirmResult = false
        view.onReboot?.invoke()
        assertEquals(1, view.confirmations.size)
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
        p.detach()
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

    private class SimpleRegistry(private val device: DeviceInfo) : DeviceRegistry {
        override fun getDevices(): List<DeviceInfo> = listOf(device)
        override fun getCurrentDevice(): DeviceInfo = device
        override fun selectDevice(device: DeviceInfo?) = Unit
        override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) = Unit
        override suspend fun connectTcp(ip: String): String = ""
    }

    private class ScriptedAdb : AdbCommands {
        val calls = mutableListOf<String>()
        val responses = mutableMapOf<String, String>()

        var debugLayout = false
        var showTouches = false
        var pointerLocation = false
        var forceRtl = false
        var stayAwakeMask = 0

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            calls += command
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
            if (command.startsWith("settings put global stay_on_while_plugged_in ")) {
                stayAwakeMask = command.substringAfterLast(' ').toIntOrNull() ?: 0
                return ""
            }
            if (command == "settings get global stay_on_while_plugged_in") return stayAwakeMask.toString()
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

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String {
            calls += "key:$key"
            return ""
        }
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
        override var onOpenRunningDevices: (() -> Unit)? = null
        override var onShowDeviceInfo: (() -> Unit)? = null
        override var onKeyPressed: ((Int) -> Unit)? = null
        override var onGenerateBugReport: (() -> Unit)? = null
        override var onArtCompileState: (() -> Unit)? = null
        override var onSimulateDeviceState: (() -> Unit)? = null
        override var onShowActivitySnapshot: (() -> Unit)? = null
        val switchStates = mutableMapOf<DeviceSwitch, Boolean>()
        val switchBusy = mutableMapOf<DeviceSwitch, Boolean>()
        /** Every confirmation prompt recorded as (title, message). */
        val confirmations = mutableListOf<Pair<String, String>>()
        var confirmResult = true
        var privateDnsVisible = false
        var privateDnsHostname = ""
        var shownDeviceInfo: List<SystemInfoItem>? = null
        var lastTextResult: Triple<String, String, String>? = null
        var lastDebugStatus = ""
        var lastQuickStatus = ""

        override fun setQuickCommandStatus(message: String, tooltip: String?) {
            lastQuickStatus = message
        }

        override fun setSwitchState(switch: DeviceSwitch, enabled: Boolean) {
            switchStates[switch] = enabled
        }

        override fun setSwitchBusy(switch: DeviceSwitch, busy: Boolean) {
            switchBusy[switch] = busy
        }

        override fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String) {
            privateDnsVisible = visible
            privateDnsHostname = hostname
        }

        override fun showDeviceInfoDialog(items: List<SystemInfoItem>) {
            shownDeviceInfo = items
        }

        override fun showTextResultDialog(title: String, summary: String, output: String) {
            lastTextResult = Triple(title, summary, output)
        }

        override fun setDebugStatus(message: String, tooltip: String?) {
            lastDebugStatus = message
        }

        override fun confirm(title: String, message: String): Boolean {
            confirmations += title to message
            return confirmResult
        }
    }
}
