package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceSwitchCodec
import com.gitalive.domain.SystemInfoItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Device control presenter: switch states, quick commands, Running Devices jump and device info.
 * Switch operations are serialized by [switchMutex] so rapid toggles cannot interleave
 * apply/refresh sequences.
 */
class DevicePresenter(
    private val view: DeviceView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val openRunningDevices: (() -> Boolean)? = null,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"
    }

    override val log = logger<DevicePresenter>()
    private var attached = false
    private val switchMutex = Mutex()

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onSwitchChanged = { switch, enabled -> setSwitch(switch, enabled) }
        view.onPrivateDnsHostnameChanged = { hostname -> setPrivateDnsHostname(hostname) }
        view.onOpenRunningDevices = { openRunningDevicesWindow() }
        view.onShowDeviceInfo = { showDeviceInfo() }
        readAllSwitches()
    }

    override fun detach() {
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onSwitchChanged = null
        view.onPrivateDnsHostnameChanged = null
        view.onOpenRunningDevices = null
        view.onShowDeviceInfo = null
    }

    private fun openRunningDevicesWindow() {
        val opener = openRunningDevices ?: return
        launchSafely("open Running Devices") {
            val opened = withContext(ioDispatcher) { opener() }
            if (!opened) {
                view.setQuickCommandStatus(MyMessageBundle.message("adb.device.runningDevicesUnavailable"), null)
            }
        }
    }

    private fun showDeviceInfo() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("collect device system info") {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, com.gitalive.domain.SystemInfoReport.buildProbeCommand())
            }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setQuickCommandStatus(
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    output.ifEmpty { null }
                )
                return@launchSafely
            }
            val items = com.gitalive.domain.SystemInfoReport.parse(output) { key ->
                MyMessageBundle.message("adb.sysinfo.device.$key")
            }
            view.showDeviceInfoDialog(items)
        }
    }

    private fun readAllSwitches() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("refresh device switches") {
            switchMutex.withLock {
                withContext(ioDispatcher) { refreshSwitches(device) }
            }
        }
    }

    private suspend fun refreshSwitches(device: com.gitalive.model.DeviceInfo) {
        val wifi = adb.executeShell(device, AdbShellCommands.READ_WIFI)
        view.setSwitchState(DeviceSwitch.WIFI, DeviceSwitchCodec.parseSettingsFlag(wifi))
        val data = adb.executeShell(device, AdbShellCommands.READ_MOBILE_DATA)
        view.setSwitchState(DeviceSwitch.MOBILE_DATA, DeviceSwitchCodec.parseSettingsFlag(data))
        val bounds = adb.executeShell(device, AdbShellCommands.READ_LAYOUT_BOUNDS)
        view.setSwitchState(DeviceSwitch.LAYOUT_BOUNDS, DeviceSwitchCodec.parseLayoutBounds(bounds))
        val airplane = adb.executeShell(device, AdbShellCommands.READ_AIRPLANE_MODE)
        view.setSwitchState(DeviceSwitch.AIRPLANE_MODE, DeviceSwitchCodec.parseAirplaneMode(airplane))
        val bluetooth = adb.executeShell(device, AdbShellCommands.READ_BLUETOOTH)
        view.setSwitchState(DeviceSwitch.BLUETOOTH, DeviceSwitchCodec.parseBluetooth(bluetooth))
        val dnsMode = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_MODE)
        val mode = DeviceSwitchCodec.parsePrivateDnsMode(dnsMode)
        view.setSwitchState(DeviceSwitch.PRIVATE_DNS, mode != AdbShellCommands.PRIVATE_DNS_OFF)
        val specifier = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_SPECIFIER)
        view.setPrivateDnsHostnameVisible(
            mode == AdbShellCommands.PRIVATE_DNS_HOSTNAME,
            DeviceSwitchCodec.parsePrivateDnsSpecifier(specifier)
        )
    }

    private fun setSwitch(switch: DeviceSwitch, enabled: Boolean) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("toggle ${switch.name}") {
            switchMutex.withLock {
                view.setSwitchBusy(switch, true)
                val command = switchCommand(switch, enabled)
                if (command != null) {
                    val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
                    val error = errorOf(output)
                    if (error != null) {
                        view.setQuickCommandStatus(
                            MyMessageBundle.message("adb.status.failed", error),
                            output.ifEmpty { null }
                        )
                    }
                }
                withContext(ioDispatcher) { refreshSwitches(device) }
                view.setSwitchBusy(switch, false)
            }
        }
    }

    /** Returns the shell command for a switch change; null when the switch only reveals the hostname row. */
    private fun switchCommand(switch: DeviceSwitch, enabled: Boolean): String? = when (switch) {
        DeviceSwitch.WIFI -> if (enabled) AdbShellCommands.WIFI_ON else AdbShellCommands.WIFI_OFF
        DeviceSwitch.MOBILE_DATA -> if (enabled) AdbShellCommands.DATA_ON else AdbShellCommands.DATA_OFF
        DeviceSwitch.LAYOUT_BOUNDS -> AdbShellCommands.setLayoutBounds(enabled)
        DeviceSwitch.AIRPLANE_MODE -> if (enabled) AdbShellCommands.AIRPLANE_ON else AdbShellCommands.AIRPLANE_OFF
        DeviceSwitch.BLUETOOTH -> if (enabled) AdbShellCommands.BLUETOOTH_ON else AdbShellCommands.BLUETOOTH_OFF
        DeviceSwitch.PRIVATE_DNS -> if (enabled) null else AdbShellCommands.setPrivateDnsMode(AdbShellCommands.PRIVATE_DNS_OFF)
    }

    private fun setPrivateDnsHostname(hostname: String) {
        val device = devices.getCurrentDevice() ?: return
        val trimmed = hostname.trim()
        if (!DeviceSwitchCodec.isValidHostname(trimmed)) {
            view.setQuickCommandStatus(MyMessageBundle.message("adb.dev.switch.privateDnsInvalid"), null)
            return
        }
        launchSafely("set private DNS hostname") {
            switchMutex.withLock {
                view.setSwitchBusy(DeviceSwitch.PRIVATE_DNS, true)
                val modeOutput = withContext(ioDispatcher) {
                    adb.executeShell(device, AdbShellCommands.setPrivateDnsMode(AdbShellCommands.PRIVATE_DNS_HOSTNAME))
                }
                val error = errorOf(modeOutput)
                    ?: withContext(ioDispatcher) {
                        errorOf(adb.executeShell(device, AdbShellCommands.setPrivateDnsSpecifier(trimmed)))
                    }
                if (error != null) {
                    view.setQuickCommandStatus(
                        MyMessageBundle.message("adb.status.failed", error),
                        modeOutput.ifEmpty { null }
                    )
                }
                withContext(ioDispatcher) { refreshSwitches(device) }
                view.setSwitchBusy(DeviceSwitch.PRIVATE_DNS, false)
            }
        }
    }

    private fun errorOf(output: String): String? {
        if (!output.startsWith(ADB_ERROR_PREFIX)) return null
        return output.removePrefix(ADB_ERROR_PREFIX).trim()
    }

    private fun runQuickCommand(command: String) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely(
            "run device command",
            onError = {
                view.setQuickCommandStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) {
                when (val parsed = AdbCommandLine.parse(command)) {
                    is AdbCommandLine.Command.Shell -> adb.executeShell(device, parsed.command)
                    is AdbCommandLine.Command.RawAdb -> adb.runRawAdb(device, parsed.args)
                }
            }.trim()
            view.setQuickCommandStatus(quickCommandStatusMessage(output), output.ifEmpty { null })
        }
    }

    private fun quickCommandStatusMessage(output: String): String {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            val detail = output.removePrefix(ADB_ERROR_PREFIX).trim()
            return MyMessageBundle.message("adb.status.failed", detail)
        }
        return output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private fun rebootDevice() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("reboot device") {
            withContext(ioDispatcher) { adb.reboot(device) }
        }
    }
}
