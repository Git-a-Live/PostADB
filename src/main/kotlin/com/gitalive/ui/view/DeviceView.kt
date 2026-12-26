package com.gitalive.ui.view

import com.gitalive.domain.SystemInfoItem

/**
 * Device control tab view contract. Every callback and setter runs on the EDT.
 */
interface DeviceView {
    var onQuickCommand: ((String) -> Unit)?
    var onReboot: (() -> Unit)?

    /** Invoked when a device switch is toggled; [enabled] is the requested state. */
    var onSwitchChanged: ((DeviceSwitch, Boolean) -> Unit)?

    /** Invoked when the private DNS hostname is submitted for [DeviceSwitch.PRIVATE_DNS]. */
    var onPrivateDnsHostnameChanged: ((String) -> Unit)?

    /** Invoked when the user clicks the "open Running Devices" jump button. */
    var onOpenRunningDevices: (() -> Unit)?

    /** Invoked when the user clicks the "device system info" button. */
    var onShowDeviceInfo: (() -> Unit)?

    fun setQuickCommandStatus(message: String, tooltip: String?)

    /** Sets the switch control to the given state and clears its busy marker. */
    fun setSwitchState(switch: DeviceSwitch, enabled: Boolean)

    /** Disables or re-enables a switch while its device operation is in flight. */
    fun setSwitchBusy(switch: DeviceSwitch, busy: Boolean)

    /** Shows or hides the private DNS hostname input row and prefills the current hostname. */
    fun setPrivateDnsHostnameVisible(visible: Boolean, hostname: String)

    /** Shows the device system information dialog. */
    fun showDeviceInfoDialog(items: List<SystemInfoItem>)
}

/** Switches rendered in the "Device Control" tab, one per row. */
enum class DeviceSwitch {
    WIFI,
    MOBILE_DATA,
    LAYOUT_BOUNDS,
    AIRPLANE_MODE,
    BLUETOOTH,
    PRIVATE_DNS,
}
