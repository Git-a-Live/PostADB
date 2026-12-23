package com.gitalive.ui.view

import com.gitalive.model.DeviceInfo

interface AdbToolView {
    var onDeviceSelected: ((DeviceInfo?) -> Unit)?

    fun renderDevices(devices: List<DeviceInfo>, selected: DeviceInfo?)
}
