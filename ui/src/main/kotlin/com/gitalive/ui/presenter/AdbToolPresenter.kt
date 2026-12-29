package com.gitalive.ui.presenter

import com.gitalive.model.DeviceInfo
import com.gitalive.services.DeviceRegistry
import com.gitalive.ui.view.AdbToolView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Coordinates the device selector bar with the device registry.
 */
class AdbToolPresenter(
    private val view: AdbToolView,
    private val devices: DeviceRegistry,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    override val log = logger<AdbToolPresenter>()
    private val deviceChangeListener: (List<DeviceInfo>) -> Unit = { updateDevices(it) }
    private val deviceSelectionListener: (DeviceInfo?) -> Unit = { selected ->
        // Combo changes already reflect the selection; only programmatic selection needs a re-render.
        if (!selectingFromView) view.renderDevices(devices.getDevices(), selected)
    }
    private var selectingFromView = false
    private var attached = false

    fun attach() {
        if (attached) return
        attached = true
        view.onDeviceSelected = { selected ->
            selectingFromView = true
            try {
                devices.selectDevice(selected)
            } finally {
                selectingFromView = false
            }
        }
        devices.addDeviceChangeListener(deviceChangeListener)
        devices.addDeviceSelectionListener(deviceSelectionListener)
        updateDevices(devices.getDevices())
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        devices.removeDeviceSelectionListener(deviceSelectionListener)
        devices.removeDeviceChangeListener(deviceChangeListener)
        view.onDeviceSelected = null
    }

    private fun updateDevices(list: List<DeviceInfo>) {
        val current = devices.getCurrentDevice()
        val selected = if (current != null && list.contains(current)) current else list.firstOrNull()
        devices.selectDevice(selected)
        view.renderDevices(list, selected)
    }
}
