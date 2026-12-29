package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.AdbDisconnectResult
import com.gitalive.PLUGIN_NAME
import com.gitalive.model.DeviceInfo
import com.gitalive.services.AdbConflictDetector
import com.gitalive.services.AdbCriticalSection
import com.gitalive.services.AdbResourceConflictMonitor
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
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.asContextElement
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.Alarm
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.FlowLayout
import java.awt.datatransfer.StringSelection
import javax.swing.JButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        private const val CONFLICT_BANNER_AUTO_HIDE_MS = 4000L
    }

    private val deviceManager: DeviceManager = project.getService(DeviceManager::class.java)
    private val adbService: AdbService = project.getService(AdbService::class.java)
    private val settings: AdbToolsSettings = AdbToolsSettings.getInstance()
    private val historyState: InputHistoryState = service()
    private val adbSection: AdbCriticalSection = AdbCriticalSection.getInstance(project)
    private val conflictMonitor: AdbResourceConflictMonitor = AdbResourceConflictMonitor.getInstance(project)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.EDT)
    private val conflictCloseAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private var conflictCard: JComponent? = null
    private var conflictPendingHide = false
    private var disposed = false
    private var conflictLabel: JBTextArea? = null
    private var conflictActions: JBPanel<JBPanel<*>>? = null
    private val conflictListener: (AdbConflictDetector.Evidence?) -> Unit = { evidence ->
        UIUtil.invokeLaterIfNeeded { if (!disposed) renderConflict(evidence) }
    }
    // adb is a critical resource coordinated by the application-scoped AdbCriticalSection; the
    // dispatchers below only move work off the EDT.
    private val commandDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val deviceDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val presenters = mutableListOf<BasePresenter>()
    private var disconnectButton: DangerButton? = null
    private var disconnecting = false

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

    private val conflictBanner = JBPanel<JBPanel<*>>(BorderLayout()).apply { isVisible = false }

    init {
        preferredSize = Dimension(PREFERRED_WIDTH, PREFERRED_HEIGHT)
        val top = JBPanel<JBPanel<*>>(BorderLayout()).apply {
            add(conflictBanner, BorderLayout.NORTH)
            add(createDeviceBar(), BorderLayout.CENTER)
        }
        add(top, BorderLayout.NORTH)
        add(createTabContent(), BorderLayout.CENTER)
        conflictMonitor.addListener(conflictListener)
        conflictMonitor.current?.let { evidence ->
            UIUtil.invokeLaterIfNeeded { if (!disposed) renderConflict(evidence) }
        }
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
        updateDisconnectEnabled()
    }

    override fun dispose() {
        disposed = true
        conflictMonitor.removeListener(conflictListener)
        conflictCloseAlarm.cancelAllRequests()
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

    /**
     * Shows or hides the conflict banner above the device bar. The banner reports evidence from
     * [AdbResourceConflictMonitor] and never kills or restarts anything itself.
     */
    private fun renderConflict(evidence: AdbConflictDetector.Evidence?) {
        if (evidence != null) {
            conflictPendingHide = false
            conflictCloseAlarm.cancelAllRequests()
            if (conflictCard == null) {
                conflictCard = createConflictCard().also { conflictBanner.add(it, BorderLayout.CENTER) }
            }
            updateConflictCard(evidence)
            conflictBanner.isVisible = true
            conflictBanner.revalidate()
            revalidate()
            repaint()
            return
        }
        conflictCloseAlarm.cancelAllRequests()
        conflictPendingHide = true
        conflictCloseAlarm.addRequest({
            if (conflictPendingHide && conflictMonitor.current == null) {
                hideConflictCard()
            }
        }, CONFLICT_BANNER_AUTO_HIDE_MS)
    }

    private fun hideConflictCard() {
        val stale = conflictCard ?: return
        conflictBanner.remove(stale)
        conflictCard = null
        conflictLabel = null
        conflictActions = null
        conflictBanner.isVisible = false
        conflictBanner.revalidate()
        revalidate()
        repaint()
        conflictPendingHide = false
    }

    private fun createConflictCard(): JComponent {
        val panel = JBPanel<JBPanel<*>>(BorderLayout(0, 2)).apply {
            border = JBUI.Borders.compound(
                JBUI.Borders.customLine(JBUI.CurrentTheme.Banner.ERROR_BORDER_COLOR, 1),
                JBUI.Borders.empty(6)
            )
            background = JBUI.CurrentTheme.Banner.ERROR_BACKGROUND
        }
        val label = JBTextArea().apply {
            isEditable = false
            isOpaque = false
            lineWrap = true
            wrapStyleWord = true
            font = JBUI.Fonts.label()
            foreground = JBUI.CurrentTheme.Banner.FOREGROUND
        }
        val actions = JBPanel<JBPanel<*>>(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply { isOpaque = false }
        conflictLabel = label
        conflictActions = actions
        panel.add(label, BorderLayout.CENTER)
        panel.add(actions, BorderLayout.SOUTH)
        return panel
    }

    private fun updateConflictCard(evidence: AdbConflictDetector.Evidence) {
        val label = conflictLabel ?: return
        val actions = conflictActions ?: return
        label.text = conflictMessage(evidence)
        actions.removeAll()
        when (evidence.kind) {
            AdbConflictDetector.Kind.PORT_HIJACKED -> {
                if (evidence.pid != null) {
                    actions.add(JButton(MyMessageBundle.message("adb.conflict.action.copyPid")).apply {
                        addActionListener {
                            CopyPasteManager.getInstance().setContents(StringSelection((evidence.pid ?: 0).toString()))
                            label.text = MyMessageBundle.message("adb.conflict.copied")
                        }
                    })
                }
            }
            AdbConflictDetector.Kind.EXTERNAL_ADB_CLIENT -> {
                actions.add(JButton(MyMessageBundle.message("adb.conflict.action.copyCommand")).apply {
                    addActionListener {
                        CopyPasteManager.getInstance().setContents(StringSelection(evidence.detail))
                        label.text = MyMessageBundle.message("adb.conflict.copied")
                    }
                })
            }
            else -> Unit
        }
        actions.isVisible = actions.componentCount > 0
    }

    private fun conflictMessage(evidence: AdbConflictDetector.Evidence): String = when (evidence.kind) {
        AdbConflictDetector.Kind.PORT_HIJACKED -> MyMessageBundle.message(
            "adb.conflict.banner.portHijacked",
            AdbConflictDetector.ADB_SERVER_PORT,
            AdbConflictDetector.displayName(evidence.processName),
            evidence.pid ?: 0
        )
        AdbConflictDetector.Kind.DAEMON_START_FAILED ->
            MyMessageBundle.message("adb.conflict.banner.daemonStartFailed")
        AdbConflictDetector.Kind.SERVER_VERSION_MISMATCH ->
            MyMessageBundle.message("adb.conflict.banner.serverVersionMismatch")
        AdbConflictDetector.Kind.EXTERNAL_ADB_CLIENT ->
            MyMessageBundle.message("adb.conflict.banner.externalAdbClient", evidence.detail)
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
        val disconnectBtn = DangerButton(MyMessageBundle.message("adb.device.disconnect")).apply {
            isEnabled = false
            addActionListener { disconnectSelectedDevice() }
        }
        disconnectButton = disconnectBtn
        val btnGbc = GridBagConstraints().apply {
            gridx = 2; fill = GridBagConstraints.VERTICAL
            insets = JBUI.insets(DEVICE_BAR_INSET)
        }
        bar.add(connectBtn, btnGbc)
        val disconnectGbc = GridBagConstraints().apply {
            gridx = 3; fill = GridBagConstraints.VERTICAL
            insets = JBUI.insets(DEVICE_BAR_INSET, DEVICE_BAR_INSET, DEVICE_BAR_INSET, 0)
        }
        bar.add(disconnectBtn, disconnectGbc)

        return bar
    }

    private fun updateDisconnectEnabled() {
        val current = deviceManager.getCurrentDevice()
        disconnectButton?.isEnabled = !disconnecting &&
            current != null &&
            current in deviceManager.getDevices() &&
            isNetworkSerial(current.serial)
    }

    /** `adb disconnect` targets TCP/IP devices, whose serial is `host:port`; USB and emulator serials have no port. */
    private fun isNetworkSerial(serial: String): Boolean = serial.contains(':')

    private fun disconnectSelectedDevice() {
        if (disconnecting) return
        val device = deviceManager.getCurrentDevice() ?: return
        if (!isNetworkSerial(device.serial)) return
        val acquisition = when (val result = adbSection.tryAcquireForUserAction()) {
            is AdbCriticalSection.Acquisition.Acquired -> result
            AdbCriticalSection.Acquisition.Busy -> {
                Messages.showInfoMessage(
                    project,
                    adbSection.busyMessage(),
                    MyMessageBundle.message("adb.device.disconnect")
                )
                return
            }
        }
        val confirmed = confirmAction(
            project,
            MyMessageBundle.message("adb.dev.confirm.title"),
            MyMessageBundle.message("adb.dev.confirm.disconnect", device.displayName)
        )
        if (!confirmed) {
            acquisition.release()
            return
        }
        val current = deviceManager.getCurrentDevice()
        if (current == null || current.serial != device.serial) {
            acquisition.release()
            Messages.showInfoMessage(
                project,
                MyMessageBundle.message("adb.dev.confirm.deviceChanged"),
                MyMessageBundle.message("adb.dev.confirm.title")
            )
            return
        }
        disconnecting = true
        updateDisconnectEnabled()
        val modalContext = ModalityState.current().asContextElement()
        scope.launch(modalContext, start = CoroutineStart.UNDISPATCHED) {
            val output = try {
                withContext(deviceDispatcher) { deviceManager.disconnectTcp(device.serial) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                LOG.warn("ADB disconnect failed", t)
                null
            } finally {
                disconnecting = false
                updateDisconnectEnabled()
                acquisition.release()
            }
            if (output == null) {
                showDisconnectError(MyMessageBundle.message("adb.disconnect.failed"))
                return@launch
            }
            when (val result = AdbDisconnectResult.parse(output)) {
                is AdbDisconnectResult.Disconnected -> Unit
                is AdbDisconnectResult.Failed -> showDisconnectError(
                    result.reason.ifEmpty { MyMessageBundle.message("adb.disconnect.failed") }
                )
            }
        }
    }

    private fun showDisconnectError(message: String) {
        Messages.showErrorDialog(project, message, MyMessageBundle.message("adb.disconnect.failed"))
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
                openLogcat = { LogcatLauncher.open(project) },
                openProfiler = { ProfilerLauncher.open(project) },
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
