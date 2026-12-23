package com.gitalive.model

/**
 * Lightweight snapshot of a connected ADB device.
 */
data class DeviceInfo(
    val serial: String,
    val model: String
) {
    val displayName: String
        get() = if (model.isNotBlank()) "$serial ($model)" else serial
}
