package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbConnectResult
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.DeviceRegistry
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.asContextElement
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBLabel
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
    private var connecting = false
    private var connectButton: PrimaryButton? = null
    private var errorLabel: JBLabel? = null
    private val ipField = HistoryFields.stored(
        HistoryFields.Keys.CONNECT_IP,
        FieldHints.CONNECT_IP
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

        // IP input row with the connection error line directly underneath it
        val header = JPanel(BorderLayout(0, JBUI.scale(PanelStyle.ROW_GAP)))
        val inputRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 4))
        inputRow.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.connect.ipLabel")))
        inputRow.add(ipField)
        val connectBtn = PrimaryButton(MyMessageBundle.message("adb.connect.btn"))
        connectButton = connectBtn
        connectBtn.addActionListener { doConnect() }
        inputRow.add(connectBtn)
        header.add(inputRow, BorderLayout.NORTH)

        val error = JBLabel().apply {
            isVisible = false
            foreground = JBUI.CurrentTheme.Label.errorForeground()
        }
        errorLabel = error
        header.add(error, BorderLayout.SOUTH)
        panel.add(header, BorderLayout.NORTH)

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
        if (connecting) return
        val ip = ipField.text.trim()
        if (ip.isEmpty()) return
        clearError()
        // The dialog is modal, so no other user action can start while it is open; rejecting here
        // prevents a silent wait behind a long-running user action (bug report, monkey, install).
        val section = AdbCriticalSection.getInstance(project)
        if (section.isBusy) {
            Messages.showInfoMessage(project, section.busyMessage(), MyMessageBundle.message("adb.connect.title"))
            return
        }
        HistoryFields.record(ipField)
        connecting = true
        connectButton?.isEnabled = false
        // Captured while the click runs on the EDT with this dialog open: Dispatchers.EDT defaults
        // to NON_MODAL, which a modal dialog blocks, while current() resumes while this modal stack
        // is unchanged and defers if another modal dialog opens above.
        val modalContext = ModalityState.current().asContextElement()
        scope.launch(modalContext, start = CoroutineStart.UNDISPATCHED) {
            val output = try {
                withContext(ioDispatcher) { deviceManager.connectTcp(ip) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                LOG.warn("ADB connect failed", t)
                null
            } finally {
                connecting = false
                connectButton?.isEnabled = true
            }
            if (output == null) {
                showError(MyMessageBundle.message("adb.connect.failed"))
                return@launch
            }
            when (val result = AdbConnectResult.parse(output)) {
                is AdbConnectResult.Connected -> onConnected(result.serial)
                is AdbConnectResult.Failed -> showError(
                    result.reason.ifEmpty { MyMessageBundle.message("adb.connect.failed") }
                )
            }
        }
    }

    private fun onConnected(serial: String) {
        val connected = deviceManager.getDevices().firstOrNull { it.serial == serial }
        if (connected == null) {
            showError(MyMessageBundle.message("adb.connect.notAvailable", serial))
            return
        }
        deviceManager.selectDevice(connected)
        close(OK_EXIT_CODE)
    }

    private fun showError(message: String) {
        val label = errorLabel ?: return
        label.text = message
        label.toolTipText = message
        label.isVisible = true
        label.parent?.let {
            it.revalidate()
            it.repaint()
        }
    }

    private fun clearError() {
        val label = errorLabel ?: return
        if (!label.isVisible) return
        label.text = ""
        label.toolTipText = null
        label.isVisible = false
        label.parent?.let {
            it.revalidate()
            it.repaint()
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
