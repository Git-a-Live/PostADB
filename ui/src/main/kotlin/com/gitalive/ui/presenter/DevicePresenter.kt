package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbCommandLine
import com.gitalive.domain.AdbShellCommands
import com.gitalive.domain.DeviceDebugCodec
import com.gitalive.domain.DeviceSwitchCodec
import com.gitalive.domain.NightMode
import com.gitalive.domain.SystemInfoItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.DeviceSwitch
import com.gitalive.ui.view.DeviceView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val adbSection: AdbCriticalSection = AdbCriticalSection(),
    private val openLogcat: (() -> Boolean)? = null,
    private val openProfiler: (() -> Boolean)? = null,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"
    }

    override val log = logger<DevicePresenter>()
    private var attached = false
    private val switchMutex = Mutex()
    private var switchRefreshJob: Job? = null
    private val deviceSelectionListener: (com.gitalive.model.DeviceInfo?) -> Unit = { readAllSwitches() }

    private data class SwitchSnapshot(
        val wifi: Boolean,
        val mobileData: Boolean,
        val airplaneMode: Boolean,
        val bluetooth: Boolean,
        val privateDnsEnabled: Boolean,
        val privateDnsVisible: Boolean,
        val privateDnsHostname: String,
        val showTouches: Boolean,
        val pointerLocation: Boolean,
        val forceRtl: Boolean,
        val stayAwake: Boolean,
        val nightMode: NightMode,
        val dontKeepActivities: Boolean,
        val animationsDisabled: Boolean,
    )

    fun attach() {
        if (attached) return
        attached = true
        view.onQuickCommand = { command -> runQuickCommand(command) }
        view.onReboot = { rebootDevice() }
        view.onShutdown = { shutdownDevice() }
        view.onSwitchChanged = { switch, enabled -> setSwitch(switch, enabled) }
        view.onPrivateDnsHostnameChanged = { hostname -> setPrivateDnsHostname(hostname) }
        view.onNightModeChanged = { mode -> setNightMode(mode) }
        view.onOpenRunningDevices = { openRunningDevicesWindow() }
        view.onOpenLogcat = { openLogcatWindow() }
        view.onOpenProfiler = { openProfilerWindow() }
        view.onShowDeviceInfo = { showDeviceInfo() }
        view.onKeyPressed = { keyCode -> sendKeyEvent(keyCode) }
        view.onGenerateBugReport = { generateBugReport() }
        view.onArtCompileState = { showArtCompileState() }
        view.onSimulateDeviceState = { showBatteryStateDialog() }
        view.onShowActivitySnapshot = { showActivitySnapshot() }
        view.onShowConnectivityDiagnostics = { showConnectivityDiagnostics() }
        view.onShowNetworkStats = { showNetworkStats() }
        devices.addDeviceSelectionListener(deviceSelectionListener)
        readAllSwitches()
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onQuickCommand = null
        view.onReboot = null
        view.onShutdown = null
        view.onSwitchChanged = null
        view.onPrivateDnsHostnameChanged = null
        view.onNightModeChanged = null
        view.onOpenRunningDevices = null
        view.onOpenLogcat = null
        view.onOpenProfiler = null
        view.onShowDeviceInfo = null
        view.onKeyPressed = null
        view.onGenerateBugReport = null
        view.onArtCompileState = null
        view.onSimulateDeviceState = null
        view.onShowActivitySnapshot = null
        view.onShowConnectivityDiagnostics = null
        view.onShowNetworkStats = null
        devices.removeDeviceSelectionListener(deviceSelectionListener)
    }

    /** Reports a missing device so device actions never fail silently. */
    private fun reportMissingDevice(debug: Boolean = false) {
        val message = MyMessageBundle.message("adb.app.noDeviceSelected")
        if (debug) {
            view.setDebugStatus(message, null, isError = true)
        } else {
            view.setQuickCommandStatus(message, null, isError = true)
        }
    }

    /**
     * Tries to take the user-action slot for a user-triggered action. When another user action
     * owns the slot (in any tool window tab), reports a busy hint and returns null; the action is
     * rejected, never queued. Background adb work does not occupy this slot.
     */
    private fun acquireAction(debug: Boolean = false): AdbCriticalSection.Acquisition.Acquired? {
        return when (val acquisition = adbSection.tryAcquireForUserAction()) {
            is AdbCriticalSection.Acquisition.Acquired -> acquisition
            AdbCriticalSection.Acquisition.Busy -> {
                reportBusyDialog()
                null
            }
        }
    }

    private fun releaseAction(acquisition: AdbCriticalSection.Acquisition.Acquired) {
        acquisition.release()
    }

    /** ADB is busy with another operation: tell the user with a dialog, never a corner status line. */
    private fun reportBusyDialog() {
        view.showTextResultDialog(
            MyMessageBundle.message("adb.status.busy"),
            adbSection.busyMessage(),
            "",
            isError = false
        )
    }

    private fun reportStatusError(detail: String, tooltip: String? = null, debug: Boolean = false) {
        val message = MyMessageBundle.message("adb.status.failed", detail)
        if (debug) {
            view.setDebugStatus(message, tooltip, isError = true)
        } else {
            view.setQuickCommandStatus(message, tooltip, isError = true)
        }
    }

    /** True when [device], captured before a confirmation dialog, is still the selected device. */
    private fun isStillCurrent(device: com.gitalive.model.DeviceInfo): Boolean =
        devices.getCurrentDevice()?.serial == device.serial

    /** Tells the user that a confirmed action was cancelled because the selected device changed. */
    private fun reportDeviceChanged() {
        view.setQuickCommandStatus(MyMessageBundle.message("adb.dev.confirm.deviceChanged"), null, isError = false)
    }

    private fun openRunningDevicesWindow() {
        val opener = openRunningDevices ?: return
        launchSafely("open Running Devices") {
            // ToolWindow.show()/activate() must run on the EDT; launchSafely runs on the presenter EDT scope.
            val opened = opener()
            if (!opened) {
                view.setQuickCommandStatus(MyMessageBundle.message("adb.device.runningDevicesUnavailable"), null, isError = true)
            }
        }
    }

    private fun openLogcatWindow() {
        val opener = openLogcat ?: return
        launchSafely("open Logcat") {
            val opened = opener()
            if (!opened) {
                view.setQuickCommandStatus(MyMessageBundle.message("adb.dev.logcatUnavailable"), null, isError = true)
            }
        }
    }

    private fun openProfilerWindow() {
        val opener = openProfiler ?: return
        launchSafely("open Profiler") {
            val opened = opener()
            if (!opened) {
                view.setDebugStatus(MyMessageBundle.message("adb.dev.profilerUnavailable"), null, isError = true)
            }
        }
    }

    private fun sendKeyEvent(keyCode: Int) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        launchSafely("send key event $keyCode", onError = {
            reportStatusError(it.message.orEmpty())
        }) {
            try {
                sendKey(device, keyCode)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    /** Invokes `adb shell input keyevent`; the caller owns the user-action slot. */
    private suspend fun sendKey(device: com.gitalive.model.DeviceInfo, keyCode: Int) {
        val output = withContext(ioDispatcher) { adb.sendKeyEvent(device, keyCode.toString()) }
        if (output.startsWith(ADB_ERROR_PREFIX)) {
            reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null })
        }
    }

    /** Writes a bugreport zip under the project's `bugreports/` directory and reports the resulting path. */
    private fun generateBugReport() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice(debug = true)
            return
        }
        val acquisition = acquireAction(debug = true) ?: return
        launchSafely("generate bug report", onError = {
            reportStatusError(it.message.orEmpty(), debug = true)
        }) {
            try {
                view.setDebugStatus(MyMessageBundle.message("adb.debug.bugreportRunning"), null)
                val outputPath = withContext(ioDispatcher) {
                    val base = projectBasePath ?: System.getProperty("java.io.tmpdir")
                    val dir = java.io.File(base, "bugreports")
                    dir.mkdirs()
                    val name = "bugreport_${device.serial.replace(Regex("[^A-Za-z0-9._-]"), "_")}_${System.currentTimeMillis()}.zip"
                    val target = java.io.File(dir, name).absolutePath
                    adb.bugreport(device, target).let { result -> target to result }
                }
                val (target, result) = outputPath
                val failed = result.startsWith(ADB_ERROR_PREFIX)
                val summary = if (failed) {
                    MyMessageBundle.message("adb.status.failed", result.removePrefix(ADB_ERROR_PREFIX).trim())
                } else {
                    MyMessageBundle.message("adb.debug.bugreportDone", target)
                }
                view.setDebugStatus(summary, result.ifEmpty { null }, isError = failed)
                view.showTextResultDialog(MyMessageBundle.message("adb.debug.bugreportTitle"), summary, result, isError = failed)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun showArtCompileState() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice(debug = true)
            return
        }
        val acquisition = acquireAction(debug = true) ?: return
        launchSafely("read ART compile state", onError = {
            reportStatusError(it.message.orEmpty(), debug = true)
        }) {
            try {
                val output = withContext(ioDispatcher) {
                    val pkg = devicePackage.ifBlank { topPackage(device) }
                    if (pkg.isBlank()) return@withContext "ERROR: no package specified"
                    adb.executeShell(device, DeviceDebugCodec.artCompileStateCommand(pkg))
                }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null }, debug = true)
                    return@launchSafely
                }
                val state = DeviceDebugCodec.parseArtCompileState(output).ifEmpty { output.take(800) }
                view.showTextResultDialog(
                    MyMessageBundle.message("adb.debug.artCompileTitle"),
                    MyMessageBundle.message("adb.debug.artCompileSummary"),
                    state
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun showBatteryStateDialog() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice(debug = true)
            return
        }
        val acquisition = acquireAction(debug = true) ?: return
        launchSafely("read battery state", onError = {
            reportStatusError(it.message.orEmpty(), debug = true)
        }) {
            try {
                val output = withContext(ioDispatcher) { adb.executeShell(device, DeviceDebugCodec.batteryStatusCommand()) }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null }, debug = true)
                    return@launchSafely
                }
                view.showTextResultDialog(
                    MyMessageBundle.message("adb.debug.batteryTitle"),
                    MyMessageBundle.message("adb.debug.batterySummary"),
                    output
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun showActivitySnapshot() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice(debug = true)
            return
        }
        val acquisition = acquireAction(debug = true) ?: return
        launchSafely("read activity snapshot", onError = {
            reportStatusError(it.message.orEmpty(), debug = true)
        }) {
            try {
                val output = withContext(ioDispatcher) { adb.executeShell(device, DeviceDebugCodec.ACTIVITY_SNAPSHOT_COMMAND) }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null }, debug = true)
                    return@launchSafely
                }
                val pairs = DeviceDebugCodec.parseActivitySnapshot(output)
                val text = pairs.joinToString("\n") { (k, v) -> "${MyMessageBundle.message("adb.debug.snapshot.$k")}: $v" }
                view.showTextResultDialog(
                    MyMessageBundle.message("adb.debug.snapshotTitle"),
                    MyMessageBundle.message("adb.debug.snapshotSummary"),
                    text.ifEmpty { output }
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun showConnectivityDiagnostics() {
        showRawDiagnostic(
            action = "read connectivity diagnostics",
            command = DeviceDebugCodec.CONNECTIVITY_DIAGNOSTIC_COMMAND,
            titleKey = "adb.debug.connectivityTitle",
            summaryKey = "adb.debug.connectivitySummary"
        )
    }

    private fun showNetworkStats() {
        showRawDiagnostic(
            action = "read network stats",
            command = DeviceDebugCodec.NETWORK_STATS_COMMAND,
            titleKey = "adb.debug.networkStatsTitle",
            summaryKey = "adb.debug.networkStatsSummary"
        )
    }

    /** Runs a fixed read-only diagnostic command and shows its raw output in a result dialog. */
    private fun showRawDiagnostic(action: String, command: String, titleKey: String, summaryKey: String) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice(debug = true)
            return
        }
        val acquisition = acquireAction(debug = true) ?: return
        launchSafely(action, onError = {
            reportStatusError(it.message.orEmpty(), debug = true)
        }) {
            try {
                val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null }, debug = true)
                    return@launchSafely
                }
                view.showTextResultDialog(
                    MyMessageBundle.message(titleKey),
                    MyMessageBundle.message(summaryKey),
                    output
                )
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    /** Resolves the foreground package from the top resumed activity; empty when unknown. */
    private suspend fun topPackage(device: com.gitalive.model.DeviceInfo): String {
        val snapshot = adb.executeShell(device, "dumpsys activity activities | grep -m1 topResumedActivity")
        val match = Regex("[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+").find(snapshot)
        return match?.value?.substringBefore('/') ?: ""
    }

    private fun showDeviceInfo() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        launchSafely("collect device system info", onError = {
            reportStatusError(it.message.orEmpty())
        }) {
            try {
                val output = withContext(ioDispatcher) {
                    adb.executeShell(device, com.gitalive.domain.SystemInfoReport.buildProbeCommand())
                }
                if (output.startsWith(ADB_ERROR_PREFIX)) {
                    reportStatusError(output.removePrefix(ADB_ERROR_PREFIX).trim(), output.ifEmpty { null })
                    return@launchSafely
                }
                val items = com.gitalive.domain.SystemInfoReport.parse(output) { key ->
                    MyMessageBundle.message("adb.sysinfo.device.$key")
                }
                view.showDeviceInfoDialog(items)
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun readAllSwitches() {
        val device = devices.getCurrentDevice() ?: return
        switchRefreshJob?.cancel()
        switchRefreshJob = launchSafely("refresh device switches") {
            switchMutex.withLock {
                refreshSwitches(device)
            }
        }
    }

    private suspend fun refreshSwitches(device: com.gitalive.model.DeviceInfo) {
        val snapshot = readSwitchSnapshot(device)
        applySwitchSnapshot(device, snapshot)
    }

    /** Re-reads switches after a toggle; the caller holds [switchMutex]. */
    private suspend fun refreshSwitchesUnchecked(device: com.gitalive.model.DeviceInfo) {
        val snapshot = readSwitchSnapshot(device)
        applySwitchSnapshot(device, snapshot)
    }

    /** Reads all switch states on the IO dispatcher; callers apply the result on the EDT scope. */
    private suspend fun readSwitchSnapshot(device: com.gitalive.model.DeviceInfo): SwitchSnapshot =
        withContext(ioDispatcher) {
            val wifi = adb.executeShell(device, AdbShellCommands.READ_WIFI)
            val data = adb.executeShell(device, AdbShellCommands.READ_MOBILE_DATA)
            val airplane = adb.executeShell(device, AdbShellCommands.READ_AIRPLANE_MODE)
            val bluetooth = adb.executeShell(device, AdbShellCommands.READ_BLUETOOTH)
            val dnsMode = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_MODE)
            val mode = DeviceSwitchCodec.parsePrivateDnsMode(dnsMode)
            val specifier = adb.executeShell(device, AdbShellCommands.READ_PRIVATE_DNS_SPECIFIER)
            val touches = adb.executeShell(device, AdbShellCommands.READ_SHOW_TOUCHES)
            val pointer = adb.executeShell(device, AdbShellCommands.READ_POINTER_LOCATION)
            val rtlGlobal = adb.executeShell(device, AdbShellCommands.READ_FORCE_RTL)
            val rtl = DeviceSwitchCodec.parseForceRtlGlobal(rtlGlobal) ?: DeviceSwitchCodec.parseForceRtlProperty(
                adb.executeShell(device, "getprop ${AdbShellCommands.FORCE_RTL_PROPERTY}")
            )
            val stayAwake = adb.executeShell(device, AdbShellCommands.READ_STAY_AWAKE)
            val nightMode = DeviceSwitchCodec.parseNightMode(
                adb.executeShell(device, AdbShellCommands.READ_NIGHT_MODE)
            )
            val dontKeepActivities = DeviceSwitchCodec.parseSettingsFlag(
                adb.executeShell(device, AdbShellCommands.READ_ALWAYS_FINISH_ACTIVITIES)
            )
            val animationsDisabled = DeviceSwitchCodec.parseAnimationsDisabled(
                adb.executeShell(device, AdbShellCommands.READ_ANIMATION_SCALES)
            )
            SwitchSnapshot(
                wifi = DeviceSwitchCodec.parseSettingsFlag(wifi),
                mobileData = DeviceSwitchCodec.parseSettingsFlag(data),
                airplaneMode = DeviceSwitchCodec.parseAirplaneMode(airplane),
                bluetooth = DeviceSwitchCodec.parseSettingsFlag(bluetooth),
                privateDnsEnabled = mode != AdbShellCommands.PRIVATE_DNS_OFF,
                privateDnsVisible = mode == AdbShellCommands.PRIVATE_DNS_HOSTNAME,
                privateDnsHostname = DeviceSwitchCodec.parsePrivateDnsSpecifier(specifier),
                showTouches = DeviceSwitchCodec.parseSystemFlag(touches),
                pointerLocation = DeviceSwitchCodec.parseSystemFlag(pointer),
                forceRtl = rtl,
                stayAwake = DeviceSwitchCodec.parseStayAwake(stayAwake),
                nightMode = nightMode,
                dontKeepActivities = dontKeepActivities,
                animationsDisabled = animationsDisabled,
            )
        }

    private fun applySwitchSnapshot(device: com.gitalive.model.DeviceInfo, snapshot: SwitchSnapshot) {
        if (devices.getCurrentDevice() != device) return
        view.setSwitchState(DeviceSwitch.WIFI, snapshot.wifi)
        view.setSwitchState(DeviceSwitch.MOBILE_DATA, snapshot.mobileData)
        view.setSwitchState(DeviceSwitch.AIRPLANE_MODE, snapshot.airplaneMode)
        view.setSwitchState(DeviceSwitch.BLUETOOTH, snapshot.bluetooth)
        view.setSwitchState(DeviceSwitch.PRIVATE_DNS, snapshot.privateDnsEnabled)
        view.setPrivateDnsHostnameVisible(snapshot.privateDnsVisible, snapshot.privateDnsHostname)
        view.setSwitchState(DeviceSwitch.SHOW_TOUCHES, snapshot.showTouches)
        view.setSwitchState(DeviceSwitch.POINTER_LOCATION, snapshot.pointerLocation)
        view.setSwitchState(DeviceSwitch.FORCE_RTL, snapshot.forceRtl)
        view.setSwitchState(DeviceSwitch.STAY_AWAKE, snapshot.stayAwake)
        view.setSwitchState(DeviceSwitch.DONT_KEEP_ACTIVITIES, snapshot.dontKeepActivities)
        view.setSwitchState(DeviceSwitch.DISABLE_ANIMATIONS, snapshot.animationsDisabled)
        view.setNightMode(snapshot.nightMode)
    }

    private fun setSwitch(switch: DeviceSwitch, enabled: Boolean) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        val message = MyMessageBundle.message(
            "adb.dev.confirm.switch",
            MyMessageBundle.message(switch.labelKey()),
            MyMessageBundle.message(if (enabled) "adb.dev.switch.on" else "adb.dev.switch.off"),
            device.displayName
        )
        if (!view.confirm(MyMessageBundle.message("adb.dev.confirm.title"), message)) {
            // The switch only changes after confirmation and a device re-read, so cancelling leaves it as is.
            releaseAction(acquisition)
            return
        }
        if (!isStillCurrent(device)) {
            releaseAction(acquisition)
            reportDeviceChanged()
            return
        }
        launchSafely("toggle ${switch.name}", onError = {
            reportStatusError(it.message.orEmpty())
        }) {
            try {
                // Mark the switch busy before waiting on the switch lock so the click has immediate feedback.
                view.setSwitchBusy(switch, true)
                switchMutex.withLock {
                    val command = switchCommand(switch, enabled)
                    if (command != null) {
                        val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
                        val error = errorOf(output)
                        if (error != null) {
                            reportStatusError(error, output.ifEmpty { null })
                        }
                    }
                    refreshSwitchesUnchecked(device)
                }
            } finally {
                view.setSwitchBusy(switch, false)
                releaseAction(acquisition)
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
        DeviceSwitch.DONT_KEEP_ACTIVITIES -> AdbShellCommands.setAlwaysFinishActivities(enabled)
        DeviceSwitch.DISABLE_ANIMATIONS -> AdbShellCommands.setAnimationsDisabled(enabled)
    }

    private fun setNightMode(mode: NightMode) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        val message = MyMessageBundle.message(
            "adb.dev.confirm.nightMode",
            device.displayName,
            MyMessageBundle.message(mode.labelKey())
        )
        if (!view.confirm(MyMessageBundle.message("adb.dev.confirm.title"), message)) {
            releaseAction(acquisition)
            return
        }
        if (!isStillCurrent(device)) {
            releaseAction(acquisition)
            reportDeviceChanged()
            return
        }
        launchSafely("set night mode ${mode.name}", onError = {
            reportStatusError(it.message.orEmpty())
        }) {
            try {
                // Mark the options busy before waiting on the switch lock so the click has immediate feedback.
                view.setNightModeBusy(true)
                switchMutex.withLock {
                    val output = withContext(ioDispatcher) {
                        adb.executeShell(device, nightModeCommand(mode))
                    }
                    val error = errorOf(output)
                    if (error != null) {
                        reportStatusError(error, output.ifEmpty { null })
                    }
                    refreshSwitchesUnchecked(device)
                }
            } finally {
                view.setNightModeBusy(false)
                releaseAction(acquisition)
            }
        }
    }

    private fun nightModeCommand(mode: NightMode): String = when (mode) {
        NightMode.DAY -> AdbShellCommands.DAY_MODE
        NightMode.NIGHT -> AdbShellCommands.NIGHT_MODE
        NightMode.AUTO -> AdbShellCommands.AUTO_MODE
    }

    private fun NightMode.labelKey(): String = when (this) {
        NightMode.DAY -> "adb.dev.night.day"
        NightMode.NIGHT -> "adb.dev.night.night"
        NightMode.AUTO -> "adb.dev.night.auto"
    }

    private fun setPrivateDnsHostname(hostname: String) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val trimmed = hostname.trim()
        if (!DeviceSwitchCodec.isValidHostname(trimmed)) {
            view.setQuickCommandStatus(MyMessageBundle.message("adb.dev.switch.privateDnsInvalid"), null, isError = true)
            return
        }
        val acquisition = acquireAction() ?: return
        launchSafely("set private DNS hostname", onError = {
            reportStatusError(it.message.orEmpty())
        }) {
            try {
                // Mark the switch busy before waiting on the switch lock so the action has immediate feedback.
                view.setSwitchBusy(DeviceSwitch.PRIVATE_DNS, true)
                switchMutex.withLock {
                    val modeOutput = withContext(ioDispatcher) {
                        adb.executeShell(device, AdbShellCommands.setPrivateDnsMode(AdbShellCommands.PRIVATE_DNS_HOSTNAME))
                    }
                    val error = errorOf(modeOutput)
                        ?: withContext(ioDispatcher) {
                            errorOf(adb.executeShell(device, AdbShellCommands.setPrivateDnsSpecifier(trimmed)))
                        }
                    if (error != null) {
                        reportStatusError(error, modeOutput.ifEmpty { null })
                    }
                    refreshSwitchesUnchecked(device)
                }
            } finally {
                view.setSwitchBusy(DeviceSwitch.PRIVATE_DNS, false)
                releaseAction(acquisition)
            }
        }
    }

    private fun errorOf(output: String): String? {
        if (!output.startsWith(ADB_ERROR_PREFIX)) return null
        return output.removePrefix(ADB_ERROR_PREFIX).trim()
    }

    private fun runQuickCommand(command: String) {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        launchSafely(
            "run device command",
            onError = { reportStatusError(it.message.orEmpty()) },
        ) {
            try {
                val output = withContext(ioDispatcher) {
                    when (val parsed = AdbCommandLine.parse(command)) {
                        is AdbCommandLine.Command.Shell -> adb.executeShell(device, parsed.command)
                        is AdbCommandLine.Command.RawAdb -> adb.runRawAdb(device, parsed.args)
                    }
                }.trim()
                view.setQuickCommandStatus(
                    quickCommandStatusMessage(output),
                    output.ifEmpty { null },
                    isError = output.startsWith(ADB_ERROR_PREFIX)
                )
                if (command.startsWith("adb root")) {
                    showTempRootResult(output)
                }
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    /** Shows the adb root outcome in a dialog because adb exists/errors are easy to miss in the status line. */
    private suspend fun showTempRootResult(output: String) {
        val failed = output.startsWith(ADB_ERROR_PREFIX)
        val summary = quickCommandStatusMessage(output).ifEmpty {
            MyMessageBundle.message("adb.dev.tempRootDone")
        }
        view.showTextResultDialog(
            MyMessageBundle.message("adb.dev.tempRootResultTitle"),
            summary,
            output,
            isError = failed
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
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        if (!view.confirm(
                MyMessageBundle.message("adb.dev.confirm.title"),
                MyMessageBundle.message("adb.dev.confirm.shutdown", device.displayName)
            )
        ) {
            releaseAction(acquisition)
            return
        }
        if (!isStillCurrent(device)) {
            releaseAction(acquisition)
            reportDeviceChanged()
            return
        }
        launchSafely("shutdown device") {
            try {
                withContext(ioDispatcher) { adb.shutdown(device) }
            } finally {
                releaseAction(acquisition)
            }
        }
    }

    private fun rebootDevice() {
        val device = devices.getCurrentDevice() ?: run {
            reportMissingDevice()
            return
        }
        val acquisition = acquireAction() ?: return
        if (!view.confirm(
                MyMessageBundle.message("adb.dev.confirm.title"),
                MyMessageBundle.message("adb.dev.confirm.reboot", device.displayName)
            )
        ) {
            releaseAction(acquisition)
            return
        }
        if (!isStillCurrent(device)) {
            releaseAction(acquisition)
            reportDeviceChanged()
            return
        }
        launchSafely("reboot device") {
            try {
                withContext(ioDispatcher) { adb.reboot(device) }
            } finally {
                releaseAction(acquisition)
            }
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
        DeviceSwitch.DONT_KEEP_ACTIVITIES -> "adb.dev.switch.dontKeepActivities"
        DeviceSwitch.DISABLE_ANIMATIONS -> "adb.dev.switch.disableAnimations"
    }
}
