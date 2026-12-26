package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.PLUGIN_NAME
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.AdbService
import com.gitalive.services.DeviceManager
import com.gitalive.services.IdeTerminalLauncher
import com.gitalive.services.InputHistoryState
import com.gitalive.services.KeyEventCatalog
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.presenter.AdbToolPresenter
import com.gitalive.ui.presenter.BasePresenter
import com.gitalive.ui.presenter.CommandsPresenter
import com.gitalive.ui.presenter.CustomCommandsPresenter
import com.gitalive.ui.presenter.DevicePresenter
import com.gitalive.ui.view.AdbToolView
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListCellRenderer
import javax.swing.JComponent
import javax.swing.JList

/**
 * Tool window composition root: builds tab views with presenters and owns the shared coroutine scope.
 */
class AdbToolPanel(private val project: Project) :
    JBPanel<JBPanel<*>>(BorderLayout(0, PanelStyle.SECTION_GAP)), Disposable, AdbToolView {

    companion object {
        private val LOG = logger<AdbToolPanel>()
        private const val PREFERRED_WIDTH = 480
        private const val PREFERRED_HEIGHT = 600
        private const val DEVICE_BAR_INSET = 2
    }

    private val deviceManager: DeviceManager = project.getService(DeviceManager::class.java)
    private val adbService: AdbService = project.getService(AdbService::class.java)
    private val settings: AdbToolsSettings = AdbToolsSettings.getInstance()
    private val historyState: InputHistoryState = service()
    private val adbSection: AdbCriticalSection = AdbCriticalSection.getInstance(project)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.EDT)
    // adb is a critical resource: the presenters serialize every adb invocation with their own
    // mutex (Structured Commands queues in submission order, Device Control allows one action at a
    // time and rejects further clicks with a busy status). The dispatchers only move work off the EDT.
    private val commandDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val deviceDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val presenters = mutableListOf<BasePresenter>()

    private val deviceCombo = ComboBox<DeviceInfo>()
    private val tabbedPane = JBTabbedPane().apply {
        // Same visual left margin as PrimaryButton's painted outline on the right side.
        border = JBUI.Borders.empty(
            0,
            DEVICE_BAR_INSET * 2 + PanelStyle.LABEL_ALIGN_INSET,
            0,
            DEVICE_BAR_INSET * 2
        )
    }
    private var updatingDevices = false

    override var onDeviceSelected: ((DeviceInfo?) -> Unit)? = null

    init {
        preferredSize = Dimension(PREFERRED_WIDTH, PREFERRED_HEIGHT)
        add(createDeviceBar(), BorderLayout.NORTH)
        add(createTabContent(), BorderLayout.CENTER)
        val toolPresenter = AdbToolPresenter(this, deviceManager, scope)
        presenters += toolPresenter
        toolPresenter.attach()
    }

    override fun renderDevices(devices: List<DeviceInfo>, selected: DeviceInfo?) {
        updatingDevices = true
        try {
            val model = DefaultComboBoxModel<DeviceInfo>()
            devices.forEach { model.addElement(it) }
            deviceCombo.model = model
            if (selected != null && selected in devices) {
                deviceCombo.selectedItem = selected
            } else if (devices.isNotEmpty()) {
                deviceCombo.selectedIndex = 0
            }
        } finally {
            updatingDevices = false
        }
    }

    override fun dispose() {
        presenters.forEach { presenter ->
            try {
                presenter.detach()
            } catch (t: Throwable) {
                LOG.warn("Failed to detach $PLUGIN_NAME presenter", t)
            }
        }
        presenters.clear()
        scope.cancel()
    }

    private fun createDeviceBar(): JComponent {
        val bar = JBPanel<JBPanel<*>>(GridBagLayout()).apply {
            // Left/right outer insets are the same value so the label and the rightmost button
            // share an equal margin to the panel edges.
            border = JBUI.Borders.empty(0, DEVICE_BAR_INSET * 2)
        }

        deviceCombo.renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean
            ): Component {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                text = if (value is DeviceInfo) value.displayName else MyMessageBundle.message("adb.status.noDevice")
                return this
            }
        }
        deviceCombo.addActionListener {
            if (!updatingDevices) {
                onDeviceSelected?.invoke(deviceCombo.selectedItem as? DeviceInfo)
            }
        }

        val deviceLabel = JBLabel(MyMessageBundle.message("adb.device.current"))
        val labelGbc = GridBagConstraints().apply {
            gridx = 0; fill = GridBagConstraints.NONE; anchor = GridBagConstraints.WEST
            // Extra left padding on top of the outline-inset compensation, matching the visual
            // inset of the tab strip while keeping the right button margin symmetric.
            insets = JBUI.insets(
                DEVICE_BAR_INSET,
                PanelStyle.LABEL_ALIGN_INSET + DEVICE_BAR_INSET * 3,
                DEVICE_BAR_INSET,
                DEVICE_BAR_INSET
            )
        }
        bar.add(deviceLabel, labelGbc)

        val comboGbc = GridBagConstraints().apply {
            gridx = 1; fill = GridBagConstraints.HORIZONTAL; weightx = 1.0
            insets = JBUI.insets(DEVICE_BAR_INSET)
        }
        bar.add(deviceCombo, comboGbc)

        val connectBtn = PrimaryButton(MyMessageBundle.message("adb.device.connectIp"))
        connectBtn.addActionListener { showConnectDialog() }
        // The bar's border supplies the right margin (same value as the left one).
        val btnGbc = GridBagConstraints().apply {
            gridx = 2; fill = GridBagConstraints.VERTICAL
            insets = JBUI.insets(
                DEVICE_BAR_INSET,
                DEVICE_BAR_INSET,
                DEVICE_BAR_INSET,
                0
            )
        }
        bar.add(connectBtn, btnGbc)

        return bar
    }

    private fun createTabContent(): JComponent {
        addTab("adb.tab.commands") {
            val view = CommandsPanel(project)
            val presenter = CommandsPresenter(
                view = view,
                devices = deviceManager,
                adb = adbService,
                settings = settings,
                scope = scope,
                ioDispatcher = commandDispatcher,
                terminal = IdeTerminalLauncher(project),
                history = historyState,
                loadKeyEvents = { KeyEventCatalog.load(project) },
                adbSection = adbSection
            )
            presenters += presenter
            presenter.attach()
            view
        }
        addTab("adb.tab.device") {
            val view = DevicePanel(project)
            val presenter = DevicePresenter(
                view = view,
                devices = deviceManager,
                adb = adbService,
                scope = scope,
                ioDispatcher = deviceDispatcher,
                openRunningDevices = { RunningDevicesLauncher.open(project) },
                projectBasePath = project.basePath,
                adbSection = adbSection
            )
            presenters += presenter
            presenter.attach()
            view
        }
        addTab("adb.tab.custom") {
            val view = CustomCommandsPanel(project)
            val presenter = CustomCommandsPresenter(
                view = view,
                settings = settings,
                terminal = IdeTerminalLauncher(project),
                scope = scope
            )
            presenters += presenter
            presenter.attach()
            view
        }
        return tabbedPane
    }

    private fun addTab(titleKey: String, create: () -> JComponent) {
        val title = MyMessageBundle.message(titleKey)
        val component = try {
            create()
        } catch (t: Throwable) {
            LOG.warn("$PLUGIN_NAME tab failed to initialize: $title", t)
            JBPanel<JBPanel<*>>(BorderLayout()).apply {
                add(JBLabel(MyMessageBundle.message("adb.status.tabUnavailable", title)), BorderLayout.CENTER)
            }
        }
        tabbedPane.addTab(title, component)
    }

    private fun showConnectDialog() =
        ConnectDeviceDialog(project, deviceManager, deviceDispatcher).show()
}
