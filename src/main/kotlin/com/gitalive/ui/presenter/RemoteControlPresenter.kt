package com.gitalive.ui.presenter

import com.gitalive.model.KeyEventItem
import com.gitalive.services.AdbCommands
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.InputHistoryState
import com.gitalive.ui.view.RemoteView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Remote control presenter: key event / text dispatch, key catalog completion and input history.
 */
class RemoteControlPresenter(
    private val view: RemoteView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val history: InputHistoryState,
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
}
