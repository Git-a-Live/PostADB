package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.TextFieldWithHistory
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBTextField
import javax.swing.JTextField
import javax.swing.plaf.basic.BasicComboBoxEditor

/**
 * Builds editable text fields with a persisted dropdown history menu.
 * The inner editor is a [JBTextField] so placeholder hints behave like other text inputs.
 */
internal object HistoryFields {

    object Keys {
        const val APP_APK = "adbTools.history.app.apk"
        const val APP_INSTALL_USER = "adbTools.history.app.install.user"
        const val INTENT_ACTION = "adbTools.history.intent.action"
        const val INTENT_DATA = "adbTools.history.intent.data"
        const val INTENT_MIME = "adbTools.history.intent.mime"
        const val INTENT_CATEGORY = "adbTools.history.intent.category"
        const val INTENT_COMPONENT = "adbTools.history.intent.component"
        const val INTENT_PACKAGE = "adbTools.history.intent.package"
        const val INTENT_FLAGS = "adbTools.history.intent.flags"
        const val INTENT_OPTIONS = "adbTools.history.intent.options"
        const val DEEPLINK_ACTION = "adbTools.history.deeplink.action"
        const val DEEPLINK_SCHEME = "adbTools.history.deeplink.scheme"
        const val DEEPLINK_HOST = "adbTools.history.deeplink.host"
        const val DEEPLINK_PATH = "adbTools.history.deeplink.path"
        const val DEEPLINK_QUERY = "adbTools.history.deeplink.query"
        const val DEVICE_PUSH_FILE = "adbTools.history.device.push.file"
        const val CONNECT_IP = "adbTools.history.connect.ip"
        const val MONKEY_PACKAGE = "adbTools.history.monkey.package"
        const val MONKEY_COUNT = "adbTools.history.monkey.count"
        const val MONKEY_SEED = "adbTools.history.monkey.seed"
        const val MONKEY_THROTTLE = "adbTools.history.monkey.throttle"
        const val MONKEY_OPTIONS = "adbTools.history.monkey.options"
        const val INPUT_X = "adbTools.history.input.x"
        const val INPUT_Y = "adbTools.history.input.y"
        const val INPUT_X2 = "adbTools.history.input.x2"
        const val INPUT_Y2 = "adbTools.history.input.y2"
        const val INPUT_DURATION = "adbTools.history.input.duration"
        const val INPUT_KEYS = "adbTools.history.input.keys"
        const val INPUT_TEXT = "adbTools.history.input.text"
        const val INPUT_OPTIONS = "adbTools.history.input.options"
        const val WM_SIZE_WIDTH = "adbTools.history.wm.width"
        const val WM_SIZE_HEIGHT = "adbTools.history.wm.height"
        const val WM_DENSITY = "adbTools.history.wm.density"
        const val WM_OVERSCAN_LEFT = "adbTools.history.wm.overscan.left"
        const val WM_OVERSCAN_TOP = "adbTools.history.wm.overscan.top"
        const val WM_OVERSCAN_RIGHT = "adbTools.history.wm.overscan.right"
        const val WM_OVERSCAN_BOTTOM = "adbTools.history.wm.overscan.bottom"
        const val CONTENT_URI = "adbTools.history.content.uri"
        const val CONTENT_USER = "adbTools.history.content.user"
        const val CONTENT_PROJECTION = "adbTools.history.content.projection"
        const val CONTENT_WHERE = "adbTools.history.content.where"
        const val CONTENT_SORT = "adbTools.history.content.sort"
        const val CONTENT_METHOD = "adbTools.history.content.method"
        const val CONTENT_ARG = "adbTools.history.content.arg"
        const val PERMISSION_PACKAGE = "adbTools.history.permission.package"
        const val PERMISSION_PERMISSION = "adbTools.history.permission.permission"
        const val PERMISSION_USER = "adbTools.history.permission.user"
        const val PACKAGE_ACTION_USER = "adbTools.history.app.action.user"
        const val KEY_EVENT_DELAY = "adbTools.history.keyevent.delay"
        const val KEY_EVENT_DURATION = "adbTools.history.keyevent.duration"
        const val DISPLAY_ID = "adbTools.history.display.id"

        fun intentExtraKey(index: Int): String = "adbTools.history.intent.extraKey.$index"
        fun intentExtraValue(index: Int): String = "adbTools.history.intent.extraValue.$index"
        fun contentBindColumn(index: Int): String = "adbTools.history.content.bindColumn.$index"
        fun contentBindValue(index: Int): String = "adbTools.history.content.bindValue.$index"
    }

    private const val HISTORY_SIZE = 20
    private const val PROPERTY_SEPARATOR = "\n"

    private class HintComboBoxEditor : BasicComboBoxEditor() {
        override fun createEditorComponent(): JTextField = JBTextField()
    }

    private fun applyEditor(field: TextFieldWithHistory, hintKey: String?, columns: Int) {
        val editor = HintComboBoxEditor()
        (editor.editorComponent as? JBTextField)?.apply {
            this.columns = columns
            if (hintKey != null) emptyText.text = MyMessageBundle.message(hintKey)
        }
        field.setEditor(editor)
        field.setHistorySize(HISTORY_SIZE)
    }

    fun stored(historyKey: String, hintKey: String? = null, columns: Int = 20): TextFieldWithStoredHistory =
        TextFieldWithStoredHistory(historyKey).also { field ->
            applyEditor(field, hintKey, columns)
        }

    /**
     * Configures an existing [TextFieldWithHistory] (e.g. the child of a browse button control)
     * to load/persist its history in [PropertiesComponent] under [historyKey].
     */
    fun configureStoredInPlace(
        field: TextFieldWithHistory,
        historyKey: String,
        hintKey: String? = null,
        columns: Int = 20,
    ) {
        val stored = PropertiesComponent.getInstance().getValue(historyKey)
        if (!stored.isNullOrEmpty()) {
            field.setHistory(stored.split(PROPERTY_SEPARATOR).filter { it.isNotEmpty() })
        }
        applyEditor(field, hintKey, columns)
    }

    fun record(field: TextFieldWithHistory, historyKey: String? = null) {
        if (field.text.isBlank()) return
        field.addCurrentTextToHistory()
        if (historyKey != null) {
            PropertiesComponent.getInstance().setValue(
                historyKey,
                StringUtil.join(field.history, PROPERTY_SEPARATOR)
            )
        }
    }
}
