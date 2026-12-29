package com.gitalive.ui.view

import com.gitalive.domain.NightMode
import com.gitalive.domain.SystemInfoItem

/**
 * Device control tab view contract. Every callback and setter runs on the EDT.
 */
interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?

    /** Invoked when the user clicks the "shut down" button. */
    var onShutdown: (() -> Unit)?

    /** Invoked when a device switch is toggled; [enabled] is the requested state. */
    var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)?

    /** Invoked when the private DNS hostname is submitted for [DeviceSwitch.PRIVATE_DNS]. */
    var onPrivateDnsHostnameChanged: ((String) -> Unit)?

    /** Invoked when the user selects a day/night mode option; [mode] is the requested state. */
    var onNightModeChanged: ((NightMode) -> Unit)?

    /** Invoked when the user clicks the "open Running Devices" jump button. */
    var onOpenRunningDevices: (() -> Unit)?

    /** Invoked when the user clicks the "Logcat" link in the device operations footer. */
    var onOpenLogcat: (() -> Unit)?

    /** Invoked when the user clicks the "Profiler" link in the device debug footer. */
    var onOpenProfiler: (() -> Unit)?

    /** Invoked when the user clicks the "device system info" button. */
    var onShowDeviceInfo: (() -> Unit)?

    /** Invoked when the user clicks the "generate bug report" button. */
    var onGenerateBugReport: (() -> Unit)?

    /** Invoked when the user clicks the "ART compile state" button. */
    var onArtCompileState: (() -> Unit)?

    /** Invoked when the user clicks the "battery/network simulation" button. */
    var onSimulateDeviceState: (() -> Unit)?

    /** Invoked when the user clicks the "activity / focus snapshot" button. */
    var onShowActivitySnapshot: (() -> Unit)?

    /** Invoked when the user clicks the "connectivity diagnostics" button. */
    var onShowConnectivityDiagnostics: (() -> Unit)?

    /** Invoked when the user clicks the "network stats" button. */
    var onShowNetworkStats: (() -> Unit)?

    /** Invoked when the user clicks a remote-control key button; [keyCode] is an Android KeyEvent code. */
    var onKeyPressed: ((Int) -> Unit)?

    /** Shows a status line at the bottom of the Device Control tab; [isError] renders it in the error color. */
    fun setQuickCommandStatus(message: String, tooltip: String?, isError: Boolean = false)

    /** Sets the switch control to the given state and clears its busy marker. */
    fun setSwitchState(switch: DeviceSwitch, enabled: Boolean)

    /** Disables or re-enables a switch while its device operation is in flight. */
    fun setSwitchBusy(switch: DeviceSwitch, busy: Boolean)

    /** Shows or hides the private DNS hostname input row and prefills the current hostname. */
    fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String)

    /** Checks the checkbox matching [mode] and unchecks the other day/night mode options. */
    fun setNightMode(mode: NightMode)

    /** Disables or re-enables the day/night mode options while their device operation is in flight. */
    fun setNightModeBusy(busy: Boolean)

    /** Enables or disables the Reboot and Shut Down buttons according to device availability. */
    fun setPowerActionsEnabled(enabled: Boolean)

    /** Shows the device system information dialog. */
    fun showDeviceInfoDialog(items: List<SystemInfoItem>)

    /** Shows a plain result dialog with title, summary and raw output; [isError] renders the summary in the error color. */
    fun showTextResultDialog(title: String, summary: String, output: String, isError: Boolean = false)

    /** Updates the status line in the device debug section; [isError] renders it in the error color. */
    fun setDebugStatus(message: String, tooltip: String?, isError: Boolean = false)

    /**
     * Asks the user to confirm a destructive or state-changing device action.
     * Runs on the EDT; returns true only when the user explicitly confirms.
     */
    fun confirm(title: String, message: String): Boolean
}

/** Switches rendered in the "Device Control" tab, one per row. */
enum class DeviceSwitch {
    WIFI,
    MOBILE_DATA,
    AIRPLANE_MODE,
    BLUETOOTH,
    PRIVATE_DNS,

    /** Developer option: show taps (Settings.System.SHOW_TOUCHES). */
    SHOW_TOUCHES,

    /** Developer option: pointer location (Settings.System.POINTER_LOCATION). */
    POINTER_LOCATION,

    /** Developer option: force RTL layout direction (debug.force_rtl). */
    FORCE_RTL,

    /** Developer option: stay awake while plugged in (stay_on_while_plugged_in). */
    STAY_AWAKE,

    /** Developer option: destroy activities as soon as the user leaves them (always_finish_activities). */
    DONT_KEEP_ACTIVITIES,

    /** Developer option: set all three animation scales to 0, or restore them to 1x (window/transition/animator scales). */
    DISABLE_ANIMATIONS,
}
