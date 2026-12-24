package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.RemoteView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * Remote control presenter: key event / text dispatch, key catalog completion,
 * input history and deeplink builder/history.
 */
class RemoteControlPresenter(
    private val view: RemoteView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val history: InputHistoryState,
    private val settings: AdbToolsSettings,
    private val loadKeyEvents: () -> List<KeyEventItem>,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val KEYCODE_PREFIX = "KEYCODE_"
    }

    override val log = logger<RemoteControlPresenter>()
    private var keyEvents: List<KeyEventItem> = emptyList()
    private var attached = false
    private var deeplinkJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onKeyClick = { keyCode -> sendKey(keyCode.toString()) }
        view.onManualKeySend = { text ->
            val key = text.trim()
            if (key.isNotEmpty()) {
                sendKey(resolveKeyCode(key))
            }
        }
        view.onTextSend = { raw -> sendText(raw) }
        view.onKeyCompletionQuery = { query ->
            keyEvents.map { it.label }.filter { it.contains(query.trim(), ignoreCase = true) }
        }
        view.onDeeplinkGo = { fields -> launchDeeplink(fields) }
        view.onDeeplinkCopy = { fields -> copyDeeplink(fields) }
        view.onDeeplinkHistory = { showDeeplinkHistory() }
        view.showHistory(history.getRecords())
        loadKeyEventCatalog()
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onKeyClick = null
        view.onManualKeySend = null
        view.onTextSend = null
        view.onKeyCompletionQuery = null
        view.onDeeplinkGo = null
        view.onDeeplinkCopy = null
        view.onDeeplinkHistory = null
    }

    private fun loadKeyEventCatalog() {
        launchSafely("load key event catalog") {
            keyEvents = withContext(ioDispatcher) { loadKeyEvents() }
        }
    }

    /**
     * Resolves completion labels (`KEYCODE_HOME (3)`), Android key names (`KEYCODE_HOME` / `HOME`)
     * and raw numeric codes to the value passed to `input keyevent`.
     */
    private fun resolveKeyCode(input: String): String {
        if (input.toIntOrNull() != null) return input
        val matched = keyEvents.firstOrNull { it.label.equals(input, ignoreCase = true) }
            ?: keyEvents.firstOrNull { it.name.equals(input, ignoreCase = true) }
            ?: keyEvents.firstOrNull { it.name.equals(KEYCODE_PREFIX + input, ignoreCase = true) }
        return matched?.code?.toString() ?: input
    }

    private fun sendKey(key: String) {
        val device = devices.getCurrentDevice() ?: return
        launchSafely("send key event") {
            withContext(ioDispatcher) { adb.sendKeyEvent(device, key) }
        }
    }

    private fun sendText(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val device = devices.getCurrentDevice() ?: return

        history.addRecord(text)
        view.showHistory(history.getRecords())
        view.clearTextInput()

        launchSafely("send text") {
            withContext(ioDispatcher) { adb.sendText(device, text) }
        }
    }

    private fun launchDeeplink(fields: DeeplinkFields) {
        val uri = DeeplinkCommandCodec.buildUri(fields)
        if (uri.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            view.setDeeplinkStatus(MyMessageBundle.message("adb.status.noDevice"), null)
            return
        }
        val action = fields.action.trim()
        val command = DeeplinkCommandCodec.buildCommand(fields)
        deeplinkJob?.cancel()
        settings.addDeeplinkHistory(command)
        view.setDeeplinkStatus(MyMessageBundle.message("adb.status.starting"), command)
        deeplinkJob = launchSafely(
            "launch deeplink",
            onError = {
                view.setDeeplinkStatus(
                    MyMessageBundle.message("adb.status.failed", it.message.orEmpty()),
                    null
                )
            },
        ) {
            val output = withContext(ioDispatcher) { adb.startIntent(device, uri, action) }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.started")
            val success = !output.contains("Error", ignoreCase = true) &&
                !output.contains("unable to resolve", ignoreCase = true)
            view.setDeeplinkStatus(
                if (success) summary else MyMessageBundle.message("adb.status.failed", summary),
                output
            )
        }
    }

    private fun copyDeeplink(fields: DeeplinkFields) {
        val command = DeeplinkCommandCodec.buildCommand(fields)
        if (command.isEmpty()) {
            view.setDeeplinkStatus(MyMessageBundle.message("adb.status.nothingToCopy"), null)
            return
        }
        view.copyToClipboard(command)
        view.setDeeplinkStatus(MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showDeeplinkHistory() {
        view.showHistoryDialog(settings.getDeeplinkHistory()) { command ->
            view.setDeeplinkFields(DeeplinkCommandCodec.parse(command))
        }
    }
}
