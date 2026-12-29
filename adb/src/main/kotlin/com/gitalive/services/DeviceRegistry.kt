package com.gitalive.services

import com.gitalive.model.DeviceInfo

/**
 * Device discovery and selection surface used by presenters.
 */
interface DeviceRegistry {
    fun getDevices(): List<DeviceInfo>
    fun getCurrentDevice(): DeviceInfo?
    fun selectDevice(device: DeviceInfo?)
    fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit)
    fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit)
    fun addDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {}
    fun removeDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {}
    suspend fun connectTcp(ip: String): String
    suspend fun disconnectTcp(serial: String): String
}
