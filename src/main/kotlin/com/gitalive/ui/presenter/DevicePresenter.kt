package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceDebugCodec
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
    private val projectBasePath: String? = null,
    private val devicePackage: String = "",
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"
    }

    override val log = logger<DevicePresenter>()
    private var attached = false
    private val switchMutex = Mutex()
    private val deviceChangeListener: (List<com.gitalive.model.DeviceInfo>) -> Unit = { readAllSwitches() }

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onShutdown = { shutdownDevice() }
        view.onSwitchChanged = { switch, enabled -> setSwitch(switch, enabled) }
        view.onPrivateDnsHostnameChanged = { hostname -> setPrivateDnsHostname(hostname) }
        view.onOpenRunningDevices = { openRunningDevicesWindow() }
        view.onShowDeviceInfo = { showDeviceInfo() }
        view.onKeyPressed = { keyCode -> sendKeyEvent(keyCode) }
        view.onGenerateBugReport = { generateBugReport() }
        view.onArtCompileState = { showArtCompileState() }
        view.onSimulateDeviceState = { showBatteryStateDialog() }
        view.onShowActivitySnapshot = { showActivitySnapshot() }
        devices.addDeviceChangeListener(deviceChangeListener)
        readAllSwitches()
    }

    override fun detach() {
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onShutdown = null
        view.onSwitchChanged = null
        view.onPrivateDnsHostnameChanged = null
        view.onOpenRunningDevices = null
        view.onShowDeviceInfo = null
        view.onKeyPressed = null
        view.onGenerateBugReport = null
        view.onArtCompileState = null
        view.onSimulateDeviceState = null
        view.onShowActivitySnapshot = null
        devices.removeDeviceChangeListener(deviceChangeListener)
    }

    private fun openRunningDevicesWindow() {
        val opener = openRunningDevices ?: return
        launchSafely("open Running Devices") {
            // ToolWindow.show()/activate() must run on the EDT; launchSafely runs on the presenter EDT scope.
            val opened = opener()
            if (!opened) {
                view.setQuickCommandStatus(MyMessageBundle.message("adb.device.runningDevicesUnavailable"), null)
            }
        }
    }

    private fun sendKeyEvent(keyCode: Int) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("send key event $keyCode", onError = {
            view.setQuickCommandStatus(MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), null)
        }) {
            val output = withContext(ioDispatcher) { adb.sendKeyEvent(device, keyCode.toString()) }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setQuickCommandStatus(
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    output.ifEmpty { null }
                )
            }
        }
    }

    /** Writes a bugreport zip under the project's build directory and reports the resulting path. */
    private fun generateBugReport() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("generate bug report") {
            val outputPath = withContext(ioDispatcher) {
                val base = projectBasePath ?: System.getProperty("java.io.tmpdir")
                val dir = java.io.File(base, "bugreports")
                dir.mkdirs()
                val name = "bugreport_${device.serial.replace(Regex("[^A-Za-z0-9._-]"), "_")}_${System.currentTimeMillis()}.zip"
                val target = java.io.File(dir, name).absolutePath
                adb.bugreport(device, target).let { result -> target to result }
            }
            val (target, result) = outputPath
            val summary = if (result.startsWith(ADB_ERROR_PREFIX)) {
                MyMessageBundle.message("adb.status.failed", result.removePrefix(ADB_ERROR_PREFIX).trim())
            } else {
                MyMessageBundle.message("adb.debug.bugreportDone", target)
            }
            view.setDebugStatus(summary, result.ifEmpty { null })
            view.showTextResultDialog(MyMessageBundle.message("adb.debug.bugreportTitle"), summary, result)
        }
    }

    private fun showArtCompileState() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("read ART compile state") {
            val output = withContext(ioDispatcher) {
                val pkg = devicePackage.ifBlank { topPackage(device) }
                if (pkg.isBlank()) return@withContext "ERROR: no package specified"
                adb.executeShell(device, DeviceDebugCodec.artCompileStateCommand(pkg))
            }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setDebugStatus(MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()), output.ifEmpty { null })
                return@launchSafely
            }
            val state = DeviceDebugCodec.parseArtCompileState(output).ifEmpty { output.take(800) }
            view.showTextResultDialog(
                MyMessageBundle.message("adb.debug.artCompileTitle"),
                MyMessageBundle.message("adb.debug.artCompileSummary"),
                state
            )
        }
    }

    private fun showBatteryStateDialog() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("read battery state") {
            val output = withContext(ioDispatcher) { adb.executeShell(device, DeviceDebugCodec.batteryStatusCommand()) }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setDebugStatus(MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()), output.ifEmpty { null })
                return@launchSafely
            }
            view.showTextResultDialog(
                MyMessageBundle.message("adb.debug.batteryTitle"),
                MyMessageBundle.message("adb.debug.batterySummary"),
                output
            )
        }
    }

    private fun showActivitySnapshot() {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("read activity snapshot") {
            val output = withContext(ioDispatcher) { adb.executeShell(device, DeviceDebugCodec.ACTIVITY_SNAPSHOT_COMMAND) }
            if (output.startsWith(ADB_ERROR_PREFIX)) {
                view.setDebugStatus(MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()), output.ifEmpty { null })
                return@launchSafely
            }
            val pairs = DeviceDebugCodec.parseActivitySnapshot(output)
            val text = pairs.joinToString("\n") { (k, v) -> "${MyMessageBundle.message("adb.debug.snapshot.$k")}: $v" }
            view.showTextResultDialog(
                MyMessageBundle.message("adb.debug.snapshotTitle"),
                MyMessageBundle.message("adb.debug.snapshotSummary"),
                text.ifEmpty { output }
            )
        }
    }

    /** Resolves the foreground package from the top resumed activity; empty when unknown. */
    private suspend fun topPackage(device: com.gitalive.model.DeviceInfo): String {
        val snapshot = adb.executeShell(device, "dumpsys activity activities | grep -m1 topResumedActivity")
        val match = Regex("[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+").find(snapshot)
        return match?.value?.substringBefore('/') ?: ""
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
        val airplane = adb.executeShell(device, AdbShellCommands.READ_AIRPLANE_MODE)
        view.setSwitchState(DeviceSwitch.AIRPLANE_MODE, DeviceSwitchCodec.parseAirplaneMode(airplane))
        val bluetooth = adb.executeShell(device, AdbShellCommands.READ_BLUETOOTH)
        view.setSwitchState(DeviceSwitch.BLUETOOTH, DeviceSwitchCodec.parseSettingsFlag(bluetooth))
        val dnsMode = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_MODE)
        val mode = DeviceSwitchCodec.parsePrivateDnsMode(dnsMode)
        view.setSwitchState(DeviceSwitch.PRIVATE_DNS, mode != AdbShellCommands.PRIVATE_DNS_OFF)
        val specifier = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_SPECIFIER)
        view.setPrivateDnsHostnameVisible(
            mode == AdbShellCommands.PRIVATE_DNS_HOSTNAME,
            DeviceSwitchCodec.parsePrivateDnsSpecifier(specifier)
        )
        val touches = adb.executeShell(device, AdbShellCommands.READ_SHOW_TOUCHES)
        view.setSwitchState(DeviceSwitch.SHOW_TOUCHES, DeviceSwitchCodec.parseSystemFlag(touches))
        val pointer = adb.executeShell(device, AdbShellCommands.READ_POINTER_LOCATION)
        view.setSwitchState(DeviceSwitch.POINTER_LOCATION, DeviceSwitchCodec.parseSystemFlag(pointer))
        val rtlGlobal = adb.executeShell(device, AdbShellCommands.READ_FORCE_RTL)
        val rtl = DeviceSwitchCodec.parseForceRtlGlobal(rtlGlobal) ?: DeviceSwitchCodec.parseForceRtlProperty(
            adb.executeShell(device, "getprop ${AdbShellCommands.FORCE_RTL_PROPERTY}")
        )
        view.setSwitchState(DeviceSwitch.FORCE_RTL, rtl)
        val stayAwake = adb.executeShell(device, AdbShellCommands.READ_STAY_AWAKE)
        view.setSwitchState(DeviceSwitch.STAY_AWAKE, DeviceSwitchCodec.parseStayAwake(stayAwake))
    }

    private fun setSwitch(switch: DeviceSwitch, enabled: Boolean) {
        val device = devices.getCurrentDevice() ?: return
        val message = MyMessageBundle.message(
            "adb.dev.confirm.switch",
            MyMessageBundle.message(switch.labelKey()),
            MyMessageBundle.message(if (enabled) "adb.dev.switch.on" else "adb.dev.switch.off")
        )
        if (!view.confirm(MyMessageBundle.message("adb.dev.confirm.title"), message)) {
            // A cancelled toggle must snap the control back to the state read from the device.
            view.setSwitchState(switch, !enabled)
            return
        }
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
        DeviceSwitch.AIRPLANE_MODE -> if (enabled) AdbShellCommands.AIRPLANE_ON else AdbShellCommands.AIRPLANE_OFF
        DeviceSwitch.BLUETOOTH -> if (enabled) AdbShellCommands.BLUETOOTH_ON else AdbShellCommands.BLUETOOTH_OFF
        DeviceSwitch.PRIVATE_DNS -> if (enabled) null else AdbShellCommands.setPrivateDnsMode(AdbShellCommands.PRIVATE_DNS_OFF)
        DeviceSwitch.SHOW_TOUCHES -> AdbShellCommands.setShowTouches(enabled)
        DeviceSwitch.POINTER_LOCATION -> AdbShellCommands.setPointerLocation(enabled)
        DeviceSwitch.FORCE_RTL -> AdbShellCommands.setForceRtl(enabled)
        DeviceSwitch.STAY_AWAKE -> AdbShellCommands.setStayAwake(enabled)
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
            if (command.startsWith("adb root")) {
                showTempRootResult(output)
            }
        }
    }

    /** Shows the adb root outcome in a dialog because adb exists/errors are easy to miss in the status line. */
    private fun showTempRootResult(output: String) {
        val summary = quickCommandStatusMessage(output).ifEmpty {
            MyMessageBundle.message("adb.dev.tempRootDone")
        }
        view.showTextResultDialog(
            MyMessageBundle.message("adb.dev.tempRootResultTitle"),
            summary,
            output
        )
    }

    private fun quickCommandStatusMessage(output: String): String {
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            val detail = output.removePrefix(ADB_ERROR_PREFIX).trim()
            return MyMessageBundle.message("adb.status.failed", detail)
        }
        return output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private fun shutdownDevice() {
        val device = devices.getCurrentDevice() ?: return
        if (!view.confirm(
                MyMessageBundle.message("adb.dev.confirm.title"),
                MyMessageBundle.message("adb.dev.confirm.shutdown", device.serial)
            )
        ) {
            return
        }
        launchSafely("shutdown device") {
            withContext(ioDispatcher) { adb.shutdown(device) }
        }
    }

    private fun rebootDevice() {
        val device = devices.getCurrentDevice() ?: return
        if (!view.confirm(
                MyMessageBundle.message("adb.dev.confirm.title"),
                MyMessageBundle.message("adb.dev.confirm.reboot", device.serial)
            )
        ) {
            return
        }
        launchSafely("reboot device") {
            withContext(ioDispatcher) { adb.reboot(device) }
        }
    }

    /** Message key of the switch label shown in the confirmation dialog. */
    private fun DeviceSwitch.labelKey(): String = when (this) {
        DeviceSwitch.WIFI -> "adb.dev.switch.wifi"
        DeviceSwitch.MOBILE_DATA -> "adb.dev.switch.mobileData"
        DeviceSwitch.AIRPLANE_MODE -> "adb.dev.switch.airplane"
        DeviceSwitch.BLUETOOTH -> "adb.dev.switch.bluetooth"
        DeviceSwitch.PRIVATE_DNS -> "adb.dev.switch.privateDns"
        DeviceSwitch.SHOW_TOUCHES -> "adb.dev.switch.showTouches"
        DeviceSwitch.POINTER_LOCATION -> "adb.dev.switch.pointerLocation"
        DeviceSwitch.FORCE_RTL -> "adb.dev.switch.forceRtl"
        DeviceSwitch.STAY_AWAKE -> "adb.dev.switch.stayAwake"
    }
}
