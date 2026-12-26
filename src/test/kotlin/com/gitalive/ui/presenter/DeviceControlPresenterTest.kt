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
        adb.responses["cmd bluetooth_manager status"] = "Bluetooth is enabled"
        adb.responses["settings get global private_dns_specifier"] = "dns.example.com"
        adb.debugLayout = true
        adb.privateDnsMode = "hostname"

        val p = presenter(view, adb)
        p.attach()

        assertEquals(true, view.switchStates[DeviceSwitch.WIFI])
        assertEquals(false, view.switchStates[DeviceSwitch.MOBILE_DATA])
        assertEquals(true, view.switchStates[DeviceSwitch.LAYOUT_BOUNDS])
        assertEquals(true, view.switchStates[DeviceSwitch.AIRPLANE_MODE])
        assertEquals(true, view.switchStates[DeviceSwitch.BLUETOOTH])
        assertEquals(true, view.switchStates[DeviceSwitch.PRIVATE_DNS])
        assertTrue(view.privateDnsVisible)
        assertEquals("dns.example.com", view.privateDnsHostname)
        p.detach()
    }

    @Test
    fun togglingLayoutBoundsSendsSetpropAndPokeThenRefreshes() {
        val view = RecordingDeviceView()
        val adb = ScriptedAdb()
        adb.debugLayout = true
        val p = presenter(view, adb)
        p.attach()
        adb.calls.clear()

        adb.debugLayout = true
        view.onSwitchChanged?.invoke(DeviceSwitch.LAYOUT_BOUNDS, false)

        assertEquals(
            "setprop debug.layout false; service call activity 1599295570",
            adb.calls.first()
        )
        assertTrue(adb.calls.contains("getprop debug.layout"))
        assertEquals(false, view.switchStates[DeviceSwitch.LAYOUT_BOUNDS])
        assertEquals(false, view.switchBusy[DeviceSwitch.LAYOUT_BOUNDS])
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

        override suspend fun executeShell(device: DeviceInfo, command: String): String {
            calls += command
            if (command == "getprop debug.layout") return debugLayout.toString()
            if (command.startsWith("setprop debug.layout ")) {
                debugLayout = command.endsWith("true")
            }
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

        override suspend fun sendKeyEvent(device: DeviceInfo, key: String, displayId: String): String = ""
        override suspend fun sendText(device: DeviceInfo, text: String, displayId: String): String = ""
        override suspend fun startIntent(device: DeviceInfo, uri: String, action: String): String = ""
        override suspend fun uninstallApp(device: DeviceInfo, packageName: String): String = ""
        override suspend fun reboot(device: DeviceInfo): String = ""
        override suspend fun installApk(device: DeviceInfo, apkPath: String, args: List<String>): String = ""
        override suspend fun installMultipleApks(device: DeviceInfo, apkPaths: List<String>, args: List<String>): String = ""
        override suspend fun pushFile(device: DeviceInfo, localPath: String, remotePath: String): String = ""
        override suspend fun runRawAdb(device: DeviceInfo, args: List<String>): String = ""
    }

    private class RecordingDeviceView : DeviceView {
        override var onQuickCommand: ((String) -> Unit)? = null
        override var onReboot: (() -> Unit)? = null
        override var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)? = null
        override var onPrivateDnsHostnameChanged: ((String) -> Unit)? = null
        override var onOpenRunningDevices: (() -> Unit)? = null
        override var onShowDeviceInfo: (() -> Unit)? = null
        val switchStates = mutableMapOf<DeviceSwitch, Boolean>()
        val switchBusy = mutableMapOf<DeviceSwitch, Boolean>()
        var privateDnsVisible = false
        var privateDnsHostname = ""
        var shownDeviceInfo: List<SystemInfoItem>? = null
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
    }
}
