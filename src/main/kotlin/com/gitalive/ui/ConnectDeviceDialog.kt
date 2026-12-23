package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.services.DeviceRegistry
import com.intellij.openapi.application.EDT
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.*

/**
 * Dialog for connecting to a device via IP address (wireless ADB).
 * Shows current connected devices and allows adding new TCP connections.
 */
class ConnectDeviceDialog(
    private val project: Project,
    private val deviceManager: DeviceRegistry,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : DialogWrapper(project, true) {

    companion object {
        private val LOG = logger<ConnectDeviceDialog>()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.EDT)
    private val ipField = HistoryFields.stored(
        HistoryFields.Keys.CONNECT_IP,
        "adb.connect.ipHint"
    )
    private val listModel = DefaultListModel<String>()
    private val deviceList = JBList(listModel)

    init {
        title = MyMessageBundle.message("adb.connect.title")
        init()
        refreshList()
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(JBUI.scale(8), PanelStyle.SECTION_GAP))

        // IP input row
        val inputRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 4))
        inputRow.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.connect.ipLabel")))
        inputRow.add(ipField)
        val connectBtn = PrimaryButton(MyMessageBundle.message("adb.connect.btn"))
        connectBtn.addActionListener { doConnect() }
        inputRow.add(connectBtn)
        panel.add(inputRow, BorderLayout.NORTH)

        // Device list
        deviceList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        val scroll = JBScrollPane(deviceList)
        scroll.preferredSize = Dimension(350, 200)
        panel.add(scroll, BorderLayout.CENTER)

        return panel
    }

    override fun dispose() {
        scope.cancel()
        super.dispose()
    }

    private fun doConnect() {
        val ip = ipField.text.trim()
        if (ip.isEmpty()) return
        HistoryFields.record(ipField)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(ioDispatcher) { deviceManager.connectTcp(ip) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                LOG.warn("ADB connect failed", t)
            }
            refreshList()
        }
    }

    private fun refreshList() {
        listModel.clear()
        val devices = deviceManager.getDevices()
        for (d in devices) {
            listModel.addElement(d.serial)
        }
    }
}
